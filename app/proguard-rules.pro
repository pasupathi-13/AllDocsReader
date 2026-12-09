# Add project specific ProGuard rules here.

# Room Database
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
-keepattributes Signature
-keepattributes *Annotation*

# PDFBox Android
-keep class com.tom_roush.pdfbox.** { *; }
-dontwarn com.tom_roush.pdfbox.**

# Keep data models
-keep class com.pa.pdfreader.data.models.** { *; }
-keep class com.pa.pdfreader.data.local.entities.** { *; }

# Keep Android print bridge & converters
-keep class android.print.PdfPrintHelper** { *; }
-dontwarn android.print.**
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
