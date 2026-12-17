pluginManagement {
    repositories {
        // Google's mirror of Maven Central, ahead of the Plugin Portal: the Portal sends the plugins'
        // dependencies to Maven Central, which often answers 429 (Too Many Requests) to CI runners
        maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "MavenCentralGoogle" }
        gradlePluginPortal()
        // Loom (the Fabric build plugin) is only on Fabric's repository
        exclusiveContent {
            forRepository {
                maven("https://maven.fabricmc.net") { name = "Fabric" }
            }
            filter {
                includeGroupAndSubgroups("net.fabricmc")
            }
        }
    }
}

// Gradle runs on Java 25 (gradle/gradle-daemon-jvm.properties): Loom only runs on 25 or newer. With Java 21
// or older on the machine, Gradle downloads a Java 25 for itself; this plugin tells
// "./gradlew updateDaemonJvm --jvm-version=25" where to download it from.
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "ManhuntStar"

// core: code that doesn't depend on any platform (no Paper, no Minecraft).
// paper: the Paper plugin, built on top of core (one jar for every supported Minecraft version).
include("core", "paper")

// The mods are built once per Minecraft version (minecraftVersions in gradle.properties; the NeoForge mod
// only for neoforgeMinecraftVersions), each in its own project: :mod-common:26.3, :fabric:26.3,
// :neoforge:26.3 and so on. A module's build.gradle.kts is the build of each of its versions (the module
// itself builds nothing), and the module's sources are shared by all of them; what changed between
// Minecraft versions goes in <module>/versions/<version>/src/.
// mod-common: the mods' code that only uses Minecraft itself (the same for Fabric and NeoForge).
// fabric: the Fabric mod (mod-common's code compiled with Fabric's Minecraft, plus core).
// neoforge: the NeoForge mod (the same with NeoForge), only for the versions in neoforgeMinecraftVersions.
fun versions(property: String) = providers.gradleProperty(property).get().split(",").map { it.trim() }
val minecraftVersions = versions("minecraftVersions")
val neoforgeMinecraftVersions = versions("neoforgeMinecraftVersions")
// the NeoForge mod takes its Minecraft code from mod-common's project of the same version
require(minecraftVersions.containsAll(neoforgeMinecraftVersions)) {
    "neoforgeMinecraftVersions ($neoforgeMinecraftVersions) has versions that minecraftVersions ($minecraftVersions) doesn't"
}
val moduleVersions = mapOf("mod-common" to minecraftVersions, "fabric" to minecraftVersions, "neoforge" to neoforgeMinecraftVersions)
for ((module, moduleMinecraftVersions) in moduleVersions) {
    include(module)
    project(":$module").buildFileName = "versions.gradle.kts"
    for (minecraft in moduleMinecraftVersions) {
        include("$module:$minecraft")
        project(":$module:$minecraft").apply {
            // where that version's build goes (and its own sources, if any)
            projectDir = file("$module/versions/$minecraft").also { it.mkdirs() }
            buildFileName = "../../build.gradle.kts"
        }
    }
}
