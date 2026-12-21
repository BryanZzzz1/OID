import java.util.Properties

plugins {
    id("com.android.application")
}

// Datos de la clave de firma: están en android/keystore.properties, que no se sube a Git
val firma = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.qrlink.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.qrlink.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 19
        versionName = "0.19"
        // Solo móviles de 64 bits (casi todos). Reduce el APK de ~145 MB a ~45 MB.
        ndk { abiFilters += "arm64-v8a" }
    }

    signingConfigs {
        if (firma.getProperty("storeFile") != null) {
            create("release") {
                storeFile = file(firma.getProperty("storeFile"))
                storePassword = firma.getProperty("storePassword")
                keyAlias = firma.getProperty("keyAlias")
                keyPassword = firma.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            manifestPlaceholders["cleartext"] = "true"    // permite probar contra el PC por wifi (http://IP:3000)
        }
        release {
            manifestPlaceholders["cleartext"] = "false"   // la versión release solo habla por https
            isDebuggable = false
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        jniLibs { pickFirsts.add("**/libc++_shared.so") }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")

    val camerax = "1.3.4"
    implementation("androidx.camera:camera-core:$camerax")
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")

    implementation("org.opencv:opencv:4.11.0")
}
