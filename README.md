# DuoFold Reader

A foldable-first Android e-book & comic reader built for the **Samsung Galaxy Z Fold 7 & Fold 8**, inspired by the dual-screen reading experience.

## Features

- **Foldable Two-Page Book Spread & Hinge Awareness**
  - Uses Jetpack WindowManager (`WindowInfoTracker` + `FoldingFeature`) to detect unfolded/book posture and split left/right pages across the physical hinge gutter with spine shadow.
  - Adapts seamlessly to a single-page view when folded on the cover screen.
- **3D Page-Turn & Book-Opening Animations**
  - Interactive drag-and-release 3D perspective page curl (`rotationY` around the spine, dynamic cast shadow, and back-of-page reveal) plus spring-animated tap-to-turn and Smooth Slide mode.
  - 3D cover-flip animation when opening books from the shelf.
- **Outer Cover Display Presentation**
  - Uses Jetpack WindowManager `WindowAreaController` (`OPERATION_PRESENT_ON_AREA` / `RearDisplayPresentationSession`) with a `DisplayManager` secondary `Presentation` fallback to display the current book's cover art, spine crease, and reading progress on the outer cover display while reading on the inner screen.
  - Includes an in-app **Preview** modal in the reader HUD.
- **Supported Formats**
  - **EPUB** (`.epub`) — OPF/NCX/HTML parser, cover extraction, TOC, dynamic re-pagination, 5 reading themes (Warm Paper, Daylight, Sepia, Sage, Midnight OLED), font family & size controls.
  - **Comics** (`.cbz` & `.cbr`) — Natural page sorting and memory-safe bitmap decoding.
  - **PDF** (`.pdf`) — Native `PdfRenderer` rendering.
- **Three Book Sources**
  1. **Local Device Storage** — Android Storage Access Framework (`OpenDocument`) + `ACTION_VIEW` intent filters.
  2. **Google Drive** — OAuth 2.0 PKCE sign-in, folder navigation, search, and streaming download.
  3. **Free Online Libraries** — Live search & one-tap download from **Project Gutenberg (Gutendex)**, **Standard Ebooks (OPDS)**, and **Internet Archive Public Domain Comics**.

## Installing on Your Fold 7 / Fold 8

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Google Drive OAuth Setup

1. In Google Cloud Console, enable the **Google Drive API**.
2. Create an **OAuth 2.0 Client ID** (Android / Installed app) with package name `com.duofold.reader` (or redirect URI `com.duofold.reader:/oauth2redirect`).
3. Paste the Client ID into the **Google Drive** tab in the app and tap **Sign in with Google**.
