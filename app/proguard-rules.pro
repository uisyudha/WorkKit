# WorkBench Native Compose ProGuard rules
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keepclassmembers class kotlinx.serialization.** { *; }
-dontwarn org.mozilla.geckoview.**
-keep class com.chaquo.** { *; }
-keep class com.workkit.workbench.feature.videograb.VideoGrabCallbackBridge { *; }
-dontwarn com.chaquo.**
