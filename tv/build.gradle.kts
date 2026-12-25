plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.boxvi.android"
    compileSdk = 35
    buildTypes.getByName("release") {
        isMinifyEnabled = true
        proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "../common/boxvi.pro")
    }
    defaultConfig {
        applicationId = "app.boxvi.android.tv"
        minSdk = 26
        targetSdk = 35
        ndk { abiFilters += setOf("arm64-v8a","armeabi-v7a","x86_64") }
        versionName = providers.gradleProperty("boxName").orElse("0.1.0").get()
        versionCode = providers.gradleProperty("boxCode").orElse("1000").get().toInt()
    }
    packaging.jniLibs.useLegacyPackaging = false
    buildFeatures { compose = true }
    sourceSets.getByName("main") {
        java.srcDirs("../common/kotlin", "../generated/kotlin")
        res.srcDir("../common/res")
        jniLibs.srcDir("../generated/jni")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging.resources.excludes += setOf("META-INF/AL2.0","META-INF/LGPL2.1")
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
dependencies {
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material3:material3:1.3.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("net.java.dev.jna:jna:5.17.0@aar")
}
