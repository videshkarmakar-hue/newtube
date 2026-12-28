package com.newtube.mobile.ui.settings;

import android.content.Context;

import androidx.annotation.NonNull;

import com.liskovsoft.mediaserviceinterfaces.oauth.Account;
import com.liskovsoft.smartyoutubetv2.common.misc.MediaServiceManager;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.browse.AccountsSheet;
import com.newtube.mobile.ui.common.ThemeMode;
import com.newtube.mobile.ui.update.MobileUpdateActivity;
import com.newtube.mobile.update.AppUpdateManager;

import java.util.ArrayList;
import java.util.List;

/**
 * The phone Settings tree (issue #2), modelled on YouTube's: a top level of sections with icons,
 * each opening one short page. Pages are built on demand from the prefs classes; page ids are plain
 * strings so a recreated screen rebuilds the same pages.
 *
 * <pre>
 * Settings
 *   [ Search settings ]          (SettingsSearchFragment: every row of every page)
 *   Account                      (the accounts sheet)
 *   App:    General · Tabs and feeds · History and privacy
 *   Video:  Playback · Video quality · Captions · SponsorBlock · DeArrow
 *   Other:  Backup and restore · Advanced
 * </pre>
 */
public final class SettingsPages {
    public static final String ROOT = "root";
    public static final String GENERAL = "general";
    public static final String FEEDS = "feeds";
    public static final String FEEDS_TABS = "feeds_tabs";
    public static final String FEEDS_HIDDEN = "feeds_hidden";
    public static final String FEEDS_MENU = "feeds_menu";
    public static final String PRIVACY = "privacy";
    public static final String PLAYBACK = "playback";
    public static final String QUALITY = "quality";
    public static final String CAPTIONS = "captions";
    public static final String SPONSORBLOCK = "sponsorblock";
    public static final String SPONSORBLOCK_MARKS = "sponsorblock_marks";
    public static final String DEARROW = "dearrow";
    public static final String BACKUP = "backup";
    public static final String ADVANCED = "advanced";
    public static final String UPDATE = "update";
    public static final String ABOUT = "about";
    public static final String DEVELOPER = "developer";

    /** A built page: its title and rows. */
    public static final class Page {
        final CharSequence title;
        final List<SettingsRow> rows;

        Page(CharSequence title, List<SettingsRow> rows) {
            this.title = title;
            this.rows = rows;
        }
    }

    private SettingsPages() {
    }

    @NonNull
    static Page build(@NonNull Context context, @NonNull String id) {
        switch (id) {
            case GENERAL:
                return AppPages.general(context);
            case FEEDS:
                return AppPages.feeds(context);
            case FEEDS_TABS:
                return AppPages.tabs(context);
            case FEEDS_HIDDEN:
                return AppPages.hidden(context);
            case FEEDS_MENU:
                return AppPages.videoMenu(context);
            case PRIVACY:
                return AppPages.privacy(context);
            case PLAYBACK:
                return PlayerPages.playback(context);
            case QUALITY:
                return PlayerPages.quality(context);
            case CAPTIONS:
                return PlayerPages.captions(context);
            case SPONSORBLOCK:
                return PlayerPages.sponsorBlock(context);
            case SPONSORBLOCK_MARKS:
                return PlayerPages.sponsorBlockMarks(context);
            case DEARROW:
                return PlayerPages.deArrow(context);
            case BACKUP:
                return AppPages.backup(context);
            case ADVANCED:
                return PlayerPages.advanced(context);
            case UPDATE:
                return appUpdate(context);
            case ABOUT:
                return about(context);
            case DEVELOPER:
                return developer(context);
            case ROOT:
            default:
                return root(context);
        }
    }

