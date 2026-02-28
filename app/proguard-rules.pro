# Proguard rules for VeritasAI

# Keep Supabase classes
-keep class io.github.jan.supabase.** { *; }
-keep class io.ktor.** { *; }
-dontwarn java.lang.management.**

# Keep TensorFlow Lite classes
-keep class org.tensorflow.lite.** { *; }

# Keep Coil classes
-keep class coil.** { *; }
-keep interface coil.** { *; }

# Keep Kotlin Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}

-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keep,includedescriptorclasses class com.veritasai.app.**$$serializer { *; }
-keepclassmembers class com.veritasai.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.veritasai.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}
