plugins {
    `java-library`
    `maven-publish`
    id("net.neoforged.moddev") version "2.0.144"
    id("idea")
}

tasks.named<Wrapper>("wrapper") {
    distributionType = Wrapper.DistributionType.BIN
}

val mod_version: String by project
val mod_group_id: String by project
val mod_id: String by project
val neo_version: String by project
val minecraft_version: String by project
val minecraft_version_range: String by project
val loader_version_range: String by project
val mod_name: String by project
val mod_license: String by project
val xaeros_world_map_version: String by project
val open_parties_and_claims_version: String by project
val c2me_version: String by project

version = mod_version
group = mod_group_id

base {
    archivesName.set(mod_id)
}

// Minecraft 1.21.1 ships Java 21, so mods target Java 21.
java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

neoForge {
    version = neo_version

    runs {
        configureEach {
            systemProperty("forge.logging.markers", "REGISTRIES")
            systemProperty("forge.logging.console.level", "debug")
        }

        create("client") {
            client()
            systemProperty("neoforge.enabledGameTestNamespaces", mod_id)
        }

        create("server") {
            server()
            programArgument("--nogui")
            systemProperty("neoforge.enabledGameTestNamespaces", mod_id)
        }
    }

    mods {
        create(mod_id) {
            sourceSet(sourceSets.main.get())
        }
    }
}

repositories {
    maven {
        name = "Modrinth"
        url = uri("https://api.modrinth.com/maven")
        content {
            includeGroup("maven.modrinth")
        }
    }
}

dependencies {
    implementation("net.neoforged:neoforge:${neo_version}")

    // Optional integration target. Loaded in dev runs, never bundled with the mod.
    implementation("maven.modrinth:xaeros-world-map:${xaeros_world_map_version}")
    implementation("maven.modrinth:open-parties-and-claims:${open_parties_and_claims_version}")
    implementation("maven.modrinth:COlSi5iR:${c2me_version}")
}

tasks.withType<ProcessResources>().configureEach {
    val replaceProperties = mapOf(
        "minecraft_version" to minecraft_version,
        "minecraft_version_range" to minecraft_version_range,
        "neo_version" to neo_version,
        "loader_version_range" to loader_version_range,
        "mod_id" to mod_id,
        "mod_name" to mod_name,
        "mod_license" to mod_license,
        "mod_version" to mod_version
    )
    inputs.properties(replaceProperties)
    filesMatching("META-INF/neoforge.mods.toml") {
        expand(replaceProperties)
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
}

idea {
    module {
        isDownloadSources = true
        isDownloadJavadoc = true
    }
}
