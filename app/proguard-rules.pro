# Room SQLite entities & generated databases
-keep class com.smartgallery.data.local.entity.** { *; }
-keep class * extends androidx.room.RoomDatabase { *; }

# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.smartgallery.**$$serializer { *; }
-keepclassmembers class com.smartgallery.** { *** Companion; }

# SQLCipher native bridge
-keep class net.sqlcipher.** { *; }
-keep class net.sqlcipher.database.** { *; }
-dontwarn net.sqlcipher.**

# SubsamplingScaleImageView reflection/constructors
-keep class com.davemorrissey.labs.subscaleview.** { *; }
-dontwarn com.davemorrissey.labs.subscaleview.**

# Coil 3 / Media3 / WorkManager safety
-keep class coil3.gif.** { *; }
-keep class coil3.video.** { *; }
-dontwarn coil3.**
-dontwarn androidx.media3.**
-dontwarn androidx.work.**
-dontwarn org.slf4j.**

# ONNX Runtime JNI bridge
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**
