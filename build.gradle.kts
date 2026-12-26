buildscript {
    dependencies { classpath(libs.kotlin.gradle.plugin) }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

// Only constrain components already present in the runtime dependency graph.
val runtimeConstraints = listOf(
    "androidx.annotation:annotation-experimental:1.6.0",
    "androidx.annotation:annotation-jvm:1.11.0",
    "androidx.autofill:autofill:1.3.0",
    "androidx.collection:collection-jvm:1.7.0",
    "androidx.collection:collection-ktx:1.7.0",
    "androidx.concurrent:concurrent-futures:1.3.0",
    "androidx.core:core-ktx:1.20.0",
    "androidx.core:core:1.20.0",
    "androidx.customview:customview-poolingcontainer:1.1.0",
    "androidx.graphics:graphics-shapes-android:1.1.0",
    "androidx.navigationevent:navigationevent-android:1.2.0",
    "androidx.navigationevent:navigationevent-compose-android:1.2.0",
    "androidx.profileinstaller:profileinstaller:1.4.1",
    "androidx.startup:startup-runtime:1.2.0",
    "androidx.tracing:tracing:2.0.5",
    "androidx.versionedparcelable:versionedparcelable:1.2.1",
    "androidx.window:window-core-android:1.5.1",
    "androidx.window:window:1.5.1",
    "org.jetbrains.kotlinx:kotlinx-serialization-core-jvm:1.13.0",
    "org.jetbrains:annotations:26.1.0",
    "org.jspecify:jspecify:1.0.1",
)

subprojects {
    pluginManager.withPlugin("com.android.application") {
        runtimeConstraints.forEach { dependencies.constraints.add("implementation", it) }
    }
    configurations.matching { it.name == "releaseRuntimeClasspath" || it.name == "releaseCompileClasspath" }.configureEach {
        resolutionStrategy.activateDependencyLocking()
    }
    tasks.register("releaseInventory") {
        val runtime = configurations.named("releaseRuntimeClasspath")
        doLast {
            val output = layout.buildDirectory.file("inventory.tsv").get().asFile
            output.parentFile.mkdirs()
            output.writeText(runtime.get().resolvedConfiguration.resolvedArtifacts.map {
                val id = it.moduleVersion.id
                listOf(id.group,id.name,id.version).joinToString("\t")
            }.distinct().sorted().joinToString("\n"))
        }
    }
}
