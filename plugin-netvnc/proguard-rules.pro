# WorkBench Network VNC Manager Plugin ProGuard / R8 rules
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable

# Room safety
-keep class * extends androidx.room.RoomDatabase { *; }

# Kotlinx Serialization
-keepclassmembers class kotlinx.serialization.** { *; }
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault
-keepclassmembers class * {
    *** Companion;
}
-keepclasseswithmembers class * {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.workkit.workbench.plugin.netvnc.**$$serializer { *; }
-if @kotlinx.serialization.Serializable class com.workkit.workbench.plugin.netvnc.**
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}

# Security Crypto (Tink) compile-only annotations
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
