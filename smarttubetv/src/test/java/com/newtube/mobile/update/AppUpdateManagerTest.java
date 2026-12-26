package com.newtube.mobile.update;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** AppUpdateManager's pure logic: version cleaning/compare and direct-APK asset picking. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 27, manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class AppUpdateManagerTest {
    private static final String[] ARM64 = {"arm64-v8a", "armeabi-v7a", "armeabi"};

    @Test
    public void cleansReleaseTags() {
        assertEquals("1.17.3", AppUpdateManager.cleanVersion("v1.17.3"));
        assertEquals("1.17.3", AppUpdateManager.cleanVersion(" V1.17.3 "));
        assertEquals("1.17.3", AppUpdateManager.cleanVersion("1.17.3-beta.1"));
        assertEquals("1.17.3", AppUpdateManager.cleanVersion("release-1.17.3+build"));
        assertEquals("", AppUpdateManager.cleanVersion("nightly"));
        assertEquals("", AppUpdateManager.cleanVersion(null));
    }

    @Test
    public void comparesVersionsNumerically() {
        assertTrue(AppUpdateManager.isNewer("v1.17.3", "1.17.2"));
        assertTrue(AppUpdateManager.isNewer("1.17.10", "1.17.3"));
        assertTrue(AppUpdateManager.isNewer("2.0.0", "1.99.99"));
        assertFalse(AppUpdateManager.isNewer("1.17.2", "1.17.2"));
        assertFalse(AppUpdateManager.isNewer("1.17.3", "1.17.3.0"));
        assertFalse(AppUpdateManager.isNewer("1.17.2", "1.17.3"));
        assertFalse(AppUpdateManager.isNewer("", "1.17.2"));
    }

    @Test
    public void picksExactAbiThenUniversalThenAnyApk() {
        List<AppUpdateManager.Asset> assets = Arrays.asList(
                new AppUpdateManager.Asset("NewTube_1.17.3_armeabi-v7a.apk", "https://x/v7a", 1),
                new AppUpdateManager.Asset("NewTube_1.17.3_arm64-v8a.apk", "https://x/v8a", 1),
                new AppUpdateManager.Asset("NewTube_1.17.3_universal.apk", "https://x/uni", 1));
        assertEquals("https://x/v8a",
                AppUpdateManager.pickAsset(assets, ARM64).url);
        // A device that only lists armeabi-v7a first.
        assertEquals("https://x/v7a",
                AppUpdateManager.pickAsset(assets, new String[] {"armeabi-v7a"}).url);
        // An unknown ABI falls back to the universal APK.
        assertEquals("https://x/uni",
                AppUpdateManager.pickAsset(assets, new String[] {"x86_64"}).url);
    }

    @Test
    public void noApkAssetMeansNoDirectDownload() {
        assertNull(AppUpdateManager.pickAsset(Collections.emptyList(), ARM64));
        assertNull(AppUpdateManager.pickAsset(Arrays.asList(
                new AppUpdateManager.Asset("notes.txt", "https://x/notes", 1)), ARM64));
        assertNull(AppUpdateManager.pickAsset(Arrays.asList(
                new AppUpdateManager.Asset("NewTube.apk", "", 1)), ARM64));
    }

    @Test
    public void parsesReleaseStates() throws Exception {
        String withApk = "{"
                + "\"tag_name\":\"v1.17.3\",\"name\":\"NewTube 1.17.3\",\"body\":\"fixes\","
                + "\"html_url\":\"https://github.com/videshkarmakar-hue/newtube/releases/tag/v1.17.3\","
                + "\"assets\":[{\"name\":\"NewTube_1.17.3_arm64-v8a.apk\","
                + "\"browser_download_url\":\"https://x/NewTube_1.17.3_arm64-v8a.apk\",\"size\":42}]}";
        AppUpdateManager.State available =
                AppUpdateManager.parseRelease(withApk, "1.17.2", ARM64);
        assertEquals(AppUpdateManager.Status.AVAILABLE, available.status);
        assertTrue(available.hasForcedUpdate());
        assertEquals("1.17.3", available.latestVersion);
        assertEquals(42, available.apkSize);

        String noApk = "{"
                + "\"tag_name\":\"v1.17.3\",\"name\":\"NewTube 1.17.3\",\"body\":\"fixes\","
                + "\"assets\":[]}";
        AppUpdateManager.State noDirect =
                AppUpdateManager.parseRelease(noApk, "1.17.2", ARM64);
        assertEquals(AppUpdateManager.Status.NO_DIRECT_DOWNLOAD, noDirect.status);
        assertFalse(noDirect.hasForcedUpdate());

        AppUpdateManager.State same =
                AppUpdateManager.parseRelease(withApk, "1.17.3", ARM64);
        assertEquals(AppUpdateManager.Status.UP_TO_DATE, same.status);
        assertFalse(same.hasForcedUpdate());
    }
}
