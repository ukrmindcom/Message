package message.app

import message.api.MindustryProvider
import net.dv8tion.jda.api.JDABuilder
import net.dv8tion.jda.api.events.message.MessageReceivedEvent
import net.dv8tion.jda.api.hooks.ListenerAdapter
import net.dv8tion.jda.api.requests.GatewayIntent
import net.dv8tion.jda.api.utils.FileUpload
import org.slf4j.LoggerFactory
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CompletableFuture
import javax.imageio.ImageIO

/**
 * Very temporary.
 * @author stabu_
 */
class DiscordBot(
    private val token: String,
    private val stable: MindustryProvider,
    private val beta: MindustryProvider?
) : ListenerAdapter() {

    private val logger = LoggerFactory.getLogger(DiscordBot::class.java)

    fun start() {
        JDABuilder.createDefault(token)
            .enableIntents(GatewayIntent.MESSAGE_CONTENT, GatewayIntent.GUILD_MESSAGES)
            .addEventListeners(this)
            .build()
        logger.info("Discord bot started.")
    }

    private val schemRegex = Regex("bXNjaA[A-Za-z0-9+/=]+")

    override fun onMessageReceived(event: MessageReceivedEvent) {
        if (event.author.isBot) return

        val content = event.message.contentRaw
        
        schemRegex.findAll(content).forEach { match ->
            renderSchematic(event, match.value)
        }

        for (attachment in event.message.attachments) {
            val ext = attachment.fileExtension?.lowercase()
            logger.debug("Received attachment: {} with extension: {}", attachment.fileName, ext)
            
            if (ext == "msch") {
                attachment.proxy.download().thenAccept { stream ->
                    try {
                        val bytes = stream.readAllBytes()
                        val base64 = java.util.Base64.getEncoder().encodeToString(bytes)
                        renderSchematic(event, base64)
                    } catch (e: Exception) {
                        logger.error("Error processing msch attachment", e)
                    }
                }
            } else if (ext == "msav") {
                logger.debug("Processing map attachment...")
                attachment.proxy.download().thenAccept { stream ->
                    val tempFile = File.createTempFile("map", ".msav")
                    try {
                        val bytes = stream.readAllBytes()
                        logger.debug("Downloaded map bytes: {}", bytes.size)
                        tempFile.writeBytes(bytes)
                        renderMap(event, tempFile)
                    } catch (e: Exception) {
                        logger.error("Error processing map attachment", e)
                        tempFile.delete()
                    }
                }
            }
        }
    }

    private fun renderSchematic(event: MessageReceivedEvent, base64: String) {
        CompletableFuture.runAsync {
            try {
                logger.debug("Rendering schematic...")
                val image = stable.previewSchematic(base64) ?: beta?.previewSchematic(base64)
                if (image != null) {
                    val baos = ByteArrayOutputStream()
                    ImageIO.write(image, "png", baos)
                    event.message.replyFiles(FileUpload.fromData(baos.toByteArray(), "preview.png")).queue()
                    logger.info("Schematic rendered and sent.")
                } else {
                    logger.warn("Schematic rendering returned null.")
                }
            } catch (e: Exception) {
                logger.error("Exception rendering schematic", e)
            }
        }
    }

    private fun renderMap(event: MessageReceivedEvent, file: File) {
        CompletableFuture.runAsync {
            try {
                logger.debug("Rendering map: {}", file.absolutePath)
                
                val version = try {
                    java.io.DataInputStream(java.util.zip.InflaterInputStream(file.inputStream())).use { stream ->
                        val header = ByteArray(4)
                        stream.readFully(header)
                        
                        val expected = byteArrayOf('M'.code.toByte(), 'S'.code.toByte(), 'A'.code.toByte(), 'V'.code.toByte())
                        if (!header.contentEquals(expected)) {
                            -1
                        } else {
                            stream.readInt()
                        }
                    }
                } catch (e: Exception) {
                    logger.error("Error reading map version", e)
                    -1
                }

                logger.debug("Map version detected: {}", version)
                
                val image = if (version >= 11 && beta != null) {
                    logger.debug("Using Beta provider for version {}", version)
                    beta.previewMap(file)
                } else {
                    logger.debug("Using Stable provider for version {}", version)
                    stable.previewMap(file)
                }
                
                if (image != null) {
                    val baos = ByteArrayOutputStream()
                    ImageIO.write(image, "png", baos)
                    event.message.replyFiles(FileUpload.fromData(baos.toByteArray(), "map_preview.png")).queue()
                    logger.info("Map rendered and sent.")
                } else {
                    logger.warn("Map rendering returned null.")
                }
            } catch (e: Exception) {
                logger.error("Exception rendering map", e)
            } finally {
                if (file.exists()) {
                    file.delete()
                    logger.debug("Temp file deleted: {}", file.absolutePath)
                }
            }
        }
    }
}
