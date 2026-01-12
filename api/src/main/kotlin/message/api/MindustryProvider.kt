package message.api

import java.awt.image.BufferedImage
import java.io.File

interface MindustryProvider {
    val version: String
    fun previewSchematic(base64: String): BufferedImage?
    fun previewMap(file: File): BufferedImage?

    companion object {
        val LOCK = Any()
    }
}
