plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.r47u.bit2board"
    compileSdk = 36
    ndkVersion = "26.2.11394342"

    defaultConfig {
        applicationId = "com.r47u.bit2board"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            val keystorePath = System.getenv("KEYSTORE_FILE")
            val keystoreFile = keystorePath?.takeIf { it.isNotBlank() }?.let { file(it) }
            // Only use the release keystore when it is a real, non-empty file
            // with credentials; CI without signing secrets decodes an empty
            // file, which must not be treated as a valid keystore.
            if (keystoreFile != null && keystoreFile.exists() && keystoreFile.length() > 0 &&
                !System.getenv("KEYSTORE_PASSWORD").isNullOrBlank() &&
                !System.getenv("KEY_ALIAS").isNullOrBlank()
            ) {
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
            // Fall back to the debug key when no release keystore is
            // configured, so CI still produces an installable APK.
            // Adding the signing secrets switches back to release signing.
            signingConfig = signingConfigs.getByName("release").takeIf { it.storeFile != null }
                ?: signingConfigs.getByName("debug")
        }
        debug {
        }
    }

    buildFeatures {
        compose = true
    }

    androidResources {
        noCompress += listOf("dict")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:data"))
    implementation(project(":core:theme"))
    implementation(project(":feature:ime"))
    // Optional Theme Studio module (can be scoped to "regularImplementation" in a future lite/regular flavor split)
    implementation(project(":feature:themedesigner"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)

    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}
