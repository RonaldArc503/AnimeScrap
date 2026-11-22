# Keep HomeFragment (accessed via reflection in AnimeAdapter)
-keep class com.example.anime.HomeFragment { *; }

# Keep data models used via reflection
-keep class com.example.anime.models.AnimeItem { *; }
-keep class com.example.anime.offline.OfflineEpisode { *; }
# Persisted DownloadRequest parcels contain StreamKey's class name.
-keepnames class androidx.media3.common.StreamKey

# Gson persists these outside models/. Keep names, constructors and List<AnimeItem>'s
# generic signature: a raw list is restored as LinkedTreeMap and breaks both screens.
-keep class com.example.anime.home.DubbedCatalogRepository$Page { *; }
-keep class com.example.anime.home.DubbedCatalogRepository$State { *; }

# Keep Glide module (required for @GlideModule annotation processing)
-keep class com.example.anime.MyAppGlideModule { *; }

# Keep all models for Gson serialization/deserialization
-keep class com.example.anime.search.SearchMetadata { *; }
-keep enum com.example.anime.search.SearchMetadata$Status { *; }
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

# Keep tracking models and state for JSON serialization/deserialization
-keep class com.example.anime.tracking.** { *; }
-keepclassmembers class com.example.anime.tracking.** { *; }

# Keep Room entities and DAOs
-keep class com.example.anime.data.local.entity.** { *; }
-keepclassmembers class com.example.anime.data.local.entity.** { *; }
-keep class com.example.anime.data.local.dao.** { *; }
-keepclassmembers class com.example.anime.data.local.dao.** { *; }

# Keep data sync models and remote services
-keep class com.example.anime.data.sync.** { *; }
-keepclassmembers class com.example.anime.data.sync.** { *; }
-keep class com.example.anime.data.remote.** { *; }
-keepclassmembers class com.example.anime.data.remote.** { *; }

# Preserve signatures, inner classes, enclosing methods, and annotations
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*

# Keep line numbers for crash debugging
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# App-owned AndroidX field used only to set native scroll friction once.
-keepclassmembers class androidx.core.widget.NestedScrollView {
    android.widget.OverScroller mScroller;
}
