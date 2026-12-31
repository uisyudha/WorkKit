# WorkBench Video Grab Plugin ProGuard / R8 rules
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable

# Chaquopy Python bridge
-keep class com.chaquo.** { *; }
-keep class com.workkit.workbench.plugin.videograb.VideoGrabCallbackBridge { *; }
-dontwarn com.chaquo.**

# Kotlinx Serialization
-keepclassmembers class kotlinx.serialization.** { *; }
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault

# OkHttp / optional warnings
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
