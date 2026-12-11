import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

/*
 * Release signing. The keystore never lives in the repo: `make keystore` creates it in
 * ~/.android-cache-cleaner/, and `make release` passes it to the build as a Docker secret.
 * ACC_KEYSTORE_PROPERTIES points at a properties file with storeFile (relative to that file),
 * storePassword, keyAlias and keyPassword. Without it, release builds are left unsigned.
 */
val releaseKeystore: Properties? = System.getenv("ACC_KEYSTORE_PROPERTIES")
    ?.let { file(it) }
    ?.takeIf { it.isFile }
    ?.let { propsFile ->
        Properties().apply {
            propsFile.inputStream().use { load(it) }
            val store = File(getProperty("storeFile"))
            setProperty("storeFile", (if (store.isAbsolute) store else File(propsFile.parentFile, store.path)).path)
        }
    }

android {
    namespace = "com.majidev.androidcachecleaner"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.majidev.androidcachecleaner"
        minSdk = 26
        targetSdk = 34
        versionCode = 2
        versionName = "1.1"
    }

    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore.getProperty("storeFile"))
                storePassword = releaseKeystore.getProperty("storePassword")
                keyAlias = releaseKeystore.getProperty("keyAlias")
                keyPassword = releaseKeystore.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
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
    implementation("androidx.core:core-ktx:1.12.0")
}
