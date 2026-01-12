package message.api

import java.io.File

class MindustryAssetProcessor {
    fun process(rawDir: File, outputDir: File) {
        outputDir.mkdirs()
        
        val spritesOut = File(rawDir.parentFile, "sprites_out")
        val spritesPacked = File(rawDir.parentFile.parentFile, "assets/sprites")
        
        val sources = listOf(spritesOut, spritesPacked, rawDir)
        var count = 0
        
        sources.forEach { dir ->
            if (dir.exists() && dir.isDirectory) {
                dir.walkTopDown().filter { it.isFile && it.extension == "png" }.forEach { file ->
                    val dest = File(outputDir, file.name)
                    if (!dest.exists() || dir == spritesOut) {
                        file.copyTo(dest, overwrite = true)
                        count++
                    }
                }
            }
        }
        
        val aatls = File(spritesPacked, "sprites.aatls")
        if (aatls.exists()) {
            aatls.copyTo(File(outputDir, "sprites.aatls"), overwrite = true)
        }
        
        println("Processed $count sprites from sources.")
    }
}
