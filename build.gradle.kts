plugins {
    kotlin("jvm") version "2.2.10"
    kotlin("plugin.serialization") version "2.2.10"
    id("com.gradleup.shadow") version "9.4.1"
    id("com.typewritermc.module-plugin") version "2.2.0"
}

// OmniGUI comes from its published GitHub release, so the extension builds on its own (./gradlew build).
// 0.21 is the release the Corpse extension already builds against; it carries every GUI API the cosmetics menu uses.
val omniGuiVersion = "0.21"

group = "btcrenaud"
version = "0.1.0"

base {
    archivesName.set("CosmeticsExtension")
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://repo.codemc.io/repository/maven-public/")
    maven("https://maven.typewritermc.com/beta/")
    maven("https://maven.typewritermc.com/external/")
    maven("https://jitpack.io")
    ivy {
        name = "omniGuiGitHubReleases"
        url = uri("https://github.com/RenaudRl/Typewriter-OmniGUIExtension/releases/download")
        patternLayout {
            artifact("[revision]/Typewriter-OmniGUIExtension-$omniGuiVersion.[ext]")
        }
        metadataSources {
            artifact()
        }
    }
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:1.21.11-R0.1-SNAPSHOT")

    // Entity: the item_display (or any entity definition) that draws a cosmetic, and its display properties.
    implementation("com.typewritermc:EntityExtension:0.9.0")
    compileOnly("btcrenaud:Typewriter-OmniGUIExtension:v$omniGuiVersion@jar")
    compileOnly("com.github.retrooper:packetevents-spigot:2.13.0")
    compileOnly("com.github.Tofaa2.EntityLib:api:2.4.11")
    // The stored cosmetics are JSON documents.
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")

    // Pure-logic tests: no server is started, the engine types are only constructed.
    testImplementation("io.papermc.paper:paper-api:1.21.11-R0.1-SNAPSHOT")
    testImplementation("com.typewritermc:engine-paper:0.9.0")
    testImplementation("com.typewritermc:EntityExtension:0.9.0")
    testImplementation("com.github.retrooper:packetevents-spigot:2.13.0")
    testImplementation("io.kotest:kotest-runner-junit5:5.9.1")
    testImplementation("io.kotest:kotest-assertions-core:5.9.1")
    testImplementation("io.mockk:mockk:1.13.11")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// Typewriter beta 177 and BetterModel publish Gradle metadata for JVM 25 while this extension targets 21:
// the attribute only selects a resolvable variant, the produced bytecode stays Java 21.
configurations.matching { it.isCanBeResolved }.configureEach {
    attributes {
        attribute(org.gradle.api.attributes.java.TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, 25)
    }
}

typewriter {
    namespace = "btcrenaud"

    extension {
        name = "Cosmetics"
        shortDescription = "3D cosmetics attached to players"
        description = "Cosmetics for Typewriter: categories and definitions made in the web editor, ownership by unlock, " +
            "permission or criteria, item-model skins, and 3D models attached to players (worn on the back, held in the " +
            "hand, orbiting, floating or following like a companion), with an OmniGUI menu. Any entity definition draws " +
            "a cosmetic (an item_display holding any item); BetterModel and CraftEngine are optional."
        engineVersion = "0.9.0-beta-177"
        channel = com.typewritermc.moduleplugin.ReleaseChannel.BETA
        paper()

        dependencies {
            dependency("typewritermc", "Entity")
        }
    }
}

kotlin {
    jvmToolchain(21)
}

tasks.test {
    useJUnitPlatform()
}

// The engine loader ships kotlinx-serialization-core but not -json, and every extension shares one class loader:
// the json artifact travels in this jar, and nothing else (sibling extensions and the Kotlin stdlib come from the engine).
tasks.jar {
    archiveClassifier.set("thin")
}

tasks.shadowJar {
    archiveClassifier.set("")
    dependencies {
        include(dependency("org.jetbrains.kotlinx:kotlinx-serialization-json"))
        include(dependency("org.jetbrains.kotlinx:kotlinx-serialization-json-jvm"))
    }
}

tasks.build {
    dependsOn(tasks.shadowJar)
}
