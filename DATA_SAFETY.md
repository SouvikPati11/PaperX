# Google Play Data Safety Declaration Preparation — PaperX

Use this verified summary when completing the **App content → Data safety** form in Google Play Console:

| Question | Answer | Verification Basis |
| :--- | :--- | :--- |
| Does your app collect or share any required user data types? | **No** | Zero network permission, zero backend, zero analytics/ads SDKs |
| Is all user data encrypted in transit? | **N/A (no data transmitted)** | `android.permission.INTERNET` is absent from `AndroidManifest.xml` |
| Local storage of user data? | **On-device only** | PDFs (`files/documents/`), signatures (`files/signatures/`), Room DB (`paperx_db`), DataStore (`paperx_prefs`) stay in app-private storage |
| Password-protected PDF viewing/printing? | **Temporary private cache copy, auto-cleaned** | `unlocked_*.pdf` written to `cache/temp/` (not in `FileProvider`), deleted on reader exit and swept on app startup |
| Cloud backup / device transfer of user data? | **Excluded** | `backup_rules.xml` and `data_extraction_rules.xml` exclude `documents/`, `signatures/`, `datastore/`, and `paperx_db*` |
| Do you provide a way for users to request data deletion? | **Yes (local deletion in-app & uninstall)** | Users can delete PDFs, signatures, and cache inside the app |
| Independent security review? | **No** | Standard Play declaration |
| Ads present? | **No** | No ad libraries in `app/build.gradle.kts` |
| Financial / Account / Login features? | **No** | No login or subscriptions |
| App targets Android 16 (API 36) or higher? | **Yes** | `targetSdk = 37`, `compileSdk = 37` |
| Broad storage permissions used? | **No** | Uses SAF (`OpenDocument`/`CreateDocument`) and Photo Picker (`PickVisualMedia`) |
| Hosted HTTPS Privacy Policy URL? | **Required before Play submission** | Host `PRIVACY_POLICY.md` at a public HTTPS URL and configure it in Play Console |
