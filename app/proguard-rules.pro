# Keep kotlinx.serialization classes
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.httpcall.lights.data.model.**$$serializer { *; }
-keepclassmembers class com.httpcall.lights.data.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.httpcall.lights.data.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
