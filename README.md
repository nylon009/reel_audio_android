# Reel Audio (锐音)

English | [简体中文](README.zh-CN.md)

Reel Audio is an Android audio player for local audio files, custom network audio streams, internet radio stations, and audio stored on a NAS. It combines a lightweight local library with a built-in radio directory from [radio-browser.info](https://www.radio-browser.info/), so you can organize, discover, and play audio from a single app.

## Features

### Playback
- Background playback powered by Media3 / ExoPlayer with a media notification and lock-screen controls.
- Supports MP3, AAC, HLS streams, and other formats supported by ExoPlayer.
- Play / pause, previous / next, seek bar, and a live waveform visualization on the now-playing screen.
- Sequential and random play order.
- Displays station metadata such as country/region, codec, bitrate, format, album, and live status.
- Graceful error handling for offline or unavailable stations.

### Radio Channels
- Import all radio stations for a country/region in one tap, automatically grouped by province/state.
- Browse channels by category and play any station directly from the list.
- Favorite stations for quick access.
- Multi-select mode to favorite, add to a category, or share channels.
- Export the current channel list as EXTINF text to the clipboard or share it with other apps.

### Channel Discovery
- One-tap import of country/region radio channels.
- Search stations by name, country, language, and tag — combine any of the conditions.
- Browse the most popular stations by click count.
- Long-press or use the overflow menu to enter multi-select mode and add multiple stations to favorites or categories at once.

### Local & Network Audio
- Add local audio files from the device and import metadata (title, artist, album, cover art, etc.).
- Add custom network audio by name and URL (direct MP3 file or stream URL).
- Add audio from a NAS via WebDAV, including browsing folders and selecting multiple files.
- Organize audio into user-defined categories.
- Check link validity for stored audio and remove invalid entries in bulk.
- Duplicate detection when importing files.

### NAS Integration
- Manage multiple NAS servers with WebDAV (e.g. Synology, Nextcloud, and other WebDAV-compatible services).
- Credentials are stored locally; passwords are encrypted with the Android Keystore.
- Optional "allow insecure SSL" for self-signed certificates.
- Connection testing before saving a server.
- NAS audio is cached in the app-private cache directory for smoother playback.

### Settings & Privacy
- User agreement and privacy statement built into the app.
- No personal data is collected or uploaded; audio records, favorites, categories, and server settings stay on the device.
- Feedback / report contact: reelapps@163.com

## Screenshots

| Favorites | Channels |
| --- | --- |
| ![Favorites](docs/ui/favorites.png) | ![Channels](docs/ui/channels.png) |

| Discover | Popular Stations |
| --- | --- |
| ![Discover](docs/ui/discover.png) | ![Popular stations](docs/ui/discover-popular.png) |

| Now Playing | Add Audio |
| --- | --- |
| ![Now Playing](docs/ui/detail.png) | ![Add audio](docs/ui/local-add-dialog.png) |

| NAS Management | Settings |
| --- | --- |
| ![NAS management](docs/ui/nas-manage.png) | ![Settings](docs/ui/settings.png) |

## Tech Stack

- Kotlin, Android Views / ViewBinding
- AndroidX AppCompat, Material Components, RecyclerView, Lifecycle (ViewModel / LiveData)
- Media3 ExoPlayer, Media3 Session, Media3 HLS
- Room-free lightweight SQLite helper for station persistence
- Custom WebDAV client and XML parser
- Radio directory API: radio-browser.info

## Project Structure

```
app/src/main/java/com/ron/reelaudio/
├── data/          # Local DB, preferences, NAS/WebDAV client, importers, radio API
├── domain/        # Models, playback engine, audio link validity checks
├── playback/      # Background playback service
├── ui/            # Activities, fragments, adapters, dialogs
└── util/          # URL, EXTINF, province, and logging helpers
```

## Build

Requirements:
- Android SDK (compileSdk 37, minSdk 28)
- JDK 11+

```powershell
.\gradlew.bat assembleDebug
```

The APK is generated under `app/build/outputs/apk/debug/`.

Signing is optional and controlled by `CERTIFICATE_*` entries in `local.properties`.

## Notes

- Network radio data is provided by the public radio-browser.info service; availability of individual stations is not guaranteed.
- Network access is required for radio discovery and streaming; notification permission is used for playback controls.
