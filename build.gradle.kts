plugins {
    kotlin("jvm") version "2.1.0"
    application
}

repositories {
    mavenCentral()
    maven { url = uri("https://maven.xpdustry.com/mindustry") }
    maven { url = uri("https://www.jitpack.io") }
}

dependencies {
    implementation("net.dv8tion:JDA:${property("jdaVersion")}")
    implementation("club.minnced:discord-webhooks:${property("discordWebhooksVersion")}")
    implementation("com.squareup.okhttp3:okhttp:${property("okhttpVersion")}")
    implementation("org.json:json:${property("jsonVersion")}")
    implementation("io.github.cdimascio:dotenv-kotlin:${property("dotenvVersion")}")
    implementation("ch.qos.logback:logback-classic:${property("logbackVersion")}")
    implementation("org.slf4j:slf4j-api:2.0.12")

    // Mindustry & Arc
    implementation("com.github.Anuken.Mindustry:core:${property("mindustryBetaVersion")}")
    implementation("com.github.Anuken.Arc:arc-core:${property("mindustryBetaVersion")}")
}

application {
    mainClass.set("message.MessageKt")
}

sourceSets {
    main {
        kotlin {
            setSrcDirs(listOf("main/src"))
        }
        resources {
            setSrcDirs(listOf("main/assets"))
        }
    }
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile> {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        freeCompilerArgs.add("-Xjsr305=strict")
    }
}
