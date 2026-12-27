package com.newtube.mobile.update;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;

import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;

import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.update.MobileUpdateActivity;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Automatic in-app updates from the project's own GitHub releases.
 *
 * <p>The app asks {@code GET /repos/<owner>/<repo>/releases/latest} on start (throttled, and
 * forced from Settings &gt; App Update &gt; Check now). A newer release selects its direct APK
 * asset for this device's ABI, and the update screen downloads and installs it in-app. This
 * class never opens a browser: the release {@code html_url} is not even read, so a release
 * without a direct APK can only ever show the in-app "no direct download" message.</p>
 *
 * <p>The slot is deliberately not closable: there is no "skip this version" state anywhere.
 * A known update stays presented - in Settings and as the non-dismissable prompt on open -
 * until the installed version catches up.</p>
 */
public final class AppUpdateManager {
    /** The only upstream this build ever talks to. */
    public static final String REPO = "videshkarmakar-hue/newtube";
    private static final String LATEST_RELEASE_URL =
            "https://api.github.com/repos/" + REPO + "/releases/latest";

    private static final String PREFS = "app_update";
    private static final String TAG = "AppUpdateManager";
    private static final String CHANNEL_ID = "app_updates";
    private static final int NOTIFICATION_ID = 8801;
    private static final int NOTIFICATION_PERMISSION_REQUEST = 8802;
    /**
     * In-process re-check throttle (warm resumes). Cold starts always force a fresh check -
     * see MobileMainApplication - so an "up to date" verdict from before a release was
     * published can never hide that release for hours (1.17.6 regression: 6 h here meant
     * the on-open check silently served the cached UP_TO_DATE state and only Settings ->
     * Check now found the new version).
     */
    private static final long AUTO_CHECK_INTERVAL_MS = 30L * 60 * 1000L;

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Object LOCK = new Object();
    private static final List<Consumer<State>> PENDING_CALLBACKS = new ArrayList<>();
    private static boolean sChecking;
    private static volatile Consumer<State> sListener;

    public enum Status {
        UNKNOWN,
        CHECKING,
        UP_TO_DATE,
        AVAILABLE,
        NO_DIRECT_DOWNLOAD,
        ERROR
    }

    /** One release as far as this device cares about it. Immutable snapshot of the prefs. */
    public static final class State {
        public final Status status;
        /** Cleaned latest version ("1.17.3"), or "" when nothing was ever found. */
        public final String latestVersion;
        public final String releaseName;
        public final String notes;
        public final String apkName;
        public final String apkUrl;
        public final long apkSize;
        public final long lastCheckedAt;
        public final boolean checking;

        State(Status status, String latestVersion, String releaseName, String notes,
              String apkName, String apkUrl, long apkSize, long lastCheckedAt, boolean checking) {
            this.status = status;
            this.latestVersion = latestVersion;
            this.releaseName = releaseName;
            this.notes = notes;
            this.apkName = apkName;
            this.apkUrl = apkUrl;
            this.apkSize = apkSize;
            this.lastCheckedAt = lastCheckedAt;
            this.checking = checking;
        }

        /** A newer release exists and this device has a direct APK for it: update is forced. */
        public boolean hasForcedUpdate() {
            return status == Status.AVAILABLE && apkUrl != null && apkUrl.length() > 0;
        }

        State withChecking(boolean value) {
            return new State(status, latestVersion, releaseName, notes, apkName, apkUrl,
                    apkSize, lastCheckedAt, value);
        }
    }

    /** One downloadable release asset. */
    public static final class Asset {
        public final String name;
        public final String url;
        public final long size;

        public Asset(String name, String url, long size) {
            this.name = name;
            this.url = url;
            this.size = size;
        }
    }

    public interface DownloadCallback {
        /** Percent 0..100, or -1 when the size is unknown. */
        void onProgress(int percent);

        void onDone(File file);

        void onError(String message);
    }

