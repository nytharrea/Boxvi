plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "app.boxvi.android"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    buildToolsVersion = "37.0.0"
    buildTypes.getByName("release") {
        isMinifyEnabled = true
        proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "../common/boxvi.pro")
    }
    defaultConfig {
        applicationId = "app.boxvi.android.tv"
        minSdk = 26
        targetSdk = 37
        ndk { abiFilters += setOf("arm64-v8a","armeabi-v7a","x86_64") }
        versionName = providers.gradleProperty("boxName").orElse("0.1.0").get()
        versionCode = providers.gradleProperty("boxCode").orElse("1000").get().toInt()
    }
    packaging.jniLibs.useLegacyPackaging = false
    buildFeatures { compose = true }
    sourceSets.getByName("main") {
        kotlin.directories.addAll(listOf("../common/kotlin", "../generated/kotlin"))
        res.directories.add("../common/res")
        jniLibs.directories.add("../generated/jni")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging.resources.excludes += setOf("META-INF/AL2.0","META-INF/LGPL2.1")
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.jna) { artifact { type = "aar"; extension = "aar" } }
}
