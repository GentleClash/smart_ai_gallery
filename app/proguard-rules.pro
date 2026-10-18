# Keep Room SQLite entities and kotlinx.serialization models
-keep class com.smartgallery.data.local.entity.** { *; }
-keepnames class net.sqlcipher.** { *; }
-dontwarn net.sqlcipher.**
