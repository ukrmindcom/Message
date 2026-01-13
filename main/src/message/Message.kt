package message

import message.bot.*

fun main() {
    println("--- Mindustry Message Bot ---")

    if (!AssetExtractor.ensureAssets(AppConfig.stableVersion, AppConfig.stableAssetsDir)) return
    if (AppConfig.enableBeta == true) AssetExtractor.ensureAssets(AppConfig.betaVersion, AppConfig.betaAssetsDir)

    val stable = message.renderer.StableProvider(AppConfig.stableAssetsDir)
    val beta = if (AppConfig.enableBeta == true) message.renderer.BetaProvider(AppConfig.betaAssetsDir) else null

    if (AppConfig.validate()) DiscordBot(AppConfig.discordToken, stable, beta).start()
}
