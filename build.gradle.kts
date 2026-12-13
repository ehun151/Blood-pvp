import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// 与 bnodes/bports 保持一致：固定 ASM 9.6，避免与 Java 25 不兼容
buildscript {
    configurations.classpath {
        resolutionStrategy {
            force("org.ow2.asm:asm:9.6")
            force("org.ow2.asm:asm-commons:9.6")
            force("org.ow2.asm:asm-tree:9.6")
            force("org.ow2.asm:asm-analysis:9.6")
            force("org.ow2.asm:asm-util:9.6")
        }
    }
    dependencies {
        classpath("org.ow2.asm:asm:9.6")
        classpath("org.ow2.asm:asm-commons:9.6")
        classpath("org.ow2.asm:asm-tree:9.6")
        classpath("org.ow2.asm:asm-analysis:9.6")
        classpath("org.ow2.asm:asm-util:9.6")
    }
}

version = "0.0.1"

val JVM = 25

plugins {
    id("org.jetbrains.kotlin.jvm") version "2.3.0"
    id("com.gradleup.shadow") version "8.3.2"
}

repositories {
    gradlePluginPortal()

    maven { // paper
        url = uri("https://repo.papermc.io/repository/maven-public/")
    }
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(JVM))
    }
}

dependencies {
    compileOnly(platform("org.jetbrains.kotlin:kotlin-bom"))
    implementation("org.jetbrains.kotlin:kotlin-stdlib-jdk8")

    // Paper 26.x API
    compileOnly("io.papermc.paper:paper-api:26.1.2.build.74-stable")
}

tasks.withType<KotlinCompile> {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_25)
    }
}

tasks {
    processResources {
        val props = mapOf(
            "version" to project.version,
        )
        inputs.properties(props)
        filesMatching("plugin.yml") {
            expand(props)
        }
    }

    build {
        dependsOn(shadowJar)
    }

    shadowJar {
        archiveBaseName.set("bpvp")
        archiveClassifier.set("")
    }
}

tasks.named<Jar>("jar") {
    archiveClassifier.set("plain")
}
