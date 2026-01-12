package message.beta

import arc.graphics.*
import arc.graphics.g2d.*
import arc.graphics.g2d.TextureAtlas.AtlasRegion
import arc.graphics.gl.PixmapTextureData
import arc.math.*
import java.awt.AlphaComposite
import java.awt.Graphics2D
import java.awt.geom.AffineTransform
import java.awt.image.BufferedImage

class AwtBatch(val sprites: MutableMap<String, BufferedImage>) : Batch() {
    private val dummyImage = BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB)
    var g: Graphics2D = dummyImage.createGraphics()
    var image: BufferedImage = dummyImage
    val drawColor: Color = Color.white
    private val tintCache = mutableMapOf<Pair<BufferedImage, Int>, BufferedImage>()

    override fun setPackedColor(packedColor: Float) {
        super.setPackedColor(packedColor)
        drawColor.abgr8888(packedColor)
    }

    override fun draw(region: TextureRegion, x: Float, y: Float, originX: Float, originY: Float, width: Float, height: Float, rotation: Float) {
        val name = if (region is AtlasRegion) region.name else (region.texture as? MockTexture)?.name ?: "unknown"
        
        val wx = x + 4f
        val wy = y + 4f
        
        val rx = Math.round(wx * 4f).toFloat()
        val ry = Math.round(wy * 4f).toFloat()
        val rw = Math.round(width * 4f).toFloat()
        val rh = Math.round(height * 4f).toFloat()
        
        val drawY = image.height - ry - rh

        val oldTransform = g.transform
        val oldComposite = g.composite
        
        val at = AffineTransform()
        at.translate(rx.toDouble(), drawY.toDouble())
        at.rotate(-rotation.toDouble() * Mathf.degRad, (originX * 4).toDouble(), (originY * 4).toDouble())
        g.transform = at
        
        val finalAlpha = if (drawColor.a > 0.995f) 1.0f else drawColor.a
        g.composite = if (finalAlpha < 1.0f) AlphaComposite.getInstance(AlphaComposite.SRC_OVER, finalAlpha) else AlphaComposite.SrcOver

        if (name == "white" || name == "whiteui") {
            g.color = java.awt.Color(drawColor.r, drawColor.g, drawColor.b, drawColor.a)
            g.fillRect(0, 0, rw.toInt(), rh.toInt())
        } else {
            var sprite = sprites[name]
            
            if (sprite == null && region.texture != null) {
                val data = region.texture.textureData
                if (data is PixmapTextureData) {
                    val pix = data.consumePixmap()
                    if (pix != null) {
                        sprite = BufferedImage(pix.width, pix.height, BufferedImage.TYPE_INT_ARGB)
                        for (ty in 0 until pix.height) {
                            for (tx in 0 until pix.width) {
                                val color = pix.get(tx, ty)
                                val r = (color ushr 24) and 0xff
                                val g1 = (color ushr 16) and 0xff
                                val b = (color ushr 8) and 0xff
                                val a = color and 0xff
                                sprite.setRGB(tx, ty, (a shl 24) or (r shl 16) or (g1 shl 8) or b)
                            }
                        }
                    }
                }
            }

            val spriteToDraw = sprite ?: sprites["error"] ?: return
            val imgToDraw = if (drawColor.r < 0.99f || drawColor.g < 0.99f || drawColor.b < 0.99f) {
                tintCache.getOrPut(spriteToDraw to (drawColor.argb8888() and 0x00ffffff)) {
                    val res = BufferedImage(spriteToDraw.width, spriteToDraw.height, BufferedImage.TYPE_INT_ARGB)
                    val g2 = res.createGraphics()
                    g2.drawImage(spriteToDraw, 0, 0, null)
                    g2.dispose()
                    for (tx in 0 until res.width) {
                        for (ty in 0 until res.height) {
                            val argb = res.getRGB(tx, ty)
                            val sa = (argb ushr 24) and 0xff
                            if (sa == 0) continue
                            val sr = (argb ushr 16) and 0xff; val sg = (argb ushr 8) and 0xff; val sb = argb and 0xff
                            res.setRGB(tx, ty, (sa shl 24) or ((sr * drawColor.r).toInt() shl 16) or ((sg * drawColor.g).toInt() shl 8) or (sb * drawColor.b).toInt())
                        }
                    }
                    res
                }
            } else {
                spriteToDraw
            }
            g.drawImage(imgToDraw, 0, 0, rw.toInt(), rh.toInt(), null)
        }
        
        g.transform = oldTransform
        g.composite = oldComposite
    }

    override fun draw(texture: Texture, spriteVertices: FloatArray, offset: Int, count: Int) {}
    override fun flush() {}
    override fun draw(request: Runnable) { request.run() }
}

