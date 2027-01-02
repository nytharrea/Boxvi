import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

/**
 * Deterministic SemVer -> Android versionName & collision-free pre-release versionCode.
 * Format: MAJOR.MINOR.PATCH[-alpha.N|-beta.N|-rc.N]
 *   baseCode = MAJOR * 1_000_000 + MINOR * 10_000 + PATCH * 100 + stageCode
 *   stageCode: alpha.N -> 10+N, beta.N -> 20+N, rc.N -> 30+N, stable -> 99
 *   ABI offset: universal = baseCode * 10, arm64-v8a = baseCode * 10 + 1
 */
fun resolveBoxviVersionName(): String {
    val prop = providers.gradleProperty("boxviVersion").orNull?.trim().orEmpty()
    if (prop.isNotEmpty()) return prop.removePrefix("v")
    val cargoToml = rootProject.file("../rust/Cargo.toml")
    if (cargoToml.exists()) {
        val match = Regex("""(?m)^version\s*=\s*"([^"]+)"""").find(cargoToml.readText())
        if (match != null) return match.groupValues[1]
    }
    return "1.0.0"
}

fun computeBaseVersionCode(versionName: String): Int {
    val match = Regex("""^(\d+)\.(\d+)\.(\d+)(?:-(alpha|beta|rc)\.(\d+))?$""")
        .matchEntire(versionName)
        ?: return 1_000_099
    val major = match.groupValues[1].toInt()
    val minor = match.groupValues[2].toInt()
    val patch = match.groupValues[3].toInt()
    val stage = match.groupValues[4]
    val stageNum = match.groupValues[5].toIntOrNull() ?: 0
    val stageCode = when (stage) {
        "alpha" -> 10 + stageNum
        "beta" -> 20 + stageNum
        "rc" -> 30 + stageNum
        else -> 99
    }
    return major * 1_000_000 + minor * 10_000 + patch * 100 + stageCode
}

val resolvedVersionName = resolveBoxviVersionName()
val resolvedBaseCode = computeBaseVersionCode(resolvedVersionName)

android {
    namespace = "dev.boxvi.android"
    buildToolsVersion = "37.0.0"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "dev.boxvi.android"
        minSdk = 29
        targetSdk = 36
        versionCode = resolvedBaseCode * 10
        versionName = resolvedVersionName
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("github") {
            dimension = "distribution"
            buildConfigField("Boolean", "UPDATE_CHECK_ENABLED", "true")
        }
        create("fdroid") {
            dimension = "distribution"
            buildConfigField("Boolean", "UPDATE_CHECK_ENABLED", "false")
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a")
            isUniversalApk = true
        }
    }

    androidResources {
        localeFilters += listOf("en")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Unsigned here: release.yml runs zipalign -P 16 -> apksigner (v2+v3 EC secp521r1)
            signingConfig = null
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "/META-INF/DEPENDENCIES",
                "/META-INF/INDEX.LIST",
                "/META-INF/LICENSE*",
                "/META-INF/NOTICE*",
                "/META-INF/*.version",
                "/META-INF/*.kotlin_module",
                "/META-INF/com/android/build/gradle/**",
                "kotlin-tooling-metadata.json",
                "DebugProbesKt.bin"
            )
        }
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

androidComponents {
    onVariants { variant ->
        val overrideCode = providers.gradleProperty("boxviVersionCode").orNull?.trim()?.toIntOrNull()
        variant.outputs.forEach { output ->
            val abiFilter = output.filters
                .find { it.filterType == com.android.build.api.variant.FilterConfiguration.FilterType.ABI }
                ?.identifier
            val abiOffset = if (abiFilter == "arm64-v8a") 1 else 0
            output.versionCode.set(overrideCode ?: (resolvedBaseCode * 10 + abiOffset))
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

composeCompiler {
    stabilityConfigurationFiles.add(layout.projectDirectory.file("compose_compiler_config.conf"))
    includeSourceInformation.set(false)
}

tasks.withType<org.gradle.api.tasks.bundling.AbstractArchiveTask>().configureEach {
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)

    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.fragment.ktx)

    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    implementation(libs.jna) {
        artifact {
            type = "aar"
        }
    }
    implementation(libs.zxing.core)

    testImplementation(libs.junit)

    constraints {
        implementation("org.jetbrains.kotlinx:kotlinx-serialization-core:1.13.0") {
            because("Align transitive kotlinx-serialization-core from lifecycle-viewmodel-compose with Kotlin 2.3")
        }
    }
}
