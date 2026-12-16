plugins {
    id("net.fabricmc.fabric-loom") version "1.20.2"
    id("java")
}

base {
    archivesName.set("groupchat-fabric")
}

repositories {
    maven("https://maven.fabricmc.net/")
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(26))
}

dependencies {
    // Minecraft 26.1+ ships unobfuscated with Mojang's own names, so there's
    // no more `mappings(...)` entry and no more `modImplementation` - regular
    // `implementation`/`compileOnly` work directly against Minecraft now.
    minecraft("com.mojang:minecraft:26.4")

    // Latest stable for 26.4 - bump via https://fabricmc.net/develop/
    implementation("net.fabricmc:fabric-loader:0.20.1")
    implementation("net.fabricmc.fabric-api:fabric-api:0.169.4+26.4")

    implementation(project(":core"))
}

// Bundle core's classes into the mod jar the same way the Paper build does.
tasks.jar {
    from(project(":core").sourceSets.main.get().output)
}

tasks.processResources {
    inputs.property("version", project.version)
    filesMatching("fabric.mod.json") {
        expand(mapOf("version" to project.version))
    }
}
