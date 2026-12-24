# Privacy Policy for PaperX

**Effective Date:** December 2026

PaperX is built to be **100% offline and private**.

## 1. Information We Collect
PaperX collects **no personal data, no files, no photos, no analytics, no diagnostics, and no advertising identifiers**. The app does not declare the Android `INTERNET` permission and cannot send data over the network.

## 2. Permissions Used
- **`CAMERA` (optional):** Requested only when opening *Scan to PDF* to capture document photos. You may deny camera permission and still import images with the Android Photo Picker.
- **Storage Access Framework & Photo Picker:** PaperX declares **no** broad storage permissions (`READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`, `READ_MEDIA_IMAGES`, `MANAGE_EXTERNAL_STORAGE`).

## 3. On-Device Data Handling & Temporary Decrypted Cache
- **Private App Storage:** Imported PDFs (`files/documents/`), saved handwritten signatures (`files/signatures/`), document metadata and bookmarks (local Room database `paperx_db`), and app preferences (DataStore `paperx_prefs`) are stored inside Android's sandboxed app-private storage.
- **Passwords & Temporary Decrypted Files:** Passwords entered to lock or unlock PDFs are never saved, logged, or transmitted. When you unlock a password-protected PDF to view or print it, PaperX writes a **temporary decrypted copy** inside its private cache directory (`cache/temp/`). That directory is never exposed through `FileProvider`. The temporary copy is deleted when you leave the reader, and any stale copy left behind after an unexpected crash or force-stop is automatically deleted the next time PaperX starts.
- **Android Cloud Backup & Device Transfer:** PaperX explicitly excludes user PDFs, saved signatures, the local Room database, and DataStore preferences from both Android Cloud Backup and device-to-device transfer (`backup_rules.xml` and `data_extraction_rules.xml`). Temporary cache directories are also excluded by Android.
- **Deletion Controls:** You can delete documents, saved signatures, and temporary caches at any time inside PaperX, or erase everything by uninstalling the app or clearing app storage in Android Settings.

## 4. Third-Party Services
PaperX includes **no** Firebase, cloud backends, analytics SDKs, ad networks, or payment processors.

## 5. Play Store Hosting Note
Before submitting to Google Play Console, publish this policy at a publicly accessible HTTPS URL and link it in **App content → Privacy policy**.
