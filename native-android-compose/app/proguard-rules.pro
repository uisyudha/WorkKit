# WorkBench Native Compose ProGuard rules
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keepclassmembers class kotlinx.serialization.** { *; }
-dontwarn org.mozilla.geckoview.**
