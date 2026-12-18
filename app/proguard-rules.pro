# Keep kotlinx.serialization generated serializers and the app's serializable model.
-keepattributes *Annotation*, InnerClasses, Signature, Exceptions, RuntimeVisibleAnnotations, AnnotationDefault

-keep,includedescriptorclasses class dev.embersmith.app.**$$serializer { *; }
-keep,includedescriptorclasses class dev.embersmith.app.**$Companion { *; }
-keepclassmembers class dev.embersmith.app.** {
    *** Companion;
}
-keepclasseswithmembers class dev.embersmith.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers,allowoptimization enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# OkHttp / Okio: platform integrations are optional and absent on Android.
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn org.codehaus.mojo.animal_sniffer.**
