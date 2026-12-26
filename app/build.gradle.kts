plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.ramin.modemglass"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.ramin.modemglass"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"
        resourceConfigurations += listOf("fa", "en")
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
            isUniversalApk = true
        }
    }

    // امضای Release: از Environment (GitHub Secrets) یا keystore.properties
    // اگر هیچ‌کدام نباشد، به‌صورت خودکار از debug keystore استفاده می‌کند تا بیلد CI نشکند.
    signingConfigs {
        create("release") {
            val keystoreFile = System.getenv("KEYSTORE_FILE")?.let { file(it) }
                ?: project.findProperty("RELEASE_STORE_FILE")?.let { file(it as String) }
                ?: file("release.keystore").takeIf { it.exists() }
            val envStorePassword = System.getenv("KEYSTORE_PASSWORD")
                ?: project.findProperty("RELEASE_STORE_PASSWORD") as? String
            val envKeyAlias = System.getenv("KEY_ALIAS")
                ?: project.findProperty("RELEASE_KEY_ALIAS") as? String
            val envKeyPassword = System.getenv("KEY_PASSWORD")
                ?: project.findProperty("RELEASE_KEY_PASSWORD") as? String

            if (keystoreFile != null && keystoreFile.exists() && envStorePassword != null && envKeyAlias != null && envKeyPassword != null) {
                storeFile = keystoreFile
                storePassword = envStorePassword
                keyAlias = envKeyAlias
                keyPassword = envKeyPassword
            } else {
                // Fallback: debug keystore (فقط برای بیلد آزمایشی CI)
                // مسیر را همیشه ست می‌کنیم تا AGP خودش آن را بسازد اگر وجود ندارد.
                storeFile = file("${System.getProperty("user.home")}/.android/debug.keystore")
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
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            isMinifyEnabled = false
            isShrinkResources = false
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
        viewBinding = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.recyclerview)
    implementation(libs.androidx.lifecycle.runtime)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)
    implementation(libs.work.runtime)
    implementation(libs.zxing.core)
}
