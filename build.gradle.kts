// InstaLink — Lavalink plugin by Its2Pawan
// Built following the official Lavalink plugin template:
// https://github.com/lavalink-devs/lavalink-plugin-template
// Docs: https://lavalink.dev/api/plugins
plugins {
    java
    `maven-publish`
    alias(libs.plugins.lavalink)
}

group = "com.itspawan.instalink"
version = "1.0.1"

lavalinkPlugin {
    name = "InstaLink"
    path = "com.itspawan.instalink"
    apiVersion = libs.versions.lavalink.api
    serverVersion = libs.versions.lavalink.server
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(17)
    }
}

repositories {
    mavenCentral()
    maven("https://jitpack.io")
    maven("https://maven.lavalink.dev/releases")
    maven("https://maven.lavalink.dev/snapshots")
}

dependencies {
    // Provided by the Lavalink server at runtime (added by the gradle plugin
    // as compileOnly: dev.arbjerg.lavalink:plugin-api). Declared explicitly
    // here so IDEs / JitPack resolve the same coordinates.
    compileOnly("dev.arbjerg.lavalink:plugin-api:${libs.versions.lavalink.api.get()}")
    compileOnly("dev.arbjerg:lavaplayer:2.2.7")
    compileOnly("org.springframework.boot:spring-boot:3.3.0")
    compileOnly("org.springframework:spring-context:6.1.9")
    compileOnly("org.slf4j:slf4j-api:2.0.13")
    compileOnly("org.jetbrains:annotations:24.1.0")
    compileOnly("org.apache.httpcomponents:httpclient:4.5.14")
}

tasks {
    processResources {
        // lavalink gradle plugin generates lavalink-plugins/InstaLink.properties
        // and the same file exists in src/main/resources (for manual builds).
        // Without this, Gradle 8.2 fails: "Entry ... is a duplicate".
        duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    }
    compileJava {
        options.encoding = "UTF-8"
    }
    jar {
        manifest {
            attributes(
                "Implementation-Title" to "InstaLink",
                "Implementation-Version" to project.version,
                "Implementation-Vendor" to "Its2Pawan"
            )
        }
    }
}

// Required for JitPack: jitpack.yml runs `gradle clean publishToMavenLocal`,
// which only exists when maven-publish is applied with a publication.
publishing {
    publications {
        create<MavenPublication>("maven") {
            from(components["java"])
        }
    }
}