    private AppUpdateManager() {
    }

    /** Called (on the main thread) whenever a check finishes or starts. One listener only. */
    public static void setListener(Consumer<State> listener) {
        sListener = listener;
    }

    public static String currentVersion(Context context) {
        try {
            return context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    public static State state(Context context) {
        SharedPreferences prefs = prefs(context);
        Status status;
        try {
            status = Status.valueOf(prefs.getString("status", Status.UNKNOWN.name()));
        } catch (IllegalArgumentException e) {
            status = Status.UNKNOWN;
        }
        boolean checking;
        synchronized (LOCK) {
            checking = sChecking;
        }
        if (checking && status != Status.AVAILABLE && status != Status.NO_DIRECT_DOWNLOAD) {
            status = Status.CHECKING;
        }
        // The user may have installed the update while this verdict sat in prefs (possibly
        // discovered offline-preserved, see checkAsync). A verdict whose version is no
        // longer newer than the running app is settled history, not a pending update -
        // otherwise the forced prompt would loop over an already-current install.
        if ((status == Status.AVAILABLE || status == Status.NO_DIRECT_DOWNLOAD)
                && !isNewer(prefs.getString("latest_version", ""), currentVersion(context))) {
            status = Status.UP_TO_DATE;
        }
        return new State(status,
                prefs.getString("latest_version", ""),
                prefs.getString("release_name", ""),
                prefs.getString("notes", ""),
                prefs.getString("apk_name", ""),
                prefs.getString("apk_url", ""),
                prefs.getLong("apk_size", 0),
                prefs.getLong("last_checked_at", 0),
                checking);
    }

    /** True when the non-dismissable prompt should be on screen right now. */
    public static boolean hasForcedUpdate(Context context) {
        return state(context).hasForcedUpdate();
    }

    private static boolean sNetworkRecheckInstalled;

    /**
     * Refine: re-check as soon as connectivity returns. A cold-start check that failed
     * offline (ERROR/UNKNOWN) forces on regain - the throttle would otherwise sit on the
     * settled ERROR - while settled verdicts go through the normal throttle. Installed
     * once from MobileMainApplication; the callback lives with the process.
     */
    public static void installNetworkRecheck(Context context) {
        Context app = context.getApplicationContext();
        synchronized (LOCK) {
            if (sNetworkRecheckInstalled) {
                return;
            }
            sNetworkRecheckInstalled = true;
        }
        ConnectivityManager connectivity =
                (ConnectivityManager) app.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (connectivity == null) {
            return;
        }
        NetworkRequest request = new NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build();
        connectivity.registerNetworkCallback(request, new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(Network network) {
                State state = state(app);
                boolean force = state.status == Status.ERROR || state.status == Status.UNKNOWN;
                Log.i(TAG, "network available, re-checking (force=" + force + ")");
                checkAsync(app, force, null);
            }
        });
    }

    /**
     * Checks the latest release in the background. Automatic (non-forced) checks are
     * throttled to once per {@link #AUTO_CHECK_INTERVAL_MS} for settled states (up to date,
     * available, error); unknown and "no direct download" re-check on every call. Cold
     * starts pass {@code force=true}, so a new release is still found on the very next app
     * open. {@code onDone} (nullable) runs on the main thread with the new state.
     */
    public static void checkAsync(Context context, boolean force, Consumer<State> onDone) {
        Context app = context.getApplicationContext();
        State current = state(app);
        // A cached AVAILABLE verdict (e.g. the check landed while no listener was up)
        // still gets its notification; deduped per version inside. Always called (not only
        // when forced) so a verdict state() downgraded to UP_TO_DATE after an install also
        // cancels the now-stale notification.
        updateNotification(app, current);
        long now = System.currentTimeMillis();
        // ERROR settles too: an unsettled error re-checked on every resume and hammered the
        // GitHub API into its rate limit. Cold starts force regardless, so freshness is kept.
        boolean settled = current.status == Status.UP_TO_DATE || current.status == Status.AVAILABLE
                || current.status == Status.ERROR;
        boolean throttled = !force && settled && current.lastCheckedAt > 0
                && now - current.lastCheckedAt < AUTO_CHECK_INTERVAL_MS;
        if (throttled) {
            notifyState(current, onDone);
            return;
        }

        synchronized (LOCK) {
            if (onDone != null) {
                PENDING_CALLBACKS.add(onDone);
            }
            if (sChecking) {
                return; // the in-flight check answers every waiter
            }
            sChecking = true;
        }
        notifyState(current.withChecking(true), null);

        EXECUTOR.execute(() -> {
            State result;
            try {
                String json = fetchLatestReleaseJson();
                result = parseRelease(json, currentVersion(app), Build.SUPPORTED_ABIS);
            } catch (Exception e) {
                // A failed check (offline, GitHub rate limit, ...) must NEVER downgrade a
                // known verdict: overwriting AVAILABLE with ERROR unblocked the forced
                // prompt on the 1.17.6 rollout. Keep the previous AVAILABLE /
                // NO_DIRECT_DOWNLOAD state intact; only a previously-unsettled device
                // falls back to ERROR.
                Log.w(TAG, "check failed, keeping " + current.status + ": " + e);
                result = current.hasForcedUpdate()
                        || current.status == Status.NO_DIRECT_DOWNLOAD
                        ? current.withChecking(false)
                        : new State(Status.ERROR, current.latestVersion, current.releaseName,
                                current.notes, current.apkName, current.apkUrl, current.apkSize,
                                current.lastCheckedAt, false);
            }
            result = new State(result.status, result.latestVersion, result.releaseName,
                    result.notes, result.apkName, result.apkUrl, result.apkSize,
                    System.currentTimeMillis(), false);
            save(app, result);
            Log.i(TAG, "check done status=" + result.status + " latest=" + result.latestVersion
                    + " current=" + currentVersion(app));
            updateNotification(app, result);

            List<Consumer<State>> waiting;
            synchronized (LOCK) {
                sChecking = false;
                waiting = new ArrayList<>(PENDING_CALLBACKS);
                PENDING_CALLBACKS.clear();
            }
            for (Consumer<State> callback : waiting) {
                notifyState(result, callback);
            }
            notifyState(result, null);
        });
    }

    public static File downloadedFile(Context context) {
        State state = state(context);
        if (state.apkName == null || state.apkName.length() == 0) {
            return null;
        }
        File file = new File(updateDir(context), sanitizeFileName(state.apkName));
        return file.isFile() && file.length() > 0 ? file : null;
    }

    public static void downloadAsync(Context context, DownloadCallback callback) {
        Context app = context.getApplicationContext();
        State state = state(app);
        if (state.apkUrl == null || state.apkUrl.length() == 0) {
            postDownloadError(callback, "No direct download available");
            return;
        }
        EXECUTOR.execute(() -> {
            try {
                File file = download(app, state, callback);
                new Handler(Looper.getMainLooper()).post(() -> callback.onDone(file));
            } catch (Exception e) {
                postDownloadError(callback, e.getMessage());
            }
        });
    }

    public static boolean canInstall(Context context) {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.O
                || context.getPackageManager().canRequestPackageInstalls();
    }

    /** The system screen where this app is allowed to install APKs (Android 8+). */
    public static void requestInstallPermission(Context context) {
        Intent intent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + context.getPackageName()));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(intent);
    }

    /** Hands the downloaded APK to the system installer. Never leaves the app for a web page. */
    public static void install(Context context, File apk) {
        Uri uri = FileProvider.getUriForFile(context,
                context.getPackageName() + ".fileprovider", apk);
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(uri, "application/vnd.android.package-archive");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(intent);
    }

    /**
     * Asks for POST_NOTIFICATIONS once (Android 13+); before that the permission does not
     * exist and notifications only need the channel. Called from Home's first resume and
     * from the update screen - never repeatedly.
     */
    public static void requestNotificationPermissionIfNeeded(Activity activity) {
        if (activity == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return;
        }
        if (ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED) {
            return;
        }
        SharedPreferences prefs = prefs(activity);
        if (prefs.getBoolean("notif_permission_asked", false)) {
            return;
        }
        prefs.edit().putBoolean("notif_permission_asked", true).apply();
        activity.requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS},
                NOTIFICATION_PERMISSION_REQUEST);
    }

    private static boolean canPostNotifications(Context context) {
        NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null || !manager.areNotificationsEnabled()) {
            return false;
        }
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                        == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * Push-style heads-up when a newer release with a direct APK is known: posted once per
     * version (the forced in-app prompt is the primary surface while the app is open; this
     * covers checks that land while the user is elsewhere). Tapping opens the App Update
     * screen - never a web page. Cancelled as soon as the state is no longer AVAILABLE.
     */
    private static void updateNotification(Context context, State state) {
        NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) {
            return;
        }
        SharedPreferences prefs = prefs(context);
        if (!state.hasForcedUpdate()) {
            // Unconditional: an older build's notification can outlive the pref that
            // deduped it (an ERROR verdict used to clear the pref without cancelling).
            manager.cancel(NOTIFICATION_ID);
            if (prefs.getString("notified_version", "").length() > 0) {
                prefs.edit().remove("notified_version").apply();
            }
            return;
        }
        if (state.latestVersion.equals(prefs.getString("notified_version", ""))) {
            return; // already pushed for this version
        }
        if (!canPostNotifications(context)) {
            Log.i(TAG, "update " + state.latestVersion + " available but notifications not allowed");
            return;
        }
        ensureNotificationChannel(context, manager);
        Intent intent = new Intent(context, MobileUpdateActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent contentIntent = PendingIntent.getActivity(context, NOTIFICATION_ID, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        androidx.core.app.NotificationCompat.Builder builder =
                new NotificationCompat.Builder(context, CHANNEL_ID)
                        .setSmallIcon(R.drawable.ic_settings_update)
                        .setContentTitle(context.getString(
                                R.string.mobile_settings_update_available, state.latestVersion))
                        .setContentText(context.getString(
                                R.string.mobile_settings_update_notification_text))
                        .setStyle(new NotificationCompat.BigTextStyle().bigText(context.getString(
                                R.string.mobile_settings_update_notification_text)))
                        .setContentIntent(contentIntent)
                        .setAutoCancel(true)
                        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                        .setCategory(NotificationCompat.CATEGORY_STATUS)
                        .setPriority(NotificationCompat.PRIORITY_HIGH);
        manager.notify(NOTIFICATION_ID, builder.build());
        prefs.edit().putString("notified_version", state.latestVersion).apply();
        Log.i(TAG, "posted update notification for " + state.latestVersion);
    }

    private static void ensureNotificationChannel(Context context, NotificationManager manager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                    context.getString(R.string.mobile_settings_update_channel_name),
                    NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription(context.getString(
                    R.string.mobile_settings_update_channel_desc));
            manager.createNotificationChannel(channel);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Pure helpers (unit-tested)
    // ---------------------------------------------------------------------------------------------

    /** "v1.17.3" -&gt; "1.17.3"; "1.17.3-beta.1" -&gt; "1.17.3"; anything without a digit -&gt; "". */
    public static String cleanVersion(String tag) {
        if (tag == null) {
            return "";
        }
        String version = tag.trim();
        int firstDigit = -1;
        for (int i = 0; i < version.length(); i++) {
            if (Character.isDigit(version.charAt(i))) {
                firstDigit = i;
                break;
            }
        }
        if (firstDigit < 0) {
            return "";
        }
        version = version.substring(firstDigit);
        int end = version.length();
        int dash = version.indexOf('-');
        if (dash >= 0) {
            end = Math.min(end, dash);
        }
        int plus = version.indexOf('+');
        if (plus >= 0) {
            end = Math.min(end, plus);
        }
        return version.substring(0, end).trim();
    }

    /** Dotted-numeric compare: 1.17.10 &gt; 1.17.3, 1.17.3 == 1.17.3.0, "v2" &gt; "1.99". */
    public static boolean isNewer(String latest, String current) {
        return compareVersions(cleanVersion(latest), cleanVersion(current)) > 0;
    }

    public static int compareVersions(String left, String right) {
        String[] a = cleanVersion(left).split("\\.");
        String[] b = cleanVersion(right).split("\\.");
        int count = Math.max(a.length, b.length);
        for (int i = 0; i < count; i++) {
            int av = i < a.length ? leadingNumber(a[i]) : 0;
            int bv = i < b.length ? leadingNumber(b[i]) : 0;
            if (av != bv) {
                return Integer.compare(av, bv);
            }
        }
        return 0;
    }

    /**
     * The APK asset for this device: exact ABI first (the renamed release files carry it, e.g.
     * {@code MYtube_1.17.3_arm64-v8a.apk}), then the universal APK, then any APK at all.
     */
    public static Asset pickAsset(List<Asset> assets, String[] supportedAbis) {
        if (assets == null || assets.isEmpty()) {
            return null;
        }
        if (supportedAbis != null) {
            for (String abi : supportedAbis) {
                if (abi == null || abi.length() == 0) {
                    continue;
                }
                for (Asset asset : assets) {
                    if (isApk(asset) && asset.name.contains(abi)) {
                        return asset;
                    }
                }
            }
        }
        for (Asset asset : assets) {
            if (isApk(asset) && asset.name.toLowerCase(Locale.ROOT).contains("universal")) {
                return asset;
            }
        }
        for (Asset asset : assets) {
            if (isApk(asset)) {
                return asset;
            }
        }
        return null;
    }

    /** Parses {@code GET /releases/latest} JSON into a state for {@code currentVersion}. */
    public static State parseRelease(String json, String currentVersion, String[] supportedAbis)
            throws Exception {
        JSONObject root = new JSONObject(json);
        String version = cleanVersion(root.optString("tag_name", ""));
        List<Asset> assets = new ArrayList<>();
        JSONArray array = root.optJSONArray("assets");
        if (array != null) {
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                assets.add(new Asset(item.optString("name", ""),
                        item.optString("browser_download_url", ""),
                        item.optLong("size", 0)));
            }
        }
        Asset picked = pickAsset(assets, supportedAbis);
        Status status;
        if (!isNewer(version, currentVersion)) {
            status = Status.UP_TO_DATE;
        } else if (picked == null || picked.url.length() == 0) {
            // Newer, but nothing to download in-app. html_url is deliberately never read:
            // the release page is not a fallback this app offers.
            status = Status.NO_DIRECT_DOWNLOAD;
        } else {
            status = Status.AVAILABLE;
        }
        return new State(status, version,
                root.optString("name", ""),
                root.optString("body", ""),
                picked != null ? picked.name : "",
                picked != null ? picked.url : "",
                picked != null ? picked.size : 0,
                0, false);
    }

    // ---------------------------------------------------------------------------------------------
    // Internals
    // ---------------------------------------------------------------------------------------------

    private static boolean isApk(Asset asset) {
        return asset.name != null && asset.url != null && asset.url.length() > 0
                && asset.name.toLowerCase(Locale.ROOT).endsWith(".apk");
    }

    private static int leadingNumber(String part) {
        int value = 0;
        boolean seenDigit = false;
        for (int i = 0; i < part.length(); i++) {
            char c = part.charAt(i);
            if (!Character.isDigit(c)) {
                break;
            }
            seenDigit = true;
            value = value * 10 + (c - '0');
        }
        return seenDigit ? value : 0;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static void save(Context context, State state) {
        prefs(context).edit()
                .putString("status", state.status.name())
                .putString("latest_version", state.latestVersion)
                .putString("release_name", state.releaseName)
                .putString("notes", state.notes)
                .putString("apk_name", state.apkName)
                .putString("apk_url", state.apkUrl)
                .putLong("apk_size", state.apkSize)
                .putLong("last_checked_at", state.lastCheckedAt)
                .apply();
    }

    private static void notifyState(State state, Consumer<State> callback) {
        Handler main = new Handler(Looper.getMainLooper());
        main.post(() -> {
            if (callback != null) {
                callback.accept(state);
            }
            Consumer<State> listener = sListener;
            if (callback == null && listener != null) {
                listener.accept(state);
            }
        });
    }

    private static String fetchLatestReleaseJson() throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(LATEST_RELEASE_URL).openConnection();
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(15_000);
        connection.setReadTimeout(30_000);
        connection.setRequestProperty("Accept", "application/vnd.github+json");
        connection.setRequestProperty("User-Agent", "MYtube-AppUpdate");
        try {
            int code = connection.getResponseCode();
            InputStream stream = code >= 200 && code < 300
                    ? connection.getInputStream() : connection.getErrorStream();
            if (stream == null) {
                throw new IllegalStateException("GitHub returned " + code);
            }
            StringBuilder body = new StringBuilder();
            byte[] buffer = new byte[8192];
            int read;
            try (InputStream input = stream) {
                while ((read = input.read(buffer)) >= 0) {
                    body.append(new String(buffer, 0, read, "UTF-8"));
                }
            }
            if (code < 200 || code >= 300) {
                throw new IllegalStateException("GitHub returned " + code);
            }
            return body.toString();
        } finally {
            connection.disconnect();
        }
    }

    private static File download(Context context, State state, DownloadCallback callback)
            throws Exception {
        File dir = updateDir(context);
        File file = new File(dir, sanitizeFileName(state.apkName));
        HttpURLConnection connection = (HttpURLConnection) new URL(state.apkUrl).openConnection();
        connection.setConnectTimeout(15_000);
        connection.setReadTimeout(60_000);
        connection.setRequestProperty("User-Agent", "MYtube-AppUpdate");
        try {
            int code = connection.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new IllegalStateException("Download returned " + code);
            }
            long total = connection.getContentLengthLong();
            long done = 0;
            byte[] buffer = new byte[16 * 1024];
            try (InputStream input = connection.getInputStream();
                 FileOutputStream output = new FileOutputStream(file)) {
                int read;
                while ((read = input.read(buffer)) >= 0) {
                    output.write(buffer, 0, read);
                    done += read;
                    if (total > 0 && callback != null) {
                        int percent = (int) Math.min(100, done * 100 / total);
                        new Handler(Looper.getMainLooper()).post(
                                () -> callback.onProgress(percent));
                    }
                }
            }
            return file;
        } catch (Exception e) {
            // A partial APK must never reach the installer.
            file.delete();
            throw e;
        } finally {
            connection.disconnect();
        }
    }

    private static void postDownloadError(DownloadCallback callback, String message) {
        if (callback != null) {
            new Handler(Looper.getMainLooper()).post(
                    () -> callback.onError(message != null ? message : "Download failed"));
        }
    }

    private static File updateDir(Context context) {
        File dir = new File(context.getCacheDir(), "updates");
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return dir;
    }

    static String sanitizeFileName(String name) {
        String clean = name == null ? "" : name.replaceAll("[^A-Za-z0-9._-]", "_");
        if (clean.length() == 0 || ".".equals(clean) || "..".equals(clean)) {
            clean = "update.apk";
        }
        if (!clean.toLowerCase(Locale.ROOT).endsWith(".apk")) {
            clean += ".apk";
        }
        return clean;
    }
}
