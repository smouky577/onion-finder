import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Without this file (for example in a fresh copy from GitHub) the release APK is not signed.
val keystore = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

android {
    namespace = "com.drbaysinger.onionfinder"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.drbaysinger.onionfinder"
        minSdk = 26
        targetSdk = 36
        versionCode = 18
        versionName = "1.2"
    }

    signingConfigs {
        if (keystore.isNotEmpty()) create("release") {
            storeFile = file(keystore.getProperty("storeFile"))
            storePassword = keystore.getProperty("storePassword")
            keyAlias = keystore.getProperty("keyAlias")
            keyPassword = keystore.getProperty("keyPassword")
        }
    }

    buildTypes {
        release { signingConfig = signingConfigs.findByName("release") }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures { compose = true }

    // ExifInterface only needs android.util.Log, so it can be tested on the computer.
    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.exifinterface:exifinterface:1.4.1")
    implementation("com.google.zxing:core:3.5.3")
    implementation("com.squareup.okhttp3:okhttp:5.5.1")
    implementation("org.jsoup:jsoup:1.24.1")
    testImplementation("junit:junit:4.13.2")
}

tasks.withType<Test>().configureEach {
    // Ordinary photos for checking false results; not in git, the test is skipped without them.
    systemProperty("photos", rootProject.file("photos-local").absolutePath)
    systemProperty("samples", layout.buildDirectory.dir("samples").get().asFile.absolutePath)
    maxHeapSize = "1g"
    maxParallelForks = 3
}
