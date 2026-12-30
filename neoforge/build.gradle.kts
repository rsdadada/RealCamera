plugins {
    id("java-library")
    id("net.neoforged.moddev")
    id("maven-publish")
}

val modId = project.property("mod_id") as String
val javaVersion = project.property("java_version") as String
val minecraftVersion = project.property("minecraft_version") as String
val neoforgeVersion = project.property("neoforge_version") as String

val clothConfigVersion = project.property("cloth_config_version") as String

base {
    archivesName = "$modId-$minecraftVersion-neoforge"
}

val commonProject = project(":common")

project.evaluationDependsOn(commonProject.path)

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(javaVersion))
    }
    withSourcesJar()
}

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
    options.release.set(javaVersion.toInt())
}

dependencies {
    // Cloth Config
    runtimeOnly("me.shedaniel.cloth:cloth-config-neoforge:$clothConfigVersion")


    implementation(commonProject.sourceSets.main.get().output)
}

neoForge {
    version = neoforgeVersion

    runs {
        register("neoforgeClient") {
            client()
            systemProperty("forge.logging.console.level", "debug")
            gameDirectory.set(file("run/client"))
        }
        register("neoforgeServer") {
            server()
            systemProperty("forge.logging.console.level", "debug")
            gameDirectory.set(file("run/server"))
            programArguments.addAll("nogui")
        }
    }

    mods {
        create(modId) {
            sourceSet(sourceSets.main.get())
            sourceSet(commonProject.sourceSets.main.get())
        }
    }
}

tasks.processResources {
    inputs.property("version", project.version)
    filesMatching("META-INF/neoforge.mods.toml") {
        expand("version" to project.version)
    }
}

tasks.jar {
    from(sourceSets.main.get().output)
    from(commonProject.sourceSets.main.get().output)
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}

val sourcesJarTask = tasks.named<Jar>("sourcesJar") {
    from(sourceSets.main.get().allSource)
    from(commonProject.sourceSets.main.get().allSource)
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    archiveClassifier.set("sources")
}

artifacts {
    archives(tasks.jar)
    archives(sourcesJarTask)
}

publishing {
    publications {
        register<MavenPublication>("neoforgeJar") {
            artifactId = base.archivesName.get()
            artifact(tasks.jar)
            artifact(sourcesJarTask)
        }
    }
}

// FML 3.0.18 looks up the first path starting with "neoforge-<version>".
// The resources jar also matches and must not be selected as the classes jar.
tasks.matching { it.name == "writeNeoforgeClientLegacyClasspath" }.configureEach {
    dependsOn("createMinecraftArtifacts")
    val paths = layout.buildDirectory.file("moddev/neoforgeClientLegacyClasspath.txt")
    val classes = layout.buildDirectory.file("moddev/artifacts/neoforge-$neoforgeVersion.jar")
    doLast {
        val file = paths.get().asFile
        val entries = listOf(classes.get().asFile.absolutePath) + file.readLines()
        file.writeText(entries.distinct().joinToString(System.lineSeparator(), postfix = System.lineSeparator()))
    }
}

// This FML version reads the exploded mod paths from the environment.
tasks.withType<JavaExec>().configureEach {
    if (name == "runNeoforgeClient") doFirst {
        val folders = sourceSets.main.get().output.files + commonProject.sourceSets.main.get().output.files
        environment("MOD_CLASSES", folders.filter { it.isDirectory }.joinToString(File.pathSeparator) {
            "$modId%%${it.absolutePath}"
        })
    }
}
