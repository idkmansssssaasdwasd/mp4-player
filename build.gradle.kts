plugins {
    java
}

group = "dev.customdisc"
version = "1.0.0"

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

dependencies {
    // Pinned Paper 26.3 API. If this exact build is ever removed, pick a newer
    // 26.3.build.N-stable from https://papermc.io/downloads/paper
    compileOnly("io.papermc.paper:paper-api:26.3.build.258-stable")
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

tasks {
    withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        options.release.set(25)
    }
    processResources {
        val props = mapOf("version" to project.version)
        inputs.properties(props)
        filesMatching("plugin.yml") { expand(props) }
    }
    jar {
        archiveFileName.set("CustomDisc-${project.version}.jar")
    }
}

// Generates the base resource pack (textures, models) with plain JDK code.
tasks.register<JavaExec>("buildResourcePack") {
    group = "build"
    description = "Writes build/resource-pack/CustomDisc-ResourcePack.zip"
    classpath = sourceSets["main"].output
    mainClass.set("dev.customdisc.PackGeneratorMain")
    args(layout.buildDirectory.file("resource-pack/CustomDisc-ResourcePack.zip").get().asFile.absolutePath)
}
