plugins {
    kotlin("jvm")
    application
}

dependencies {
    // JDA
    implementation("net.dv8tion:JDA:${property("jdaVersion")}")
    implementation("club.minnced:discord-webhooks:${property("discordWebhooksVersion")}")
    implementation("com.squareup.okhttp3:okhttp:${property("okhttpVersion")}")
    implementation("org.json:json:${property("jsonVersion")}")
    implementation("io.github.cdimascio:dotenv-kotlin:${property("dotenvVersion")}")
    
    // Logging
    implementation("ch.qos.logback:logback-classic:${property("logbackVersion")}")
    
    // Mindustry & Arc (Stable by default)
    implementation("com.github.Anuken.Mindustry:core:${property("mindustryVersion")}")
    implementation("com.github.Anuken.Arc:arc-core:${property("mindustryVersion")}")
    
    // Slf4j is inherited from root or added here
    implementation("org.slf4j:slf4j-api:2.0.12")
}

application {
    mainClass.set("message.MessageKt")
}

sourceSets {
    main {
        kotlin {
            setSrcDirs(listOf("src"))
        }
    }
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile> {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        freeCompilerArgs.add("-Xjsr305=strict")
    }
}
