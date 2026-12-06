# kotlinx.serialization: keep generated serializers for @Serializable classes
# (content models in :engine, navigation routes in :app).
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers @kotlinx.serialization.Serializable class ** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.sparklab.**$$serializer { *; }
