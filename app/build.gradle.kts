plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.zkeys.keyboard"
    compileSdk = 36

    buildFeatures {
        compose = true
    }

    defaultConfig {
        applicationId = "com.zkeys.keyboard"
        minSdk = 26
        targetSdk = 36
        versionCode = 4
        versionName = "1.2.1"
        // x86/x86_64 нужны только эмулятору; нативные библиотеки MediaPipe для ARM заметно легче.
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // подпись debug-ключом, чтобы release-APK сразу устанавливался (быстрый, с R8)
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    packaging {
        // Сжимаем нативные библиотеки внутри APK — файл для скачивания заметно меньше.
        jniLibs {
            useLegacyPackaging = true
        }
    }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("com.google.mediapipe:tasks-genai:0.10.27")

    // Jetpack Compose: панель подсказок (SuggestionStrip)
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.runtime:runtime")

    // Lifecycle/ViewModel/SavedState нужны ComposeView внутри InputMethodService.
    // Явно подключаем Android-варианты KMP-артефактов, чтобы классы ViewTree*Owner
    // гарантированно попали в compile classpath.
    implementation("androidx.lifecycle:lifecycle-runtime:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-android:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-android:2.8.7")
    implementation("androidx.savedstate:savedstate:1.2.1")

    // Корутины для фонового движка подсказок
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
}
