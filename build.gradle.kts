plugins {
    id("java-library")
    id("maven-publish")
}

apply(from = "gradle/neo205.gradle")

allprojects {
    val commitSHA = findProperty("commitSHA")?.let { "-${it.toString().take(7)}" }.orEmpty()
    group = property("mod_group_id") as String
    version = "${property("mod_version")}$commitSHA"

    repositories {
        exclusiveContent {
            forRepository {
                maven {
                    url = rootProject.file(".gradle/neo205").toURI()
                    metadataSources { gradleMetadata() }
                }
            }
            filter {
                includeVersion("net.neoforged", "neoforge", "20.5.21-beta")
                includeVersion("net.neoforged", "neoform", "1.20.5-20240423.152201")
            }
        }
        mavenCentral()
        maven("https://maven.shedaniel.me/")
        maven("https://maven.terraformersmc.com/releases/")
        maven("https://maven.fabricmc.net/")
        maven("https://maven.neoforged.net/releases/")
    }
}
