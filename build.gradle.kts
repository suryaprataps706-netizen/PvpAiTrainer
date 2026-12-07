plugins {
    java
    id("io.papermc.paperweight.userdev") version "2.0.0-beta.24"
}

group = "dev.pvpai"
version = "2.0.0"
description = "Human-like PvP AI training plugin with Player Style presets for Paper 26.3"

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

dependencies {
    // Paper 26.3 dev bundle (Paper API + Mojang-mapped server internals)
    paperweight.paperDevBundle("26.3.build.+")
}

tasks {
    compileJava {
        options.encoding = Charsets.UTF_8.name()
        options.release.set(25)
    }

    javadoc {
        options.encoding = Charsets.UTF_8.name()
    }

    processResources {
        filteringCharset = Charsets.UTF_8.name()
        val props = mapOf(
            "version" to project.version.toString(),
            "description" to (project.description ?: "")
        )
        inputs.properties(props)
        filesMatching("plugin.yml") {
            expand(props)
        }
    }

    jar {
        // Since Minecraft 26.1+, Paper uses native Mojang mappings without reobfJar.
        archiveBaseName.set("PvpAiTrainer")
        archiveVersion.set(project.version.toString())
    }
}
