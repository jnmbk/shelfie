# Shelfie

Multilingual Android application for cataloging your personal book collection from bookshelf photos and discovering missing books by your favorite authors.

> **Türkçe Özet:** Kütüphanenizdeki kitapları bir arada görmenizi sağlayan, çok dilli (Türkçe & İngilizce) Android uygulaması. Kitaplığınızın birden fazla fotoğrafını yükleyerek kitap listenizi otomatik oluşturabilir, yazarlara göre listeleme yaparken o yazarın **sizde olmayan kitaplarını** da keşfedebilirsiniz.

## Features

- **Unified Personal Library**: Browse, search (Turkish & Unicode diacritic-insensitive), filter (`All`, `Owned`, `Wishlist`), sort (`Recently Added`, `Title`, `Author`), edit notes/shelf labels, or add books manually with live Open Library & Google Books autocomplete.
- **Multi-Photo Bookshelf Scanning (Hybrid Engine)**:
  - Pick up to 10 bookshelf photos at once via the Android Photo Picker or take photos directly with the camera.
  - **Free Default (No API Key Required)**: Multi-orientation on-device **Google ML Kit OCR** (`0°`, `90°`, `270°` for horizontal and vertical book spines) paired with spatial spine clustering, publisher imprint filtering, and Open Library + Google Books catalog lookup.
  - **Optional Enhanced AI**: Add your own **Gemini Vision API** key in Settings for higher recognition accuracy on dense or heavily stylized spines, with automatic fallback to on-device OCR.
  - Cross-photo deduplication, duplicate library detection, and an interactive review screen before importing.
- **Author Directory & Missing Books Discovery**:
  - Groups your library by author and fetches each author's bibliography from **Open Library** and **Google Books** (cached locally in Room for fast offline browsing).
  - Clearly separates **In Library (Owned)**, **Missing from Library (Not Owned)**, and **Wishlist** books using Turkish/Unicode-aware title normalization and edition deduplication.
  - One-tap actions to mark missing books as **Owned** or add them to your **Wishlist**.
- **Multilingual Support (Türkçe & English)**:
  - Built-in instant language switcher (`System Default`, `Türkçe`, `English`) powered by Android Per-App Language Preferences (`AppCompatDelegate.setApplicationLocales`).

## Tech Stack

- **Language & UI**: Kotlin 2.0, Jetpack Compose, Material 3, Navigation Compose, Coil
- **Local Storage**: Room (books & cached author bibliographies), DataStore Preferences
- **Scanning & Recognition**: Unbundled Google Play Services ML Kit Text Recognition (`play-services-mlkit-text-recognition`), optional Gemini Vision REST API, EXIF-aware bitmap decoding
- **Book Catalog APIs**: Open Library API & Google Books API (via OkHttp + `kotlinx.serialization`)
- **Formatting & Quality**: Spotless + `ktlint`, git pre-commit hook, JUnit + MockWebServer unit tests
- **CI/CD & Releases**: GitHub Actions + `release-please` (automated `CHANGELOG.md`, `version.txt` / Gradle `versionName` & `versionCode`, and R8-minified GitHub Release APK assets)

## Local Development

### Prerequisites

- JDK 21 (or JDK 17+)
- Android SDK 35 (`compileSdk = 35`, `minSdk = 26`)

### Enable Pre-Commit Formatting Hook

```bash
git config core.hooksPath .githooks
```

This runs `./gradlew spotlessCheck` automatically before every commit. To auto-format code locally:

```bash
./gradlew spotlessApply
```

### Run Checks, Unit Tests & Build Release APK

```bash
./gradlew spotlessCheck testDebugUnitTest assembleRelease
```

The R8-minified, resource-shrunk APK (`en`/`tr` locales, `arm64-v8a` + `armeabi-v7a`) is generated at `app/build/outputs/apk/release/app-release.apk` (~2.2 MB).

## Versioning & Releases

This project follows [Conventional Commits](https://www.conventionalcommits.org/) and uses [release-please](https://github.com/googleapis/release-please) to manage semantic releases:

1. Push conventional commits (`feat:`, `fix:`, etc.) to `main`.
2. `release-please` opens/updates a Release Pull Request bumping `version.txt` and updating `CHANGELOG.md`.
3. Merging the Release PR tags the release, creates a GitHub Release, and automatically builds and attaches the release APK.

## License

This project is licensed under the **GNU General Public License v3.0 (GPL-3.0)** — see the [LICENSE](LICENSE) file for details.
