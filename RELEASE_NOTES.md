### DuoFold Reader v1.1.0

#### What's New
- **GitHub Releases In-App Updater** (SiteVault-inspired)
  - Automatic launch update checks against public GitHub Releases on `wasney/DuoFoldReader`.
  - Settings toggles for **Auto-Check for Updates** and **Include Beta Versions** (opt in to pre-release/beta channels).
  - Manual **Check for Updates** button with SemVer ordering (`stable > beta.10 > beta.2`) and safe browser APK download handoff.
- **Built-in MangaDex Integration**
  - Browse latest and demographic-filtered manga (`Shounen`, `Seinen`, `Shoujo`, `Josei`), search titles, inspect chapter lists (filtering out empty or external-only links), and download chapters directly as offline CBZ archives with series cover art.
- **Custom OPDS Catalogs (Komga, Kavita, Suwayomi-Server & Calibre-Web)**
  - Add any OPDS 1.x server with optional HTTP Basic Auth, LAN HTTP support, pagination, and per-server default reading direction.
  - Includes quick-fill presets — including **Suwayomi-Server** to bridge your Mihon/Foldchiyomi extensions into DuoFold Reader.
- **Enhanced Internet Archive Comics & Manga**
  - Added quick filters for **Golden Age**, **Manga**, **Sci-Fi**, and **Graphic Novels**, plus robust metadata parsing.
- **Right-to-Left (RTL) Manga Reading Mode**
  - Per-book `LTR` / `RTL` toggle saved in Room (with seamless `MIGRATION_1_2` so existing libraries and progress stay intact).
  - Reverses spread slot placement, 3D page-turn curl physics, tap zones, swipe direction, and the reader tutorial overlay.
- **Fold 7 Outer Cover Screen Polish**
  - Responsive header sizing and horizontal scrolling filter chips across Library, Google Drive, and Discover.
