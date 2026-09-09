# Keep HomeFragment (accessed via reflection in AnimeAdapter)
-keep class com.example.anime.HomeFragment { *; }

# Keep data models used via reflection
-keep class com.example.anime.models.AnimeItem { *; }

# Keep Glide module (required for @GlideModule annotation processing)
-keep class com.example.anime.MyAppGlideModule { *; }

# Keep all models for Gson serialization/deserialization
-keep class com.example.anime.models.** { *; }

# Gson TypeToken reads its generic type from the class Signature at runtime.
# R8 removed it from the anonymous TypeToken used for the Home carousel,
# causing release builds to crash while opening Home.
-keepattributes Signature
-keep,allowobfuscation,allowoptimization class * extends com.google.gson.reflect.TypeToken

# Firestore maps these cloud payloads through JavaBean reflection. Their class,
# getter and setter names must remain stable so release builds keep the same
# document schema as debug builds (for example, episodeUrl instead of a/b/c).
-keep class com.example.anime.data.models.** { *; }

# Keep line numbers for crash debugging
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
