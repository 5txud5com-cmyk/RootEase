plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

fun resolveConfigProp(key: String, defaultVal: String): String {
    val envVal = System.getenv(key)
    if (!envVal.isNullOrBlank()) return envVal
    val propVal = project.findProperty(key)?.toString()
    if (!propVal.isNullOrBlank()) return propVal
    return defaultVal
}

android {
    namespace = "io.rootease"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.rootease"
        minSdk = 29
        targetSdk = 35
        versionCode = 6
        versionName = "0.6.0-alpha01"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField(
            "String",
            "CLOUD_BASE_URL",
            "\"${resolveConfigProp("ROOTEASE_CLOUD_BASE_URL", "https://raw.githubusercontent.com/5txud5com-cmyk/RootEase/main/cloud-data")}\""
        )
        buildConfigField(
            "String",
            "INTEGRITY_WORKER_URL",
            "\"${resolveConfigProp("ROOTEASE_INTEGRITY_WORKER_URL", "https://rootease-integrity-worker.YOUR_SUBDOMAIN.workers.dev")}\""
        )
        buildConfigField(
            "String",
            "GITHUB_REPO",
            "\"${resolveConfigProp("ROOTEASE_GITHUB_REPO", "5txud5com-cmyk/RootEase")}\""
        )
    }

    signingConfigs {
        create("release") {
            val keystorePath = System.getenv("KEYSTORE_PATH") ?: "release.keystore"
            val keystoreFile = file(keystorePath)
            if (keystoreFile.exists()) {
                storeFile = keystoreFile
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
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
            val releaseSigning = signingConfigs.getByName("release")
            signingConfig = if (releaseSigning.storeFile?.exists() == true) {
                releaseSigning
            } else {
                signingConfigs.getByName("debug")
            }
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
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

    androidResources {
        generateLocaleConfig = false
        noCompress += "zip"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)

    implementation(libs.libsu.core)
    implementation(libs.libsu.io)
    implementation(libs.play.integrity)

    testImplementation(libs.junit)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