class MockTexture(val name: String, width: Int, height: Int) : Texture(MockTextureData(width, height)) {
    init { this.width = width; this.height = height }
}

class MockTextureData(val w: Int, val h: Int) : TextureData {
    override fun isCustom(): Boolean = true
    override fun isPrepared(): Boolean = true
    override fun prepare() {}
    override fun consumePixmap(): Pixmap = Pixmap(w, h)
    override fun disposePixmap(): Boolean = true
    override fun consumeCustomData(target: Int) {}
    override fun getWidth(): Int = w
    override fun getHeight(): Int = h
    override fun getFormat(): Pixmap.Format = Pixmap.Format.rgba8888
    override fun useMipMaps(): Boolean = false
}

class MockPixmap(val img: BufferedImage) : Pixmap(img.width, img.height) {
    private fun rgbaToArgb(rgba: Int): Int {
        val r = (rgba ushr 24) and 0xff; val g = (rgba ushr 16) and 0xff; val b = (rgba ushr 8) and 0xff; val a = rgba and 0xff
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }
    private fun argbToRgba(argb: Int): Int {
        val a = (argb ushr 24) and 0xff; val r = (argb ushr 16) and 0xff; val g = (argb ushr 8) and 0xff; val b = argb and 0xff
        return (r shl 24) or (g shl 16) or (b shl 8) or a
    }
    override fun get(x: Int, y: Int): Int = if(x in 0 until width && y in 0 until height) argbToRgba(img.getRGB(x, y)) else 0
    override fun getRaw(x: Int, y: Int): Int = get(x, y)
    override fun getA(x: Int, y: Int): Int = (img.getRGB(x, y) ushr 24) and 0xff
    override fun setRaw(x: Int, y: Int, color: Int) { if (x in 0 until width && y in 0 until height) img.setRGB(x, y, rgbaToArgb(color)) }
    override fun fill(color: Int) {
        val r = (color ushr 24) and 0xff; val g1 = (color ushr 16) and 0xff; val b = (color ushr 8) and 0xff; val a = color and 0xff
        val g = img.createGraphics(); g.composite = AlphaComposite.Src; g.color = java.awt.Color(r, g1, b, a); g.fillRect(0, 0, width, height); g.dispose()
    }
    override fun draw(other: Pixmap, srcx: Int, srcy: Int, srcw: Int, srch: Int, dstx: Int, dsty: Int, dstw: Int, dsth: Int, filtering: Boolean, blending: Boolean) {
        val otherImg = (other as? MockPixmap)?.img ?: return
        val g = img.createGraphics(); g.composite = if (blending) AlphaComposite.SrcOver else AlphaComposite.Src
        g.drawImage(otherImg, dstx, dsty, dstx + dstw, dsty + dsth, srcx, srcy, srcx + srcw, srcy + srch, null); g.dispose()
    }
    override fun crop(x: Int, y: Int, width: Int, height: Int): Pixmap {
        val res = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        val g = res.createGraphics(); g.drawImage(img, 0, 0, width, height, x, y, x + width, y + height, null); g.dispose()
        return MockPixmap(res)
    }
    override fun copy(): Pixmap {
        val res = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        val g = res.createGraphics(); g.drawImage(img, 0, 0, null); g.dispose()
        return MockPixmap(res)
    }
    override fun flipX(): Pixmap {
        val res = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        val g = res.createGraphics(); g.drawImage(img, width, 0, -width, height, null); g.dispose()
        return MockPixmap(res)
    }
    override fun flipY(): Pixmap {
        val res = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        val g = res.createGraphics(); g.drawImage(img, 0, height, width, -height, null); g.dispose()
        return MockPixmap(res)
    }
}