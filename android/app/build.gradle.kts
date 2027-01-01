plugins {
    id("com.android.application")
    id("kotlin-android")
    // The Flutter Gradle Plugin must be applied after the Android and Kotlin Gradle plugins.
    id("dev.flutter.flutter-gradle-plugin")
}

// CI reads the durable app-specific key from encrypted repository secrets.
val persistentStorePath = System.getenv("PUSH2UNLOCK_KEYSTORE_PATH")
val persistentStorePassword = System.getenv("PUSH2UNLOCK_KEYSTORE_PASSWORD")
val persistentSigning = !persistentStorePath.isNullOrBlank() && !persistentStorePassword.isNullOrBlank()

android {
    namespace = "com.example.push2unlock"
    compileSdk = 36  // Updated for camera and usage_stats compatibility
    ndkVersion = flutter.ndkVersion

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    kotlinOptions {
        jvmTarget = JavaVersion.VERSION_11.toString()
    }

    defaultConfig {
        // TODO: Specify your own unique Application ID (https://developer.android.com/studio/build/application-id.html).
        applicationId = "com.example.push2unlock"
        // You can update the following values to match your application needs.
        // For more information, see: https://flutter.dev/to/review-gradle-config.
        minSdk = flutter.minSdkVersion  // Explicit minSdk
        targetSdk = 34  // Updated target SDK
        versionCode = flutter.versionCode
        versionName = flutter.versionName
    }

    signingConfigs {
        if (persistentSigning) {
            create("push2unlock") {
                storeFile = file(persistentStorePath!!)
                storePassword = persistentStorePassword
                keyAlias = "push2unlock"
                keyPassword = persistentStorePassword
                storeType = "PKCS12"
            }
        }
    }

    buildTypes {
        debug {
            if (persistentSigning) signingConfig = signingConfigs.getByName("push2unlock")
        }
        release {
            // Never sign a release with a disposable debug certificate.
            if (persistentSigning) signingConfig = signingConfigs.getByName("push2unlock")
        }
    }
}

flutter {
    source = "../.."
}
