# Keep JNI bridge methods and kotlinx.serialization DTOs used across the Rust boundary
-keep class com.aetherdsp.audio.nativebridge.** { *; }
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
