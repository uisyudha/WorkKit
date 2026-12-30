# WorkBench Native Compose ProGuard / R8 rules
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
-keep,includedescriptorclasses class com.workkit.workbench.**$$serializer { *; }
-if @kotlinx.serialization.Serializable class com.workkit.workbench.**
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}

# GeckoView JNI & runtime classes
-keep class org.mozilla.geckoview.** { *; }
-keep class org.mozilla.gecko.** { *; }
-dontwarn org.mozilla.geckoview.**
-dontwarn org.mozilla.gecko.**

# Chaquopy Python bridge
-keep class com.chaquo.** { *; }
-keep class com.workkit.workbench.feature.videograb.VideoGrabCallbackBridge { *; }
-dontwarn com.chaquo.**

# Room & WorkManager safety
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class * extends androidx.work.ListenableWorker { public <init>(...); }

# OkHttp / Retrofit / Conscrypt optional warnings
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn retrofit2.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# SnakeYAML (transitive via GeckoView) references desktop JVM java.beans.*
-dontwarn java.beans.**
