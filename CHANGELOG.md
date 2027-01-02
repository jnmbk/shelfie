# Changelog

## [0.2.0](https://github.com/jnmbk/shelfie/compare/v0.1.9...v0.2.0) (2027-01-02)


### Features

* **library:** add bulk book selection, delete with confirmation/undo and move to shelf ([c62c6cc](https://github.com/jnmbk/shelfie/commit/c62c6cc7855e981087cea45cb1f8d96e4b0b5574))

## [0.1.9](https://github.com/jnmbk/shelfie/compare/v0.1.8...v0.1.9) (2027-01-02)


### Features

* **library:** make Shelves default first tab, remove Covers tab and dead code ([b53c715](https://github.com/jnmbk/shelfie/commit/b53c715ea8fd6e59f1349731abd9b3e983275a59))

## [0.1.8](https://github.com/jnmbk/shelfie/compare/v0.1.7...v0.1.8) (2027-01-01)


### Features

* **library:** switch shelves to compact 2D spine-only view with Spine/Cover toggle ([7df4ff2](https://github.com/jnmbk/shelfie/commit/7df4ff29dd04e7a7335c7ef7f478f11c86e00d6b))

## [0.1.7](https://github.com/jnmbk/shelfie/compare/v0.1.6...v0.1.7) (2027-01-01)


### Features

* **data:** add named shelves, cover color cache and Room v2-to-v3 migration ([1fb5f65](https://github.com/jnmbk/shelfie/commit/1fb5f65f480413b2625d58003f77d0b359ed866f))
* **library:** add 3D spine shelf view, flat cover toggle and shelf naming presets ([316bf51](https://github.com/jnmbk/shelfie/commit/316bf51d39a76b908f0c63bbaa36d48ae2db03bb))
* **library:** remove stats strip and show counts in filter chips ([6d96cd9](https://github.com/jnmbk/shelfie/commit/6d96cd992ffc027e0ce46d1a439f1fa3c9926375))

## [0.1.6](https://github.com/jnmbk/shelfie/compare/v0.1.5...v0.1.6) (2027-01-01)


### Features

* **data:** add bookcases schema with v1-to-v2 migration, shelf assignments, and wishlist deduplication ([805267f](https://github.com/jnmbk/shelfie/commit/805267fcd2b27ea8b472823704ba25b19fa76a2a))
* **library:** add swipe-to-delete with undo, compact collapsible stats, 3-col cover edit mode, and shelves view ([25d11f6](https://github.com/jnmbk/shelfie/commit/25d11f6785487e696ae70b620b2456acd15d5516))
* **ui:** integrate bookcase-shelf picker across forms, detail, and scan plus duplicate notices ([0ca628f](https://github.com/jnmbk/shelfie/commit/0ca628f37e62fb1676faf07f06d5d6857530781c))

## [0.1.5](https://github.com/jnmbk/shelfie/compare/v0.1.4...v0.1.5) (2027-01-01)


### Features

* **network:** add cancellable HTTP calls, scan query cache, parallel ISBN lookup, and 429 bus ([dcbb98d](https://github.com/jnmbk/shelfie/commit/dcbb98d7e33a3f4ca64e2f77547421c5d1a38e06))
* **scanner:** pipeline multi-photo recognition with adaptive 4-worker parallel catalog matching ([84e36b2](https://github.com/jnmbk/shelfie/commit/84e36b25c47e40a0e6c2a3a30e6ba687bb5b36b0))
* **ui:** display live parallel worker status and preserve shelf ordering ([4c4d55a](https://github.com/jnmbk/shelfie/commit/4c4d55af6355f995a7a45132ea84de1877cde4df))

## [0.1.4](https://github.com/jnmbk/shelfie/compare/v0.1.3...v0.1.4) (2027-01-01)


### Features

* **scanner:** add monotonic progress calculator, live streaming, and cancellation ([a923a3c](https://github.com/jnmbk/shelfie/commit/a923a3cfff809855761f2c98ec4be50405596f94))
* **ui:** add live percentage progress card, streaming preview, and scan summary ([dcd36d5](https://github.com/jnmbk/shelfie/commit/dcd36d5332200ba5f32ab8024ce326252e121d55))

## [0.1.3](https://github.com/jnmbk/shelfie/compare/v0.1.2...v0.1.3) (2027-01-01)


### Features

* **matching:** add spaceless fuzzy title matching and sliding-window fallback queries ([5cf1007](https://github.com/jnmbk/shelfie/commit/5cf100727e38a54861ba69ec3a8f38cd2d57e36b))
* **network:** add Goodreads catalog client for Turkish book search and author works ([ae0139f](https://github.com/jnmbk/shelfie/commit/ae0139f207860fdfc639a4b5d38a4ac552769014))


### Bug Fixes

* **scanner:** tighten vertical spine stacking to avoid merging adjacent similar-colored books ([4b00b12](https://github.com/jnmbk/shelfie/commit/4b00b12c932ba331121fb298075b5cf6a1b8e562))

## [0.1.2](https://github.com/jnmbk/shelfie/compare/v0.1.1...v0.1.2) (2026-12-31)


### Features

* **scanner:** add Play Services ISBN barcode scanner and author-driven catalog fallback ([e9fb083](https://github.com/jnmbk/shelfie/commit/e9fb083bc3f9a478cca65185f0bf5c02b8e85b78))


### Bug Fixes

* **network:** use forgiving catalog queries and author-assisted match threshold for noisy OCR ([dd16ce9](https://github.com/jnmbk/shelfie/commit/dd16ce915d4d0cc60f4a93a01b39cd1ccd4030e8))
* **scanner:** use line-level OCR, shelf-gap checks, color-gated spine clustering, and upside-down suppression ([a305cf0](https://github.com/jnmbk/shelfie/commit/a305cf086f98931e649e37ff79a3f0d97460b651))


### CI/CD

* **release:** sign release APKs with persistent GitHub Secrets keystore ([85929b3](https://github.com/jnmbk/shelfie/commit/85929b3e29e0800c9a4e8fe9c67b56e4a8bfa218))

## [0.1.1](https://github.com/jnmbk/shelfie/compare/v0.1.0...v0.1.1) (2026-12-31)


### Features

* **matching:** add fuzzy title matching and perceptual cover color similarity ([e01831e](https://github.com/jnmbk/shelfie/commit/e01831ec067ab08c217cf904d201907ab39ebbb7))
* **scanner:** integrate fuzzy catalog lookup and spine-to-cover color scoring ([115d828](https://github.com/jnmbk/shelfie/commit/115d828facadcfdd8b2b883fbe2f91d555443c20))
* **settings:** align radio option rows and add Gemini API key guide with AI Studio link ([639190d](https://github.com/jnmbk/shelfie/commit/639190d37ea3c4230da3a0f60198c4cc21914e49))
* **ui:** display cover color match badge on scan candidates ([2fb76d1](https://github.com/jnmbk/shelfie/commit/2fb76d195250dd62810bb541756672ecd12bd50f))


### Bug Fixes

* **ui:** align card metadata badges inside FlowRowScope ([edf45fd](https://github.com/jnmbk/shelfie/commit/edf45fda90da2a6dbc2056c5f67d3288a94ccf23))
* **ui:** fix scan header wrapping and use FlowRow for chips and card actions ([4509556](https://github.com/jnmbk/shelfie/commit/450955615a95fa52e7569dfedc3148828a21d213))

## 0.1.0 (2026-12-31)


### Features

* **app:** wire bottom navigation shell and MainActivity ([1aa8fdc](https://github.com/jnmbk/shelfie/commit/1aa8fdc836b444a79476c9fd1e6465c29d4ce936))
* **data:** implement Room database, DataStore preferences, and library repository ([1edc8c8](https://github.com/jnmbk/shelfie/commit/1edc8c8bda5cfeb1afeb0a5de4512393892711b0))
* **domain:** add book, author, and scan models with bibliography matcher ([4f5dae1](https://github.com/jnmbk/shelfie/commit/4f5dae171d3ee6bc4172ca470f1baab97859b975))
* **i18n:** add Turkish and English localization, manifest, locale config, and icons ([013702e](https://github.com/jnmbk/shelfie/commit/013702ec86fcc04867d55fdb64c718e5125ae01c))
* **network:** add Open Library and Google Books API clients ([e8767f0](https://github.com/jnmbk/shelfie/commit/e8767f032819b9fd42da319f9ca9dc728c1ecbba))
* **scanner:** implement hybrid ML Kit OCR and Gemini Vision shelf scanner ([9c23926](https://github.com/jnmbk/shelfie/commit/9c23926182ed28247ec86571c13c8feb1a8aba1e))
* **ui:** add Material 3 theme, cover components, and DI container ([e7ab6f5](https://github.com/jnmbk/shelfie/commit/e7ab6f519b8ad8e7708fb8027efb082a3c80ec79))
* **ui:** implement authors directory and missing-books discovery screen ([da1c54b](https://github.com/jnmbk/shelfie/commit/da1c54b893281baaab5c84dac979ee39406170d9))
* **ui:** implement library catalog screen, manual add dialog, and book detail view ([2e0797d](https://github.com/jnmbk/shelfie/commit/2e0797d4d811cd6bdf96921e91937f9fb07d0c34))
* **ui:** implement multi-photo bookshelf scan and candidate review screen ([148d1c1](https://github.com/jnmbk/shelfie/commit/148d1c1a59ae5b3fabd8712fe2495e5bb338629b))
* **ui:** implement settings screen with language switcher and Gemini configuration ([b8b7ad9](https://github.com/jnmbk/shelfie/commit/b8b7ad9f737fe3285f56fee7bc3f0d6d58d0c6c7))


### Bug Fixes

* **scanner:** improve author-title split heuristic for multi-word book titles ([d4daa16](https://github.com/jnmbk/shelfie/commit/d4daa16b3e2ca737c69e67349fb41d37acfb7170))


### Performance Improvements

* **build:** switch to unbundled Play Services ML Kit and shrink release APK ([cc69206](https://github.com/jnmbk/shelfie/commit/cc692069d6200294ac726c7baff3c4f4acbef014))


### Code Refactoring

* **ui:** migrate deprecated Material icons to AutoMirrored variants ([7aa5217](https://github.com/jnmbk/shelfie/commit/7aa521721c93fc2c0d66daf8be8e63e1c97a3271))


### Documentation

* add README with feature overview, setup, formatting, and release guide ([ee82295](https://github.com/jnmbk/shelfie/commit/ee8229532e00249298bc4d4256202287ab8f1f34))
* document minified release APK build and unbundled ML Kit ([17c198f](https://github.com/jnmbk/shelfie/commit/17c198fcf2074f87ddea2da762ae74e2c19fc9df))


### Build System

* configure gradle wrapper, android application, and spotless formatting ([834d65a](https://github.com/jnmbk/shelfie/commit/834d65aef8df4f4d2688f3679a32d87376331318))


### CI/CD

* add GitHub Actions workflow for Spotless checks, unit tests, and APK builds ([5f1e851](https://github.com/jnmbk/shelfie/commit/5f1e8512bca4394ccbbd85b9e73d86c008f8f461))
* build and attach R8-minified release APK and set initial release version ([19bee88](https://github.com/jnmbk/shelfie/commit/19bee8851771035d459f7acc49051792a749922f))
* **release:** configure release-please for automated semantic releases and APK assets ([1ce2003](https://github.com/jnmbk/shelfie/commit/1ce20030a05f60770b33ba0be88314412486bb76))
