# Preserve kotlinx.serialization generated serializers for remote API & Gemini DTOs
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keep,includedescriptorclasses class com.shelfie.app.data.remote.**$$serializer { *; }
-keepclassmembers class com.shelfie.app.data.remote.** {
    *** Companion;
}
-keepclasseswithmembers class com.shelfie.app.data.remote.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keep,includedescriptorclasses class com.shelfie.app.data.scanner.**$$serializer { *; }
-keepclassmembers class com.shelfie.app.data.scanner.** {
    *** Companion;
}
-keepclasseswithmembers class com.shelfie.app.data.scanner.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Remove verbose debug logging in release builds
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
