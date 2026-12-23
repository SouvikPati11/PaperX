# PaperX — Offline Android PDF Suite

PaperX is a native Kotlin & Jetpack Compose Android application for reading, scanning, organizing, editing, signing, and protecting PDF files **100% offline**.

- **Zero Firebase / backend / cloud uploads**
- **Zero ads, analytics, login, or subscriptions**
- **Zero `INTERNET` or broad storage permissions**
- **Red & White minimal UI** with pastel tool cards and dark mode reading support
- **Targets API 37** (exceeding Google Play's Android 16 / API 36 requirement), `minSdk 24`

## Features

- **PDF Reader**: Native `PdfRenderer` display with pinch-to-zoom, pan, page stepper, jump-to-page, offline full-text search, bookmarks, dark invert reading mode, print, share, and SAF export.
- **File Manager**: `All`, `Recent`, and `Favorites` tabs, instant search, sorting, rename, duplicate, delete, file info, SAF `OpenDocument` import, `CreateDocument` Save As, and `FileProvider` share.
- **Merge PDF**: Combine multiple PDFs in a custom order.
- **Split PDF**: Extract validated page ranges (e.g. `1-3, 5`) or split every page into separate PDFs.
- **Compress PDF**: Low, Medium, and High image recompression presets with before/after size reporting.
- **Image to PDF**: Multi-select images via Android's zero-permission Photo Picker, reorder, and export as `A4`, `Letter`, or `Fit Image`.
- **Scan to PDF**: CameraX viewfinder with flash, camera switch, framing overlay, filters (`Original`, `B&W`, `Grayscale`, `Enhanced`), crop, rotate, multi-page review, and Photo Picker fallback.
- **Rotate, Crop, Reorder & Delete Pages**: Thumbnail-driven page management with live crop margin preview.
- **PDF Editor & Signature Studio**: Highlight, Text notes, Freehand draw, reusable handwritten Signatures, Eraser, Undo/Redo, color swatches, and permanent PDF flattening.
- **Password Protect & Unlock**: Real AES-128 encryption and decryption via Apache 2.0 PDFBox-Android.
- **Compliance Built-In**: Offline Privacy Policy, Data Safety summary, and Open-Source Licenses screens.

## Verified Library Licenses

| Library | License | Purpose |
| :--- | :--- | :--- |
| `com.tom-roush:pdfbox-android:2.0.27.0` | Apache 2.0 | Merge, split, compress, rotate, crop, text search, annotations, AES encryption |
| Bouncy Castle (transitive) | Bouncy Castle (MIT-style) | AES cryptography for PDF encryption |
| AndroidX / Compose / Material 3 / Room / DataStore / Navigation | Apache 2.0 | UI, local metadata DB, preferences, routing |
| CameraX (Core, Camera2, Lifecycle, View) | Apache 2.0 | Document scanning viewfinder & capture |
| Coil Compose | Apache 2.0 | Local photo thumbnail decoding |
| Kotlin Coroutines | Apache 2.0 | Async background processing |
| Plus Jakarta Sans & Inter (local `.ttf`) | SIL OFL 1.1 | Offline bundled typography |

## Local Build Commands

```bash
# Run unit & Robolectric tests
./gradlew :app:testDebugUnitTest

# Build Debug APK
./gradlew :app:assembleDebug

# Build Release APK (signed via environment variables)
KEYSTORE_PATH=/path/to/my-upload-key.jks STORE_PASSWORD=... KEY_PASSWORD=... ./gradlew :app:assembleRelease

# Build Signed Release AAB (for Google Play)
KEYSTORE_PATH=/path/to/my-upload-key.jks STORE_PASSWORD=... KEY_PASSWORD=... ./gradlew :app:bundleRelease
```

## GitHub Actions CI/CD & Signing Secrets

The workflow at `.github/workflows/android-ci.yml` runs tests, lint, Debug APK, Release APK, and signed Release AAB.

Add these **Repository Secrets** in **GitHub → Settings → Secrets and variables → Actions** (never commit keystores or passwords):

1. `RELEASE_KEYSTORE_BASE64`: Base64-encoded upload keystore (`base64 -w 0 my-upload-key.jks`)
2. `STORE_PASSWORD`: Keystore password
3. `KEY_PASSWORD`: Key password (alias defaults to `upload` in `app/build.gradle.kts`)

## Documentation

- [PRIVACY_POLICY.md](PRIVACY_POLICY.md)
- [DATA_SAFETY.md](DATA_SAFETY.md)
- [AUDIT.md](AUDIT.md)
