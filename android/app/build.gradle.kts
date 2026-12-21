plugins {
    id("com.android.application")
}

android {
    namespace = "com.qrlink.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.qrlink.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "0.2"
        // Solo móviles de 64 bits (casi todos). Reduce el APK de ~145 MB a ~45 MB.
        ndk { abiFilters += "arm64-v8a" }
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
