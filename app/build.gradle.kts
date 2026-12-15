plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.six0k.space"
    compileSdk = 35

    defaultConfig {
        // Document-start JavaScript (androidx.webkit) needs API 26+ WebViews
        // in practice; minSdk 26 also keeps the WebView behaviour consistent.
        minSdk = 26
        targetSdk = 35
        versionCode = 11100
        versionName = "1.11.0"
    }

    buildTypes {
        release {
            // Unsigned until a release keystore is configured (see README).
            // The debug build is signed with the debug key and installable
            // as-is, which is what CI uploads.
            isMinifyEnabled = false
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
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    // Only dependency: document-start JavaScript (the Android equivalent of
    // WKUserScript at document start) so bridge.js/stub.js run before the
    // page's own scripts, exactly like on iOS and in the extension.
    implementation("androidx.webkit:webkit:1.12.0")
}
