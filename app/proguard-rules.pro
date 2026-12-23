# PaperX ProGuard / R8 Rules

# --- PDFBox-Android (Apache 2.0) ---
-keep class com.tom_roush.pdfbox.** { *; }
-dontwarn com.tom_roush.pdfbox.filter.JPXFilter

# --- Bouncy Castle (bundled transitively by PDFBox-Android for AES PDF encryption) ---
-keep,includedescriptorclasses class org.bouncycastle.** { *; }
-dontwarn org.bouncycastle.**
-keep class org.spongycastle.** { *; }
-dontwarn org.spongycastle.**

# --- Optional JP2 Image Decoder warnings ---
-dontwarn com.gemalto.jp2.**

# --- Java2D CMM notices ---
-dontnote sun.java2d.cmm.kcms.KcmsServiceProvider
-dontwarn sun.java2d.**

# --- Room Database ---
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**
