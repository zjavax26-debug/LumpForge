plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
val releaseStoreFile = rootProject.providers.gradleProperty("RELEASE_STORE_FILE").orNull
val releaseStorePassword = rootProject.providers.gradleProperty("RELEASE_STORE_PASSWORD").orNull
val releaseKeyAlias = rootProject.providers.gradleProperty("RELEASE_KEY_ALIAS").orNull
val releaseKeyPassword = rootProject.providers.gradleProperty("RELEASE_KEY_PASSWORD").orNull
val releaseSigningConfigured = listOf(releaseStoreFile,releaseStorePassword,releaseKeyAlias,releaseKeyPassword).all { !it.isNullOrBlank() }

android {
    namespace = "com.lumpforge.addon.tinysoundfont"
    compileSdk = 35
    ndkVersion = "27.2.12479018"
    defaultConfig {
        applicationId = "com.lumpforge.addon.tinysoundfont"
        minSdk = 30
        targetSdk = 35
        versionCode = 2
        versionName = "1.0.1"
        ndk { abiFilters += "arm64-v8a" }
        externalNativeBuild { cmake { cppFlags += "-std=c++17" } }
    }
    externalNativeBuild {
        cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.22.1" }
    }
    signingConfigs {
        create("release") {
            if (releaseSigningConfigured) {
                storeFile = file(requireNotNull(releaseStoreFile))
                storePassword = requireNotNull(releaseStorePassword)
                keyAlias = requireNotNull(releaseKeyAlias)
                keyPassword = requireNotNull(releaseKeyPassword)
            }
        }
    }
    buildTypes {
        debug { isDebuggable = false }
        release {
            if (releaseSigningConfigured) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
androidComponents {
    beforeVariants(selector().withBuildType("debug")) { variantBuilder -> variantBuilder.enable = false }
}
kotlin { compilerOptions { jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17 } }
dependencies { implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2") }
