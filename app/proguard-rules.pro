# Keep kotlinx.serialization generated serializers for models used in network payloads.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.personal.aiassistant.**$$serializer { *; }
-keepclassmembers class com.personal.aiassistant.** {
    *** Companion;
}
