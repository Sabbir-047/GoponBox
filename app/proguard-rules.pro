# Preserve line numbers for stack traces
-keepattributes SourceFile,LineNumberTable

# Room Database & Entities
-keep class com.cactus.goponbox.data.db.** { *; }
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# AndroidX Biometric
-keep class androidx.biometric.** { *; }

# Kotlin Coroutines
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-dontwarn kotlinx.coroutines.flow.**
