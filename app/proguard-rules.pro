# Keep JNI bridge classes and callback methods
-keep class com.localmind.departmentai.domain.inference.LlamaNativeBridge { *; }
-keep interface com.localmind.departmentai.domain.inference.LlamaTokenCallback { *; }
-keep class com.localmind.departmentai.domain.inference.LlamaNativeBridge$TokenCallback { *; }

# Keep PdfBox-Android classes required at runtime via reflection
-keep class com.tom_roush.pdfbox.** { *; }
-keep class com.tom_roush.fontbox.** { *; }
-keep class com.tom_roush.harmony.** { *; }
-dontwarn java.awt.**
-dontwarn javax.imageio.**
-dontwarn org.bouncycastle.**
-dontwarn org.apache.commons.logging.**
-dontwarn com.gemalto.jp2.**
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**

# Coroutines
-dontwarn kotlinx.coroutines.**