    private static Page root(Context context) {
        List<SettingsRow> rows = new ArrayList<>();

        // Developer Credits: pinned to the very top of Settings (user request).
        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_group_developer)));
        rows.add(SettingsRow.page(R.drawable.ic_settings_developer, context.getString(R.string.mobile_settings_developer),
                context.getString(R.string.mobile_settings_developer_summary), DEVELOPER));

        Account account = MediaServiceManager.instance().getSelectedAccount();
        boolean signedIn = account != null && !account.isEmpty();
        rows.add(SettingsRow.action(R.drawable.ic_settings_account,
                signedIn && account.getName() != null ? account.getName() : context.getString(R.string.mobile_settings_account),
                () -> signedIn ? (account.getEmail() != null ? account.getEmail() : context.getString(R.string.mobile_settings_account_switch))
                        : context.getString(R.string.mobile_settings_account_signed_out),
                page -> AccountsSheet.show(page.requireActivity(), page::rebuild)));

        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_group_app)));
        rows.add(SettingsRow.page(R.drawable.ic_settings_general, context.getString(R.string.mobile_settings_general),
                context.getString(R.string.mobile_settings_general_summary), GENERAL)
                .summary(() -> generalSummary(context)));
        rows.add(SettingsRow.page(R.drawable.ic_settings_feeds, context.getString(R.string.mobile_settings_feeds),
                context.getString(R.string.mobile_settings_feeds_summary), FEEDS));
        rows.add(SettingsRow.page(R.drawable.ic_settings_privacy, context.getString(R.string.mobile_settings_privacy),
                context.getString(R.string.mobile_settings_privacy_summary), PRIVACY));

        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_group_video)));
        rows.add(SettingsRow.page(R.drawable.ic_settings_playback, context.getString(R.string.mobile_settings_playback),
                context.getString(R.string.mobile_settings_playback_summary), PLAYBACK));
        rows.add(SettingsRow.page(R.drawable.ic_settings_quality, context.getString(R.string.mobile_settings_quality),
                null, QUALITY).summary(() -> PlayerPages.qualitySummary(context)));
        rows.add(SettingsRow.page(R.drawable.ic_settings_captions, context.getString(R.string.mobile_settings_captions),
                context.getString(R.string.mobile_settings_captions_summary), CAPTIONS));
        rows.add(SettingsRow.page(R.drawable.ic_settings_sponsorblock, context.getString(R.string.content_block_provider),
                null, SPONSORBLOCK).summary(() -> PlayerPages.sponsorBlockSummary(context)));
        rows.add(SettingsRow.page(R.drawable.ic_settings_dearrow, context.getString(R.string.dearrow_provider),
                null, DEARROW).summary(() -> PlayerPages.deArrowSummary(context)));

        // Other: Backup and restore, Advanced, App Update, About (the Settings design groups About
        // with the other "Other" rows).
        rows.add(SettingsRow.header(context.getString(R.string.mobile_settings_group_other)));
        rows.add(SettingsRow.page(R.drawable.ic_settings_backup, context.getString(R.string.mobile_settings_backup),
                context.getString(R.string.mobile_settings_backup_summary), BACKUP));
        rows.add(SettingsRow.page(R.drawable.ic_settings_advanced, context.getString(R.string.mobile_settings_advanced),
                context.getString(R.string.mobile_settings_advanced_summary), ADVANCED));
        rows.add(SettingsRow.page(R.drawable.ic_settings_update, context.getString(R.string.mobile_settings_app_update),
                null, UPDATE).summary(() -> updateSummary(context)));
        rows.add(SettingsRow.page(R.drawable.ic_settings_about, context.getString(R.string.mobile_settings_about),
                context.getString(R.string.mobile_settings_about_summary), ABOUT));

        return new Page(context.getString(R.string.header_settings), rows);
    }

    /**
     * The App Update page: current version, the one status that matters, Check now. When a
     * newer release has a direct APK the row opens the update screen (which downloads and
     * installs in-app); a release without one only ever says so here - nothing in this tree
     * links out to a web page.
     */
    private static Page appUpdate(Context context) {
        List<SettingsRow> rows = new ArrayList<>();
        AppUpdateManager.State state = AppUpdateManager.state(context);
        boolean checking = state.checking
                || state.status == AppUpdateManager.Status.CHECKING;

        String statusText;
        int statusIcon;
        switch (state.status) {
            case AVAILABLE:
                statusText = context.getString(R.string.mobile_settings_update_available,
                        state.latestVersion);
                statusIcon = R.drawable.ic_mobile_download;
                break;
            case NO_DIRECT_DOWNLOAD:
                statusText = context.getString(R.string.mobile_settings_update_available,
                        state.latestVersion) + "\n"
                        + context.getString(R.string.mobile_settings_update_no_direct);
                statusIcon = R.drawable.ic_settings_update;
                break;
            case UP_TO_DATE:
                statusText = context.getString(R.string.mobile_settings_update_up_to_date);
                statusIcon = R.drawable.ic_mobile_check_circle;
                break;
            case ERROR:
                statusText = context.getString(R.string.mobile_settings_update_failed);
                statusIcon = R.drawable.ic_settings_update;
                break;
            default:
                statusText = context.getString(R.string.mobile_settings_update_checking);
                statusIcon = R.drawable.ic_settings_update;
                break;
        }

        rows.add(SettingsRow.updateStatus(statusIcon,
                context.getString(R.string.mobile_settings_update_current,
                        AppUpdateManager.currentVersion(context)),
                statusText));

        if (state.status == AppUpdateManager.Status.AVAILABLE) {
            rows.add(SettingsRow.updateAction(R.drawable.ic_mobile_download,
                    context.getString(R.string.mobile_settings_update_now),
                    context.getString(R.string.mobile_settings_update_available,
                            state.latestVersion),
                    page -> MobileUpdateActivity.start(page.requireActivity())));
        }

        boolean checkingNow = checking;
        rows.add(SettingsRow.updateAction(R.drawable.ic_mobile_download,
                context.getString(checkingNow
                        ? R.string.mobile_settings_update_checking_button
                        : R.string.mobile_settings_update_check_now),
                null,
                page -> {
                    AppUpdateManager.checkAsync(context, true,
                            updated -> page.requireActivity().runOnUiThread(page::rebuild));
                    page.rebuild();
                }));

        return new Page(context.getString(R.string.mobile_settings_app_update), rows);
    }

    /** About MYtube: a minimalist, static info page (logo + version + description). */
    private static Page about(Context context) {
        List<SettingsRow> rows = new ArrayList<>();
        rows.add(SettingsRow.aboutCard());
        return new Page(context.getString(R.string.mobile_settings_about), rows);
    }

    /** Developer Credits: a minimalist, static info page (photo + full credits). */
    private static Page developer(Context context) {
        List<SettingsRow> rows = new ArrayList<>();
        rows.add(SettingsRow.developerCard());
        return new Page(context.getString(R.string.mobile_settings_developer), rows);
    }

    /** The root row's one line: an available version, up-to-date, or the current version. */
    private static CharSequence updateSummary(Context context) {
        AppUpdateManager.State state = AppUpdateManager.state(context);
        switch (state.status) {
            case AVAILABLE:
            case NO_DIRECT_DOWNLOAD:
                return context.getString(R.string.mobile_settings_update_available,
                        state.latestVersion);
            case UP_TO_DATE:
                return context.getString(R.string.mobile_settings_update_up_to_date);
            case CHECKING:
                return context.getString(R.string.mobile_settings_update_checking);
            default:
                return context.getString(R.string.mobile_settings_update_current,
                        AppUpdateManager.currentVersion(context));
        }
    }

    /** "Dark theme · English" style: the two settings people come to General for. */
    private static CharSequence generalSummary(Context context) {
        int theme = ThemeMode.get();
        String themeLabel = context.getString(theme == ThemeMode.LIGHT ? R.string.mobile_settings_theme_light_short
                : theme == ThemeMode.DARK ? R.string.mobile_settings_theme_dark_short : R.string.mobile_settings_theme_system_short);
        return context.getString(R.string.mobile_settings_general_summary_value, themeLabel);
    }
}
