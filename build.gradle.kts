plugins {
    kotlin("jvm") version "2.1.0" apply false
}

allprojects {
    repositories {
        mavenCentral()
        maven { url = uri("https://maven.xpdustry.com/mindustry") }
        maven { url = uri("https://www.jitpack.io") }
    }
}

subprojects {
    apply(plugin = "org.jetbrains.kotlin.jvm")

    dependencies {
        "implementation"("org.slf4j:slf4j-api:2.0.12")
    }

    tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile> {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
            freeCompilerArgs.add("-Xjsr305=strict")
        }
    }
}
