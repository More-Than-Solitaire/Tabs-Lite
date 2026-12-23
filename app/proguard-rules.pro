# SourceFile and LineNumberTable keep the line numbers in stack traces (retraced with the mapping
# file). The others are read by reflection: generic types, inner classes and declared exceptions.
-keepattributes Exceptions, Signature, InnerClasses, SourceFile, LineNumberTable

# Don't keep kotlinx.coroutines' MainDispatcherFactory or CoroutineExceptionHandler: R8 then can't replace finding them
# with ServiceLoader, which reads the APK on the main thread at startup, with creating them directly

# Volatile fields are updated by name (AtomicFieldUpdater)
-keepclassmembernames class kotlinx.** {
    volatile <fields>;
}

