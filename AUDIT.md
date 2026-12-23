# PaperX Security, Dependency, Compatibility & Performance Audit

## 1. Security & Privacy Audit
- **Permissions**: Verified only `android.permission.CAMERA` (optional, runtime-requested with rationale and Photo Picker fallback) and `<uses-feature android:name="android.hardware.camera.any" android:required="false" />`.
- **Network Isolation**: `android.permission.INTERNET` is NOT declared. Firebase, Google Services, Retrofit, OkHttp, and Moshi were removed from Gradle.
- **File Sharing**: Uses `androidx.core.content.FileProvider` (`${applicationId}.fileprovider`) with `exported="false"` and explicit `res/xml/file_paths.xml` scoping.
- **Filename Safety**: `FormatUtils.sanitizePdfFileName` strips path traversal characters (`\ / : * ? " < > |`) and enforces `.pdf` extension.
- **Credentials & Signing**: Release signing reads `KEYSTORE_PATH`, `STORE_PASSWORD`, and `KEY_PASSWORD` strictly from environment variables / GitHub Secrets. No secrets committed.
- **Encryption**: Password Protection uses `StandardProtectionPolicy` with AES-128 via Apache 2.0 PDFBox-Android + Bouncy Castle. Passwords are never saved to disk.

## 2. Dependency & License Audit
- `com.tom-roush:pdfbox-android:2.0.27.0` — **Apache 2.0** (verified)
- `org.bouncycastle:*` (transitive) — **Bouncy Castle License (MIT-style)**
- `androidx.*` (Compose, Material 3, Room, DataStore, Navigation, CameraX, Core) — **Apache 2.0**
- `io.coil-kt:coil-compose:2.7.0` — **Apache 2.0**
- `org.jetbrains.kotlinx:kotlinx-coroutines-*` — **Apache 2.0**
- `Plus Jakarta Sans` & `Inter` bundled `.ttf` — **SIL OFL 1.1**
- Zero GPL/AGPL copyleft dependencies, zero ad/tracker SDKs.

## 3. Compatibility Audit
- `minSdk = 24` (Android 7.0), `compileSdk = 37`, `targetSdk = 37` (exceeds Android 16 / API 36 requirement).
- Edge-to-edge enabled (`enableEdgeToEdge()`) with safe status/navigation bar insets.
- Adaptive layout switches bottom `NavigationBar` to `NavigationRail` at `>= 600.dp`.
- Password-protected PDFs decrypt cleanly via PDFBox to a temporary cache file (deleted on screen dispose) so Android `PdfRenderer` works on all API 24–37 devices.

## 4. Performance & Memory Audit
- All heavy PDF and bitmap operations run on `Dispatchers.IO`.
- `PDFBox` loads documents using `MemoryUsageSetting.setupTempFileOnly()` to prevent heap exhaustion on large PDFs.
- `NativePdfRenderer` wraps `PdfRenderer` in a `Mutex` with an `LruCache` bounded to 1/8 of JVM max memory (8–36 MB).
- Image decoding uses `inSampleSize` downsampling and EXIF rotation correction before processing; temporary bitmaps are recycled immediately after saving.
- `proguard-rules.pro` includes keep rules for `pdfbox-android`, `bouncycastle`, and `Room` for safe R8 shrinking.
