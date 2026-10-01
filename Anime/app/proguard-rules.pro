# Keep HomeFragment (accessed via reflection in AnimeAdapter)
-keep class com.example.anime.HomeFragment { *; }

# Keep data models used via reflection
-keep class com.example.anime.models.AnimeItem { *; }

# Keep Glide module (required for @GlideModule annotation processing)
-keep class com.example.anime.MyAppGlideModule { *; }

# Keep all models for Gson serialization/deserialization
-keep class com.example.anime.models.** { *; }
-keep class com.example.anime.manga.models.** { *; }
-keepclassmembers class com.example.anime.manga.models.** { *; }
-keep class com.example.anime.manga.models.dto.** { *; }
-keepclassmembers class com.example.anime.manga.models.dto.** { *; }

# Keep Manga network and repository callbacks
-keep class com.example.anime.manga.network.** { *; }
-keepclassmembers class com.example.anime.manga.network.** { *; }

# Retain annotations for Gson (@SerializedName)
-keepattributes *Annotation*
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}

# Gson TypeToken rules: Preserve generic signatures and TypeToken subclasses WITHOUT allowoptimization
-keepattributes Signature
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken
-keepclassmembers class * extends com.google.gson.reflect.TypeToken { *; }

# Keep Manga models, adapters and managers completely
-keep class com.example.anime.manga.models.** { *; }
-keepclassmembers class com.example.anime.manga.models.** { *; }
-keep class com.example.anime.manga.adapters.** { *; }
-keepclassmembers class com.example.anime.manga.adapters.** { *; }
-keep class com.example.anime.manga.managers.** { *; }
-keepclassmembers class com.example.anime.manga.managers.** { *; }

# Firestore maps these cloud payloads through JavaBean reflection.
-keep class com.example.anime.data.models.** { *; }
-keepclassmembers class com.example.anime.data.models.** { *; }

# Keep line numbers for crash debugging
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
