# WorkBench Media Studio Plugin ProGuard / R8 rules
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable

# Media3 Transformer / Effect / ExoPlayer safety
-dontwarn androidx.media3.**
-keepclassmembers class androidx.media3.** { *; }

# Kotlinx Serialization
-keepclassmembers class kotlinx.serialization.** { *; }
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault

# Compile-only annotations referenced by Media3/Guava
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
