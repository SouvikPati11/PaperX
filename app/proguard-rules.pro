# PaperX ProGuard / R8 Rules
# Keep rules are scoped strictly to reflection entry points and required crypto providers
# so R8 can strip unused classes (including unused BouncyCastle PQC/EST/TLS packages).

# --- PDFBox-Android (Apache 2.0) ---
# PDFBox instantiates SecurityHandler subclasses via reflection (SecurityHandlerFactory)
-keep,allowobfuscation class * extends com.tom_roush.pdfbox.pdmodel.encryption.SecurityHandler {
    public <init>(...);
}
# Matches PDFBox-Android consumer rules for document interchange / accessibility trees
-keep,allowobfuscation class com.tom_roush.pdfbox.pdmodel.documentinterchange.** { *; }
# PDNumberTreeNode instantiates COSObjectable values via reflection using COSBase/COSDictionary constructors
-keepclassmembers,allowobfuscation class * implements com.tom_roush.pdfbox.pdmodel.common.COSObjectable {
    public <init>(com.tom_roush.pdfbox.cos.COSBase);
    public <init>(com.tom_roush.pdfbox.cos.COSDictionary);
}
# PDFBox Android asset/resource loader and standard PDF filters
-keep class com.tom_roush.pdfbox.android.** { *; }
-keep class com.tom_roush.pdfbox.filter.** { *; }
-dontwarn com.tom_roush.pdfbox.filter.JPXFilter
-dontwarn com.gemalto.jp2.**

# --- Bouncy Castle (targeted rules for PDFBox AES/RC4/CMS/ASN.1 encryption & decryption) ---
# Intentionally avoids `-keep class org.bouncycastle.** { *; }` so R8 can strip unused
# packages such as `org.bouncycastle.pqc.**`, `org.bouncycastle.est.**`, and `org.bouncycastle.tls.**`.
-keep class org.bouncycastle.jce.provider.BouncyCastleProvider {
    public <init>();
    *;
}
-keep class org.bouncycastle.jcajce.provider.config.** { *; }
-keep class org.bouncycastle.jcajce.provider.util.** { *; }
-keep class org.bouncycastle.jcajce.provider.symmetric.AES** { *; }
-keep class org.bouncycastle.jcajce.provider.symmetric.ARC4** { *; }
-keep class org.bouncycastle.jcajce.provider.symmetric.DES** { *; }
-keep class org.bouncycastle.jcajce.provider.symmetric.TripleDES** { *; }
-keep class org.bouncycastle.jcajce.provider.digest.MD5** { *; }
-keep class org.bouncycastle.jcajce.provider.digest.SHA1** { *; }
-keep class org.bouncycastle.jcajce.provider.digest.SHA256** { *; }
-keep class org.bouncycastle.jcajce.provider.digest.SHA384** { *; }
-keep class org.bouncycastle.jcajce.provider.digest.SHA512** { *; }
-keep class org.bouncycastle.jcajce.provider.asymmetric.RSA** { *; }
-keep class org.bouncycastle.jcajce.provider.asymmetric.X509** { *; }
-keep class org.bouncycastle.asn1.** { *; }
-keep class org.bouncycastle.cert.** { *; }
-keep class org.bouncycastle.cms.** { *; }
-keep class org.bouncycastle.jce.provider.X509CertificateObject { *; }
-keep class org.bouncycastle.jce.provider.BouncyCastleProviderConfiguration { *; }
-dontwarn org.bouncycastle.**
-dontwarn org.spongycastle.**

# --- Optional Java2D / AWT / Desktop notices from PDFBox ---
-dontnote sun.java2d.cmm.kcms.KcmsServiceProvider
-dontwarn sun.java2d.**
-dontwarn java.awt.**
-dontwarn javax.imageio.**

# --- Room Database ---
-keep class * extends androidx.room.RoomDatabase {
    <init>();
}
-dontwarn androidx.room.paging.**

# --- CameraX ---
# CameraX 1.5.0 ships consumer ProGuard rules; preserve camera2 provider initializer defensively.
-keep class androidx.camera.camera2.Camera2Config$DefaultProvider { *; }

# --- AndroidX FileProvider & Jetpack Compose / DataStore / Coil ---
# FileProvider is kept automatically by AAPT2 via AndroidManifest.xml.
# Compose, DataStore, and Coil rely on their library consumer rules; keep stack trace line numbers.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
