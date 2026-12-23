# DuoFold Reader

A foldable-first Android e-book, comic & manga reader built for the **Samsung Galaxy Z Fold 7 & Fold 8**, inspired by the dual-screen reading experience.

## Features

- **Foldable Two-Page Book Spread & Hinge Awareness**
  - Uses Jetpack WindowManager (`WindowInfoTracker` + `FoldingFeature`) to detect unfolded/book posture and split left/right pages across the physical hinge gutter with spine shadow.
  - Adapts seamlessly to a single-page view when folded on the cover screen, and handles landscape horizontal hinges cleanly.
- **3D Page-Turn Animations & Manga Right-to-Left (RTL) Mode**
  - Interactive drag-and-release 3D perspective page curl (`rotationY` around the spine, dynamic cast shadow, and back-of-page reveal) plus spring-animated tap-to-turn and Smooth Slide mode.
  - Per-book **LTR / RTL** reading direction toggle stored in Room, flipping spread layout, curl physics, swipe/tap directions, and the first-launch controls guide for manga.
  - 3D cover-flip animation when opening books from the shelf.
- **Outer Cover Display Presentation**
  - Uses Jetpack WindowManager `WindowAreaController` (`OPERATION_PRESENT_ON_AREA` / `RearDisplayPresentationSession`) with a `DisplayManager` secondary `Presentation` fallback to display the current book's cover art, spine crease, and reading progress on the outer cover display while reading on the inner screen.
  - Includes an **Auto-Show Cover on Outer Display** setting and an in-app **Preview** modal in the reader HUD.
- **Supported Formats**
  - **EPUB** (`.epub`) — OPF/NCX/HTML parser, cover extraction, TOC, dynamic re-pagination, 5 reading themes (Warm Paper, Daylight, Sepia, Sage, Midnight OLED), font family & size controls.
  - **Comics & Manga** (`.cbz` & `.cbr`) — Natural page sorting and memory-safe bitmap decoding.
  - **PDF** (`.pdf`) — Native `PdfRenderer` rendering.
- **Books, Comics & Manga Sources**
  1. **Local Device Storage** — Android Storage Access Framework (`OpenDocument`) + `ACTION_VIEW` intent filters.
  2. **Google Drive** — OAuth 2.0 PKCE sign-in, folder navigation, search, and streaming download.
  3. **MangaDex** — Search manga, filter by demographic (`Shounen`, `Seinen`, `Shoujo`, `Josei`), pick readable chapters, and download as offline CBZ archives with cover art (auto-set to RTL).
  4. **Custom OPDS Catalogs** — Connect **Komga**, **Kavita**, **Calibre-Web**, or **Suwayomi-Server** (to bridge Mihon/Foldchiyomi extensions over your LAN) with optional HTTP Basic Auth and per-server RTL default.
  5. **Free Public Libraries** — **Internet Archive Comics & Manga** (with Golden Age, Manga, Sci-Fi & Graphic Novels topics), **Project Gutenberg (Gutendex)**, and **Standard Ebooks (OPDS)**.
- **In-App Updates via GitHub Releases**
  - Modeled on SiteVault/DeckVault: automatic launch check against `wasney/DuoFoldReader` releases, **Auto-Check for Updates** toggle, **Include Beta Versions** toggle, manual **Check for Updates** button, and browser APK handoff.

## Installing on Your Fold 7 / Fold 8

Download the latest signed APK from [GitHub Releases](https://github.com/wasney/DuoFoldReader/releases), or install locally:

```bash
adb install -r app/build/outputs/apk/release/DuoFoldReader-v1.1.0-release.apk
```

All local and GitHub Actions release builds share the tracked repository keystore (`app/duofold.jks`) so updates install cleanly in place without uninstalling or losing your library.

## Google Drive OAuth Setup

1. In Google Cloud Console, enable the **Google Drive API**.
2. Create an **OAuth 2.0 Client ID** (Android / Installed app) with package name `com.duofold.reader` (or redirect URI `com.duofold.reader:/oauth2redirect`).
3. Paste the Client ID into the **Google Drive** tab in the app and tap **Sign in with Google**.

## Building & CI

```bash
./gradlew testDebugUnitTest assembleRelease --no-daemon
```

Pushing a `v*` tag triggers [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml), which runs unit tests, builds the signed release APK + SHA-256 checksum, and publishes a GitHub Release (automatically marked pre-release for `-beta`, `-alpha`, `-pre`, or `-rc` tags).
