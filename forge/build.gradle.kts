plugins {
    id("java-library")
    id("net.neoforged.moddev.legacyforge")
}

val minecraftVersion = project.property("minecraft_version") as String
val modId = project.property("mod_id") as String
val cloth = project.property("cloth_config_version") as String
val forgeVersion = project.property("forge_version") as String

base { archivesName = "$modId-$minecraftVersion-forge" }
java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(17))
    withSourcesJar()
}
tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
    options.release.set(17)
}

sourceSets.main {
    java.srcDir("../common/src/main/java")
    resources.srcDir("../common/src/main/resources")
}

legacyForge {
    version = forgeVersion
    runs {
        register("forgeClient") {
            client()
            project.dependencies.add(additionalRuntimeClasspathConfiguration.name, "org.joml:joml:1.10.5")
            gameDirectory.set(file("run/client"))
        }
    }
    mods {
        create(modId) { sourceSet(sourceSets.main.get()) }
    }
}

dependencies {
    implementation("org.joml:joml:1.10.5")
    jarJar("org.joml:joml:1.10.5") {
        version {
            strictly("[1.10.5,1.11)")
            prefer("1.10.5")
        }
    }
    annotationProcessor("org.spongepowered:mixin:0.8.5:processor")
    compileOnly("org.jetbrains:annotations:24.1.0")
    add("modImplementation", "me.shedaniel.cloth:cloth-config-forge:$cloth")
}

mixin {
    add(sourceSets.main.get(), "realcamera.refmap.json")
    config("realcamera-common.mixins.json")
}

tasks.processResources {
    from(rootProject.file("LICENSE"))
    inputs.property("version", project.version)
    filesMatching("META-INF/mods.toml") { expand("version" to project.version) }
    filesMatching("realcamera-common.mixins.json") {
        filter { it.replace("\"required\": true,", "\"required\": true, \"refmap\": \"realcamera.refmap.json\",") }
    }
    exclude("realcamera.accesswidener")
}
tasks.jar {
    filesMatching("META-INF/jarjar/metadata.json") {
        val filter = org.apache.tools.ant.filters.FixCrLfFilter::class.java
        filter(mapOf("eol" to org.apache.tools.ant.filters.FixCrLfFilter.CrLf.newInstance("lf"), "fixlast" to false), filter)
    }
    manifest.attributes("MixinConfigs" to "realcamera-common.mixins.json")
}
