# WorkBench SATUSEHAT & JKN Plugin ProGuard / R8 rules
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable

# Kotlinx Serialization
-keepclassmembers class kotlinx.serialization.** { *; }
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault
-keepclassmembers class * {
    *** Companion;
}
-keepclasseswithmembers class * {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.workkit.workbench.plugin.health.**$$serializer { *; }
-if @kotlinx.serialization.Serializable class com.workkit.workbench.plugin.health.**
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}

# OkHttp / Security Crypto (Tink) optional compile-only warnings
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
