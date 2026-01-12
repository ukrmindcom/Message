plugins {
    application
}

dependencies {
    implementation(project(":api"))
    implementation(project(":stable"))
    if (providers.gradleProperty("enableBeta").getOrElse("false").toBoolean()) {
        implementation(project(":beta"))
    }
    
    implementation("net.dv8tion:JDA:${property("jdaVersion")}")
    implementation("club.minnced:discord-webhooks:${property("discordWebhooksVersion")}")
    implementation("com.squareup.okhttp3:okhttp:${property("okhttpVersion")}")
    implementation("org.json:json:${property("jsonVersion")}")
    implementation("io.github.cdimascio:dotenv-kotlin:${property("dotenvVersion")}")
    
    implementation("ch.qos.logback:logback-classic:${property("logbackVersion")}")
}

application {
    mainClass.set("message.app.MainKt")
}

tasks.register<JavaExec>("testRender") {
    mainClass.set("message.app.TestRenderKt")
    classpath = sourceSets["main"].runtimeClasspath
    standardInput = System.`in`
}