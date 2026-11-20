# CapyGuard (SentinelEdge) R8 / ProGuard Rules

# Preserve source file and line numbers for readable crash diagnostics
-keepattributes SourceFile,LineNumberTable

# TensorFlow Lite runtime, delegates, and JNI bindings
-keep class org.tensorflow.lite.** { *; }
-dontwarn org.tensorflow.lite.gpu.**
-dontwarn org.tensorflow.lite.support.**
-dontwarn org.tensorflow.lite.nnapi.**

# Room database & generated KSP implementations
-keep class com.sentinel.edge.learning.VectorMemoryDatabase { *; }
-keep class com.sentinel.edge.learning.VectorMemoryDatabase* { *; }
-keep class com.sentinel.edge.learning.VectorMemoryDao* { *; }
-keep class com.sentinel.edge.learning.BlockedEmbeddingEntity { *; }

# WorkManager workers instantiated via reflection
-keep class com.sentinel.edge.worker.** { *; }
