# Video Downloader Pro

An original Android application for saving videos you own or have permission to download. French is the default language; English and Arabic are also available. No hosted backend or social-account credentials are required.

## Build

Open **Actions → Build Android APK → Run workflow** (or push to main). After a successful run, download the **VideoDownloaderPro-ARM64** artifact (modern 64-bit ARM phones) or **VideoDownloaderPro-ARMv7** (older 32-bit ARM phones), unzip it and install the APK. Android 10 or newer and ARM devices are supported.

For local builds use Android SDK 35, JDK 17 and Gradle 8.9: `gradle :app:assembleDebug`.

This first version uses Android's debug signing key. Separate CI runners may generate different signing keys, so a production release key must be configured securely before distributing regular updates. Never commit signing keys or passwords to a public repository.

## Features

- Paste or share authorized public YouTube (including Shorts and fixed playlists), Instagram, TikTok, Facebook and X links, or direct HTTPS media URLs.
- YouTube playlist links queue each distinct available video separately; a video URL containing a playlist can be switched to full-list mode. Private or unavailable videos are skipped or reported. Dynamic YouTube Mixes are not supported.
- YouTube displays a monotonic estimated progress across separate video/audio streams, with transfer speed, per-stage ETA, processing and saving status. Playlist items are still processed independently.
- Smaller ABI-specific APK builds preserve the native FFmpeg features without bundling both CPU architectures in one file.
- Preview available metadata and select video quality; queue multiple links.
- Save videos and authorized audio extracts to Android Downloads.
- History with open, share, and remove actions; light/dark/system appearance.
- Automatic daily yt-dlp update checks and a manual update button in Settings.
- Improved errors with copyable diagnostics.
- In-app public-web browsing. No login data or cookies are exported to the download engine.

The download engine is based on [yt-dlp](https://github.com/yt-dlp/yt-dlp) through [youtubedl-android](https://github.com/yausername/youtubedl-android) and FFmpeg. Platform support varies and can break when websites change. The app does not bypass DRM or access private content. Use it only for material you are entitled to save, in accordance with the applicable terms and law. Third-party packages retain their original licenses.
