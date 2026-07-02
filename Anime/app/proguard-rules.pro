# Keep HomeFragment (accessed via reflection in AnimeAdapter)
-keep class com.example.anime.HomeFragment { *; }

# Keep data models used via reflection
-keep class com.example.anime.models.AnimeItem { *; }

# Keep Glide module (required for @GlideModule annotation processing)
-keep class com.example.anime.MyAppGlideModule { *; }

# Keep all models for Gson serialization/deserialization
-keep class com.example.anime.models.** { *; }

# Keep line numbers for crash debugging
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile