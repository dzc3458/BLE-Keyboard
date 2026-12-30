import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

// Release signing stays on this machine: keystore.properties is git-ignored.
val releaseSigning = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.isFile) file.inputStream().use { load(it) }
}

android {
    namespace = "com.dzc.keyboard"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.dzc.keyboard"
        minSdk = 29
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            val storeDirectory = releaseSigning.getProperty("storedir")
            val storeName = releaseSigning.getProperty("storeFile")
            if (!storeDirectory.isNullOrBlank() && !storeName.isNullOrBlank()) {
                storeFile = rootProject.file("$storeDirectory/$storeName")
            }
            storePassword = releaseSigning.getProperty("storePassword")
            keyAlias = releaseSigning.getProperty("keyAlias")
            keyPassword = releaseSigning.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        viewBinding = true
    }
}

// ASSEMBLE_RELEASE generates a signed APK. REFUSE builds without the private key.
if (gradle.startParameter.taskNames.any { it.contains("assembleRelease", ignoreCase = true) || it.contains("bundleRelease", ignoreCase = true) || it.contains("packageRelease", ignoreCase = true) }) {
    val missing = listOf("storedir", "storeFile", "storePassword", "keyAlias", "keyPassword")
        .filter { releaseSigning.getProperty(it).isNullOrBlank() }
    if (missing.isNotEmpty()) {
        throw GradleException("Release signing is not configured in keystore.properties (missing: ${missing.joinToString()}).")
    }
}

dependencies {

    implementation(libs.appcompat)
    implementation(libs.material)
    implementation(libs.constraintlayout)
    implementation(libs.navigation.fragment)
    implementation(libs.navigation.ui)
    testImplementation(libs.junit)
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(libs.espresso.core)
}
