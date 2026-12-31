plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    id("com.chaquo.python")
}

android {
    namespace = "com.workkit.workbench.plugin.videograb"
    compileSdk = 35

    val pluginVersionCode = System.getenv("PLUGIN_VIDEOGRAB_VERSION_CODE")?.toIntOrNull()
        ?: System.getenv("APP_VERSION_CODE")?.toIntOrNull()
        ?: 20000001
    val pluginVersionName = System.getenv("PLUGIN_VIDEOGRAB_VERSION_NAME")?.takeIf { it.isNotBlank() }
        ?: System.getenv("APP_VERSION_NAME")?.takeIf { it.isNotBlank() }
        ?: "1.0.0"

    val useCustomKeystore = System.getenv("USE_CUSTOM_KEYSTORE") == "true"
    val customKeystoreFile = rootProject.file("android_ci_release.keystore")
    val repoDebugKeystoreFile = rootProject.file(".github/signing/debug.keystore")

    defaultConfig {
        applicationId = "com.workkit.workbench.plugin.videograb"
        minSdk = 24
        targetSdk = 35
        versionCode = pluginVersionCode
        versionName = pluginVersionName

        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    signingConfigs {
        if (useCustomKeystore && customKeystoreFile.exists()) {
            create("ciSigning") {
                storeFile = customKeystoreFile
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANDROID_KEY_ALIAS")
                keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
            }
        } else if (repoDebugKeystoreFile.exists()) {
            getByName("debug") {
                storeFile = repoDebugKeystoreFile
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (useCustomKeystore && customKeystoreFile.exists()) {
                signingConfig = signingConfigs.getByName("ciSigning")
            } else if (repoDebugKeystoreFile.exists()) {
                signingConfig = signingConfigs.getByName("debug")
            }
        }
        debug {
            isMinifyEnabled = false
            if (useCustomKeystore && customKeystoreFile.exists()) {
                signingConfig = signingConfigs.getByName("ciSigning")
            } else if (repoDebugKeystoreFile.exists()) {
                signingConfig = signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        jniLibs {
            pickFirsts += "**/libc++_shared.so"
        }
    }
}

chaquopy {
    defaultConfig {
        version = "3.11"
        val envBuildPython = System.getenv("CHAQUOPY_BUILD_PYTHON")?.takeIf { it.isNotBlank() }
        if (envBuildPython != null) {
            buildPython(envBuildPython)
        }
        pip {
            install("yt-dlp")
            install("requests")
            install("certifi")
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)

    testImplementation(libs.junit)
}
