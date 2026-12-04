plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.rabbitos3.launcher"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.rabbitos3.launcher"
        minSdk = 29
        targetSdk = 35
        versionCode = 7
        versionName = "2.5.0"

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        create("justinRelease") {
            storeFile = file(System.getenv("JUSTIN_KEYSTORE_FILE") ?: "justin-signing.jks")
            storePassword = System.getenv("JUSTIN_KEYSTORE_PASS") ?: "justin-launcher-v2"
            keyAlias = System.getenv("JUSTIN_KEY_ALIAS") ?: "justin"
            keyPassword = System.getenv("JUSTIN_KEY_PASS") ?: "justin-launcher-v2"
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("justinRelease")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("justinRelease")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        jniLibs {
            // Required so LiteRT-LM Backend.NPU can read extracted vendor dispatch .so files from nativeLibraryDir
            useLegacyPackaging = true
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // Google LiteRT-LM: On-device offline LLM runtime + NPU vendor dispatch runtimes (Tensor & Qualcomm)
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.19.1")
    implementation("com.google.ai.edge.litert:litert-npu-runtime-google-tensor:2.4.1")
    implementation("com.google.ai.edge.litert:litert-npu-runtime-qualcomm:2.4.1")

    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
