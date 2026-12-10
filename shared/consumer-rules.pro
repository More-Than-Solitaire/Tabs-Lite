# Keep rules for the shared module, applied when the app shrinks its release build with R8.

# Classes Firestore serializes or deserializes by reflection (the app's Firestore implementations
# read and write these with toObject / set)
-keep class com.gbros.tabslite.data.servertypes.** { *; }
-keep class com.gbros.tabslite.data.playlist.SelfContainedPlaylist { *; }
-keep class com.gbros.tabslite.data.playlist.IPlaylist { *; }
-keep class com.gbros.tabslite.data.playlist.IPlaylistEntry { *; }

# kotlinx.serialization and Room ship their own consumer rules for generated serializers and
# databases, so nothing else is needed here.
