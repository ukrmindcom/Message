package message.bot

import okhttp3.*
import java.io.*
import java.util.zip.*

object AssetExtractor {
    private val client = OkHttpClient()

    fun ensureAssets(v: String, dir: File): Boolean {
        val clean = v.removePrefix("v")
        val verFile = File(dir, ".version")
        if (verFile.exists() && verFile.readText().trim() == clean && File(dir, "sprites.aatls").exists()) return true

        val jar = File(dir.parentFile, "mindustry-$clean-temp.jar")
        if (!jar.exists() && !download(v, jar)) return false

        return extract(jar, dir).also { if (it) verFile.writeText(clean) }
    }

    private fun download(v: String, dest: File): Boolean {
        val tag = if (v.startsWith("v")) v else "v$v"
        val url = "https://github.com/Anuken/Mindustry/releases/download/$tag/Mindustry.jar"
        return try {
            val req = Request.Builder().url(url).build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return false
                res.body?.let { b -> dest.parentFile.mkdirs(); FileOutputStream(dest).use { b.byteStream().copyTo(it) }; true } ?: false
            }
        } catch (_: Exception) { false }
    }

    private fun extract(jar: File, dir: File): Boolean {
        dir.mkdirs()
        return try {
            ZipFile(jar).use { zip ->
                zip.entries().asSequence().forEach { e ->
                    val name = when {
                        e.name.startsWith("sprites/") -> e.name.substringAfter("sprites/")
                        e.name.startsWith("assets/sprites/") -> e.name.substringAfter("assets/sprites/")
                        e.name == "block_colors.png" || e.name == "assets/block_colors.png" -> "block_colors.png"
                        else -> null
                    }
                    if (name != null && (name.endsWith(".png") || name.endsWith(".aatls"))) {
                        val out = File(dir, name); out.parentFile.mkdirs()
                        zip.getInputStream(e).use { it.copyTo(out.outputStream()) }
                    }
                }
            }; true
        } catch (_: Exception) { false }
    }
}