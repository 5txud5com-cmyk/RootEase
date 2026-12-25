# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class io.rootease.core.model.**$$serializer { *; }
-keepclassmembers class io.rootease.core.model.** {
    *** Companion;
}
-keepclasseswithmembers class io.rootease.core.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# libsu
-keep class com.topjohnwu.superuser.** { *; }
