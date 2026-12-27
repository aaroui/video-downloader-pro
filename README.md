# Video Downloader Pro

An original Android application for saving videos you own or have permission to download. French is the default language; English and Arabic are also available. No hosted backend is required. Optional social accounts are managed on official sites in the phone browser.

## Build

Open **Actions → Build Android APK → Run workflow** (or push to main). After a successful run, download the **VideoDownloaderPro-ARM64** artifact (modern 64-bit ARM phones) or **VideoDownloaderPro-ARMv7** (older 32-bit ARM phones), unzip it and install the APK. Android 10 or newer and ARM devices are supported.

For local builds use Android SDK 35, JDK 17 and Gradle 8.9: `gradle :app:assembleDebug`.

This first version uses Android's debug signing key. Separate CI runners may generate different signing keys, so a production release key must be configured securely before distributing regular updates. Never commit signing keys or passwords to a public repository.

## Features

- Paste or share authorized public YouTube (including Shorts and fixed playlists), Instagram, TikTok, Facebook and X links, or direct HTTPS media URLs.
- YouTube playlist links queue each distinct available video separately; a video URL containing a playlist can be switched to full-list mode. Private or unavailable videos are skipped or reported. Dynamic YouTube Mixes are not supported.
- YouTube displays a monotonic estimated progress across separate video/audio streams, with transfer speed, per-stage ETA, processing and saving status. Playlist items are still processed independently.
- Smaller ABI-specific APK builds preserve the native FFmpeg features without bundling both CPU architectures in one file.
- All yt-dlp requests now run with an isolated writable working directory, home and temporary directories; intermediate files are kept inside the job and removed after completion. Non-YouTube quality selections prefer the requested resolution instead of failing if the site only provides a different one. MP3 uses audio-only input when available, otherwise converts the available combined stream.
- Preview available metadata and select video quality; queue multiple links.
- Save videos and authorized audio extracts to Android Downloads.
- History with open, share, and remove actions; light/dark/system appearance.
- Automatic daily yt-dlp update checks and a manual update button in Settings.
- Improved errors with copyable diagnostics.
- Experimental Instagram/Facebook sign-in in the full-screen local WebView: standard light web theme, site-specific cross-site cookies for official pages, empty-page and load-error diagnostics, and external browser fallback (external sessions remain separate). With explicit opt-in and permission to download, a recognized official post link may use the app-owned authenticated session for that request. The local engine receives only a temporary private, secure host-only cookie jar scoped to the official host; it is removed after use and stale jars are removed at startup. No browser credential import, passwords, cookie uploads or protected-format overrides. Viewing permission does not guarantee downloading permission or successful extraction; website support is not guaranteed.
- YouTube: up to six concurrent fragments when applicable, combined-stream preference for explicitly chosen resolution, and a Fast preset up to 720p when available. Actual speeds depend on source, connection and quality.

The download engine is based on [yt-dlp](https://github.com/yt-dlp/yt-dlp) through [youtubedl-android](https://github.com/yausername/youtubedl-android) and FFmpeg. Platform support varies and can break when websites change. The app does not bypass DRM or access restrictions. Use it only for material you are entitled to save, in accordance with the applicable terms and law. Third-party packages retain their original licenses.
