package message.bot

import message.api.*
import net.dv8tion.jda.api.*
import net.dv8tion.jda.api.events.message.*
import net.dv8tion.jda.api.hooks.*
import net.dv8tion.jda.api.requests.*
import net.dv8tion.jda.api.utils.*
import org.slf4j.*
import java.io.*
import java.util.*
import java.util.concurrent.*
import javax.imageio.*

class DiscordBot(private val token: String, private val stable: MindustryProvider, private val beta: MindustryProvider?) : ListenerAdapter() {
    private val logger = LoggerFactory.getLogger(DiscordBot::class.java)
    private val schemRegex = Regex("bXNjaA[A-Za-z0-9+/=]+")

    fun start() {
        try {
            JDABuilder.createDefault(token)
                .enableIntents(GatewayIntent.MESSAGE_CONTENT, GatewayIntent.GUILD_MESSAGES)
                .addEventListeners(this)
                .build()
            logger.info("Bot started and listening for messages.")
        } catch (e: Exception) { logger.error("JDA connection failed: {}", e.message) }
    }

    override fun onMessageReceived(event: MessageReceivedEvent) {
        if (event.author.isBot) return

        val content = event.message.contentRaw
        val processed = mutableSetOf<String>()

        schemRegex.findAll(content).forEach { 
            val b64 = it.value
            if (processed.add(b64)) processSchem(event, b64)
        }

        for (a in event.message.attachments) {
            val name = a.fileName.lowercase()
            if (name.endsWith(".msch")) {
                logger.info("Processing schematic attachment: {}", a.fileName)
                a.proxy.download().thenAccept { stream ->
                    try {
                        val bytes = stream.readAllBytes()
                        val b64 = Base64.getEncoder().encodeToString(bytes)
                        if (processed.add(b64)) processSchem(event, b64)
                    } catch (e: Exception) { logger.error("Failed to read msch: {}", e.message) }
                }.exceptionally { logger.error("Download failed: {}", it.message); null }
            } else if (name.endsWith(".msav")) {
                logger.info("Processing map attachment: {}", a.fileName)
                a.proxy.download().thenAccept { stream ->
                    try {
                        val f = File.createTempFile("map_", ".msav")
                        f.writeBytes(stream.readAllBytes())
                        processMap(event, f)
                    } catch (e: Exception) { logger.error("Failed to save temp map: {}", e.message) }
                }.exceptionally { logger.error("Map download failed: {}", it.message); null }
            }
        }
    }

    private fun processSchem(e: MessageReceivedEvent, b64: String) {
        CompletableFuture.runAsync {
            try {
                val img = stable.previewSchematic(b64) ?: beta?.previewSchematic(b64)
                if (img != null) send(e, img, "schematic.png")
                else logger.warn("Schematic renderer returned null")
            } catch (ex: Exception) { logger.error("Schematic processing error", ex) }
        }
    }

    private fun processMap(e: MessageReceivedEvent, f: File) {
        CompletableFuture.runAsync {
            try {
                val version = detect(f)
                logger.info("Detected map version: {}", version)
                val provider = if (version >= 11 && beta != null) beta else stable
                
                val img = provider.previewMap(f)
                if (img != null) send(e, img, "map.png")
                else logger.warn("Map renderer returned null for version {}", version)
            } catch (ex: Exception) { logger.error("Map processing error", ex) }
            finally { if (f.exists()) f.delete() }
        }
    }

    private fun detect(f: File) = try {
        DataInputStream(java.util.zip.InflaterInputStream(f.inputStream())).use {
            val h = ByteArray(4); it.readFully(h)
            if (h.contentEquals(byteArrayOf(77, 83, 65, 86))) it.readInt() else -1
        }
    } catch (_: Exception) { -1 }

    private fun send(e: MessageReceivedEvent, i: java.awt.image.BufferedImage, name: String) {
        try {
            val b = ByteArrayOutputStream()
            if (ImageIO.write(i, "png", b)) {
                e.message.replyFiles(FileUpload.fromData(b.toByteArray(), name)).queue()
                logger.info("Sent image response: {}", name)
            }
        } catch (ex: Exception) { logger.error("Failed to send image", ex) }
    }
}