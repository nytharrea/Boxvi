plugins {
    id("com.android.application") version "8.9.2" apply false
    id("org.jetbrains.kotlin.android") version "2.1.20" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.20" apply false
}

subprojects {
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
