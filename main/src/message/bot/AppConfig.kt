package message.bot

import io.github.cdimascio.dotenv.*
import java.io.*

object AppConfig {
    private val dotenv = dotenv { ignoreIfMissing = true }
    val discordToken: String = dotenv["DISCORD_TOKEN"]
    val stableVersion: String = System.getProperty("mindustryVersion")
    val betaVersion: String = System.getProperty("mindustryBetaVersion")
    val enableBeta = System.getProperty("enableBeta")?.toBoolean()
    val stableAssetsDir = File("main/assets/stable")
    val betaAssetsDir = File("main/assets/beta")

    fun validate(): Boolean = discordToken.isNotBlank()
}