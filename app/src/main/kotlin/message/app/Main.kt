package message.app

import io.github.cdimascio.dotenv.dotenv
import message.api.MindustryAssetProcessor
import message.api.MindustryProvider
import message.stable.StableProvider
import org.slf4j.LoggerFactory
import java.io.File

object AppConfig {
    private val dotenv = dotenv {
        ignoreIfMissing = true
    }

    val discordToken: String? = dotenv["DISCORD_TOKEN"]

    val assetsDir = File("assets")
    val stableAssets = File(assetsDir, "stable")
    val betaAssets = File(assetsDir, "beta")

    //TODO: proper self-sufficient resource access
    val mindustryPath = File("../Mindustry")
}

private val logger = LoggerFactory.getLogger("message.app.Main")

fun main() {
    val token = AppConfig.discordToken

    initializeAssets()
    
    logger.info("Loading Mindustry providers...")
    val stable = StableProvider(AppConfig.stableAssets)
    val beta: MindustryProvider? = try {
        val clazz = Class.forName("message.beta.BetaProvider")
        val constructor = clazz.getConstructor(File::class.java)
        constructor.newInstance(AppConfig.betaAssets) as MindustryProvider
    } catch (_: ClassNotFoundException) {
        logger.info("Beta module not loaded (class not found).")
        null
    } catch (e: Exception) {
        logger.error("Failed to load BetaProvider", e)
        null
    }
    
    if (!token.isNullOrBlank() && token != "your_bot_token_here") {
        logger.info("Starting Discord bot...")
        val bot = DiscordBot(token, stable, beta)
        bot.start()
    } else {
        logger.warn("DISCORD_TOKEN not found or invalid, skipping bot start.")
    }
}

fun initializeAssets() {
    if (AppConfig.stableAssets.exists() && AppConfig.stableAssets.listFiles()?.any { it.extension == "png" } == true) {
        return
    }

    val rawDir = File(AppConfig.mindustryPath, "core/assets-raw/sprites")
    val processor = MindustryAssetProcessor()

    logger.info("Processing assets from {}...", rawDir.absolutePath)

    AppConfig.stableAssets.mkdirs()
    AppConfig.betaAssets.mkdirs()

    processor.process(rawDir, AppConfig.stableAssets)
    processor.process(rawDir, AppConfig.betaAssets)
}
