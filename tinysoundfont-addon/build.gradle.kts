plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
val storeFile = rootProject.providers.gradleProperty("RELEASE_STORE_FILE").orNull
val storePassword = rootProject.providers.gradleProperty("RELEASE_STORE_PASSWORD").orNull
val keyAlias = rootProject.providers.gradleProperty("RELEASE_KEY_ALIAS").orNull
val keyPassword = rootProject.providers.gradleProperty("RELEASE_KEY_PASSWORD").orNull
val signingReady = listOf(storeFile,storePassword,keyAlias,keyPassword).all { !it.isNullOrBlank() }

android {
    namespace = "com.lumpforge.addon.tinysoundfont"
    compileSdk = 35
    ndkVersion = "27.2.12479018"
    defaultConfig {
        applicationId = "com.lumpforge.addon.tinysoundfont"
        minSdk = 30
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
        ndk { abiFilters += "arm64-v8a" }
        externalNativeBuild { cmake { cppFlags += "-std=c++17" } }
    }
    externalNativeBuild {
        cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.22.1" }
    }
    signingConfigs {
        create("release") {
            if (signingReady) {
                storeFile = file(requireNotNull(storeFile))
                storePassword = requireNotNull(storePassword)
                keyAlias = requireNotNull(keyAlias)
                keyPassword = requireNotNull(keyPassword)
            }
        }
    }
    buildTypes {
        debug { isDebuggable = false }
        release {
            if (signingReady) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
            isShrinkResources = false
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
