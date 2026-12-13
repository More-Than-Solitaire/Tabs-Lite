# SourceFile and LineNumberTable keep the line numbers in stack traces (retraced with the mapping
# file). The others are read by reflection: generic types, inner classes and declared exceptions.
-keepattributes Exceptions, Signature, InnerClasses, SourceFile, LineNumberTable

# kotlinx.coroutines finds these with ServiceLoader
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}

# Volatile fields are updated by name (AtomicFieldUpdater)
-keepclassmembernames class kotlinx.** {
    volatile <fields>;
}

# Classes Firestore serializes by reflection live in :shared, whose consumer-rules.pro keeps them
