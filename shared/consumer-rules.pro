# Keep rules for the shared module, applied when the app shrinks its release build with R8.
# kotlinx.serialization and Room ship their own for generated serializers and databases, and nothing here is read by reflection.
