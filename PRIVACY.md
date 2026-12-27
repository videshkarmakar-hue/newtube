# Privacy Policy for MYtube

**Last updated:** December 26, 2026

This Privacy Policy applies to **MYtube**, an open-source YouTube client for
Android phones (package ID `com.videshkarmakar.mytube`). MYtube is an
independent, unofficial fork of SmartTube. It is not affiliated with Google,
YouTube, or SmartTube's developer.

## 1. Summary

MYtube has **no backend of its own** and its developer collects **no personal
data**. The app talks only to YouTube/Google and a small set of community services
you can disable. There are no analytics, no
trackers, no advertising, and no crash reporting.

## 2. Data the developer collects

**None.** MYtube has no developer-controlled server, no account system of its
own, and no telemetry or analytics frameworks (no Firebase, no Crashlytics, no
Sentry, no ad SDKs). The developer does not receive, store, or have access to
any information about you or your usage.

## 3. YouTube / Google

- **Sign-in is optional.** You can use MYtube fully signed out. If you choose to
  sign in, MYtube uses Google's official OAuth 2.0 **device-code flow** — you
  authorize the app on Google's own page; your password is never seen by, or
  shared with, the developer.
- **Tokens stay on your device.** Authentication tokens are stored in the
  app's local storage on your device. They are never transmitted to, or stored
  by, the developer. Since 1.15.1, neither Android's own device backup and
  phone-to-phone transfer nor the app's own Backup & restore include them, so
  a new install restored or moved that way starts signed out. Backup files
  made by the app before 1.15.1 still contain them.
- **Direct connection.** Video streams, search, and account data are fetched
  directly from YouTube/Google servers to your device. Your use of YouTube's
  services through MYtube is also subject to Google's and YouTube's own terms
  and privacy policies.

## 4. Community services (optional, per-feature)

When the corresponding feature is enabled, MYtube sends **only the ID of the
video you are viewing** to these community-run services to retrieve crowd-sourced
data. These requests are read-only and contain no account tokens, names, emails,
or other personal identifiers:

- **SponsorBlock** (`sponsor.ajay.app`) — sponsor-segment timestamps.
- **DeArrow** (`sponsor.ajay.app`, `dearrow-thumb.ajay.app`) — de-clickbait
  titles and thumbnails.
- **Return YouTube Dislike** (`returnyoutubedislikeapi.com`) — estimated dislike
  counts. Off by default from version 1.10.3 (Settings → Player → Dislike counts).

Each of these can be turned off in Settings. They are operated by their
respective projects under their own privacy policies, not by MYtube.

## 5. Update checks

MYtube checks this project's GitHub releases (Settings → App Update, and on
open, throttled) to see whether a newer version exists, and can download its
APK asset in-app. The check sends no personal data and no account information —
only the app's own version, in the request itself — and the GitHub release
page is never opened. On F-Droid/IzzyOnDroid builds the store updates the app
instead.

## 6. No profiling, no advertising, no monetization

MYtube does not profile you, does not use analytics or automated
decision-making about you, and shows no ads. MYtube is a free, non-commercial
project: it does **not** solicit donations or payments and contains no in-app
purchases.

## 7. Your rights (GDPR / CCPA)

Because MYtube stores and transmits no personal data to the developer, the
developer holds no identifiable records associated with you, and therefore has
nothing to export or delete on request. Data held by Google/YouTube or the
community services above is governed by their respective policies.

## 8. Contact

For questions about this policy or MYtube's privacy design, please open an issue
on the project's GitHub repository.
