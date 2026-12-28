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
        versionCode = 11
        versionName = "1.9.0"
        resourceConfigurations += listOf("en")
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
            isUniversalApk = true
        }
    }

    // امضای پایدار: Secrets → keystore/release.p12 → debug keystore
    // امضای ثابت یعنی نسخه‌های بعدی روی نسخهٔ قبلی نصب می‌شوند و داده‌های ذخیره‌شده می‌مانند.
    signingConfigs {
        create("release") {
            val ks = System.getenv("KEYSTORE_FILE")?.let { file(it) }
                ?: file("release.keystore").takeIf { it.exists() }
                ?: rootProject.file("keystore/modemglass-release.p12").takeIf { it.exists() }
            storePassword = System.getenv("KEYSTORE_PASSWORD") ?: "modemglass-release-2026"
            keyAlias = System.getenv("KEY_ALIAS") ?: "modemglass"
            keyPassword = System.getenv("KEY_PASSWORD") ?: "modemglass-release-2026"

            // sign with every scheme the platform knows: v1 (JAR) for old/odd installers,
            // v2 for Android 7+, v3 for key rotation checks. A v2-only APK is rejected by
            // some vendor installers with "package appears to be invalid".
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
            enableV4Signing = true

            if (ks != null && ks.exists()) {
                storeFile = ks
                storeType = if (ks.extension.equals("p12", true)) "PKCS12" else "JKS"
            } else {
                storeFile = file("${System.getProperty("user.home")}/.android/debug.keystore")
                storeType = "JKS"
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
        viewBinding = false
        buildConfig = true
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

    // SSH خالص جاوا (بدون کد بومی) برای دکمه‌های CLI روی میزبان‌های SSH
    implementation("com.github.mwiede:jsch:2.28.9")

    // دوربین + تشخیص متن روی دستگاه (برای خواندن MAC از عکس)
    implementation("androidx.camera:camera-core:1.3.4")
    implementation("androidx.camera:camera-camera2:1.3.4")
    implementation("androidx.camera:camera-lifecycle:1.3.4")
    implementation("androidx.camera:camera-view:1.3.4")
    implementation("com.google.mlkit:text-recognition:16.0.1")
}
