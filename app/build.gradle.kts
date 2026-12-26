import java.io.File
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.smartgallery"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.smartgallery"
        minSdk = 31
        targetSdk = 36
        versionCode = 11
        versionName = "0.3.0"
        buildConfigField("boolean", "IS_DEV_BUILD", "false")

        ndk {
            abiFilters += listOf("arm64-v8a")
        }

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val keystoreProps = Properties().apply {
        val propsFile = file("${rootDir}/keystore.properties")
        if (propsFile.exists()) {
            propsFile.inputStream().use { load(it) }
        }
    }
    val releaseStorePath = System.getenv("KEYSTORE_FILE")?.takeIf { it.isNotBlank() }
        ?: keystoreProps.getProperty("storeFile")?.takeIf { it.isNotBlank() }
    val releaseStorePassword = System.getenv("KEYSTORE_PASSWORD")?.takeIf { it.isNotEmpty() }
        ?: keystoreProps.getProperty("storePassword")?.takeIf { it.isNotEmpty() }
    val releaseKeyAlias = System.getenv("KEY_ALIAS")?.takeIf { it.isNotBlank() }
        ?: keystoreProps.getProperty("keyAlias")?.takeIf { it.isNotBlank() }
    val releaseKeyPassword = System.getenv("KEY_PASSWORD")?.takeIf { it.isNotEmpty() }
        ?: keystoreProps.getProperty("keyPassword")?.takeIf { it.isNotEmpty() }
    val releaseKeystoreFile = releaseStorePath?.let { path ->
        val raw = File(path)
        if (raw.isAbsolute) raw else rootProject.file(path)
    }

    val customDebugKeystore = file("${rootDir}/debug.keystore")
    val activeDebugSigning = if (customDebugKeystore.exists()) {
        signingConfigs.create("debugConfig") {
            storeFile = customDebugKeystore
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    } else {
        signingConfigs.getByName("debug")
    }

    val activeReleaseSigning = if (
        releaseKeystoreFile != null &&
        releaseKeystoreFile.exists() &&
        !releaseStorePassword.isNullOrEmpty() &&
        !releaseKeyAlias.isNullOrEmpty() &&
        !releaseKeyPassword.isNullOrEmpty()
    ) {
        signingConfigs.create("releaseConfig") {
            storeFile = releaseKeystoreFile
            storePassword = releaseStorePassword
            keyAlias = releaseKeyAlias
            keyPassword = releaseKeyPassword
        }
    } else {
        activeDebugSigning
    }

    buildTypes {
        debug {
            signingConfig = activeDebugSigning
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = activeReleaseSigning
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        create("devRelease") {
            initWith(getByName("release"))
            matchingFallbacks += listOf("release")
            versionNameSuffix = "-dev"
            buildConfigField("boolean", "IS_DEV_BUILD", "true")
            signingConfig = activeReleaseSigning
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kyant.backdrop)

    // Room & SQLCipher (Vault & Hash-Persistent Schema)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.net.zetetic.sqlcipher)
    implementation(libs.androidx.sqlite.ktx)

    // Image Loading, Deep Zoom & Video Playback
    implementation(libs.coil.compose)
    implementation(libs.coil.gif)
    implementation(libs.coil.video)
    implementation(libs.subsampling.scale.image.view)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)
    implementation(libs.androidx.exifinterface)

    // On-Device AI Runtime (CPU + XNNPACK)
    implementation(libs.onnxruntime.android)

    // Biometric Vault, DataStore & WorkManager
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    debugImplementation(libs.androidx.ui.tooling)
}
