# Add project specific ProGuard rules here.
# By default, the flags in this file are appended to flags specified
# in /usr/local/google/home/tiem/Android/Sdk/tools/proguard/proguard-android.txt
# You can edit the include path and order by changing the proguardFiles
# directive in build.gradle.kts.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# Add any project specific keep options here:

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# SourceFile,LineNumberTable preserve the line number information for
# debugging stack traces. Signature helps with types for UgApi server handshake
-keepattributes Exceptions, Signature, InnerClasses, SourceFile, LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

# ServiceLoader support
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}

# Most of volatile fields are updated with AFU and should not be mangled
-keepclassmembernames class kotlinx.** {
    volatile <fields>;
}

-keep class androidx.navigation.fragment.NavHostFragment { *; }

# classes that are serialized or deserialized by reflection (Firestore) must be kept
-keep class com.gbros.tabslite.data.servertypes.** { *; }
-keep class com.gbros.tabslite.data.playlist.SelfContainedPlaylist { *; }
-keep class com.gbros.tabslite.data.playlist.IPlaylist { *; }
-keep class com.gbros.tabslite.data.playlist.IPlaylistEntry { *; }
