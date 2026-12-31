plugins {
    java
    id("xyz.jpenilla.run-paper") version "3.1.0"
}

group = "dev.packetsk"
version = "0.1.3"

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://repo.skriptlang.org/releases")
    maven("https://repo.codemc.io/repository/maven-releases/")
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:26.2.build.+")
    compileOnly("com.github.SkriptLang:Skript:2.17.2") { isTransitive = false }
    compileOnly("com.github.retrooper:packetevents-spigot:2.15.1")
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}

tasks {
    withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
    }

    runServer {
        minecraftVersion("26.3")
    }
}
