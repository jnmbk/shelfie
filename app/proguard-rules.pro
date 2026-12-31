# Preserve kotlinx.serialization generated serializers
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
