package message.renderer

import arc.graphics.*
import arc.graphics.g2d.*
import arc.graphics.g2d.TextureAtlas.*
import arc.graphics.gl.*
import arc.math.*
import java.awt.AlphaComposite
import java.awt.Graphics2D
import java.awt.geom.*
import java.awt.image.*
import java.util.*

class AwtBatch(val sprites: MutableMap<String, BufferedImage>) : Batch() {
    private val dummyImage = BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB)
    var g: Graphics2D = dummyImage.createGraphics()
    var image: BufferedImage = dummyImage
    private val tintCache = object : LinkedHashMap<Long, BufferedImage>(200, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<Long, BufferedImage>) = size > 1500
    }
    private val drawColor = Color(Color.white)
    private val colorCache = mutableMapOf<Int, java.awt.Color>()
    private val transform = AffineTransform()

    override fun setPackedColor(packedColor: Float) {
        super.setPackedColor(packedColor)
        drawColor.abgr8888(packedColor)
    }

    public override fun flush() {
        colorCache.clear()
    }

    private fun getAwtColor(c: Color): java.awt.Color {
        val argb = c.argb8888()
        return colorCache.getOrPut(argb) { java.awt.Color(c.r, c.g, c.b, c.a) }
    }

    override fun draw(region: TextureRegion, x: Float, y: Float, originX: Float, originY: Float, width: Float, height: Float, rotation: Float) {
        val name = (region as? AtlasRegion)?.name ?: (region.texture as? MockTexture)?.texName ?: "none"
        val lookupName = (region.texture as? MockTexture)?.texName ?: name

        val wx = x + 4f
        val wy = y + 4f

        val rx = Math.round(wx * 4f).toDouble()
        val ry = Math.round(wy * 4f).toDouble()
        val rw = Math.round(width * 4f).toDouble()
        val rh = Math.round(height * 4f).toDouble()

        val drawY = image.height.toDouble() - ry - rh

        val oldTransform = g.transform
        val oldComposite = g.composite

        transform.setToTranslation(rx, drawY)
        transform.rotate(-rotation.toDouble() * Mathf.degRad, (originX * 4).toDouble(), (originY * 4).toDouble())
        
        if (region is AtlasRegion && region.rotate) {
            transform.rotate(-90.0 * Mathf.degRad, (originX * 4).toDouble(), (originY * 4).toDouble())
            transform.translate(0.0, -rh)
        }
        
        g.transform = transform

        val finalAlpha = if (drawColor.a > 0.995f) 1.0f else drawColor.a
        g.composite = if (finalAlpha < 1.0f) AlphaComposite.getInstance(AlphaComposite.SRC_OVER, finalAlpha) else AlphaComposite.SrcOver  

        if (name == "white" || name == "whiteui") {
            g.color = getAwtColor(drawColor)
            g.fillRect(0, 0, rw.toInt(), rh.toInt())
        } else {
            var page = sprites[lookupName]

            if (page == null && region.texture != null) {
                try {
                    val data = region.texture.textureData
                    if (data is PixmapTextureData) {
                        val pix = data.consumePixmap()
                        if (pix != null) {
                            val converted = BufferedImage(pix.width, pix.height, BufferedImage.TYPE_INT_ARGB)
                            for (ty in 0 until pix.height) {
                                for (tx in 0 until pix.width) {
                                    val colorInt = pix.get(tx, ty)
                                    val r = (colorInt ushr 24) and 0xff
                                    val g1 = (colorInt ushr 16) and 0xff
                                    val b = (colorInt ushr 8) and 0xff
                                    val a = colorInt and 0xff
                                    converted.setRGB(tx, ty, (a shl 24) or (r shl 16) or (g1 shl 8) or b)
                                }
                            }
                            page = converted
                            if (name != "unknown" && name != "none") sprites[name] = page
                        }
                    }
                } catch (_: Throwable) {}
            }

            val pageToDraw = page ?: sprites["error"] ?: return
            val isTinted = drawColor.r < 0.99f || drawColor.g < 0.99f || drawColor.b < 0.99f
            
            if (isTinted) {
                val colorBits = drawColor.argb8888() and 0xFFFFFF
                val cacheKey = (name.hashCode().toLong() shl 32) or (colorBits.toLong() and 0xFFFFFFFFL)
                
                val tintedRegion = tintCache.getOrPut(cacheKey) {
                    val sub = if (region is AtlasRegion) {
                        pageToDraw.getSubimage(region.getX(), region.getY(), region.width, region.height)
                    } else {
                        pageToDraw
                    }
                    val w = sub.width; val h = sub.height
                    val res = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
                    val pixels = IntArray(w * h)
                    sub.getRGB(0, 0, w, h, pixels, 0, w)
                    
                    val r = drawColor.r; val g1 = drawColor.g; val b = drawColor.b
                    for (i in pixels.indices) {
                        val argb = pixels[i]
                        val a = (argb ushr 24) and 0xff
                        if (a == 0) continue
                        val sr = (argb ushr 16) and 0xff; val sg = (argb ushr 8) and 0xff; val sb = argb and 0xff
                        pixels[i] = (a shl 24) or ((sr * r).toInt() shl 16) or ((sg * g1).toInt() shl 8) or (sb * b).toInt()
                    }
                    res.setRGB(0, 0, w, h, pixels, 0, w)
                    res
                }
                g.drawImage(tintedRegion, 0, 0, rw.toInt(), rh.toInt(), null)
            } else {
                if (region is AtlasRegion) {
                    g.drawImage(pageToDraw, 0, 0, rw.toInt(), rh.toInt(), region.getX(), region.getY(), region.getX() + region.width, region.getY() + region.height, null)
                } else {
                    g.drawImage(pageToDraw, 0, 0, rw.toInt(), rh.toInt(), 0, 0, region.width, region.height, null)
                }
            }
        }

        g.transform = oldTransform
        g.composite = oldComposite
    }

    override fun draw(texture: Texture?, vertices: FloatArray?, offset: Int, count: Int) {
        if (vertices == null || count < 20) return
        val oldComposite = g.composite
        val finalAlpha = if (drawColor.a > 0.995f) 1.0f else drawColor.a
        g.composite = if (finalAlpha < 1.0f) AlphaComposite.getInstance(AlphaComposite.SRC_OVER, finalAlpha) else AlphaComposite.SrcOver 
        g.color = java.awt.Color(drawColor.r, drawColor.g, drawColor.b, drawColor.a)
        
        for (j in 0 until count step 20) {
            val path = Path2D.Double()
            val s = offset + j
            path.moveTo((vertices[s + 0] * 4.0), (image.height.toDouble() - (vertices[s + 1] * 4.0)))
            for (i in 1 until 4) {
                val idx = s + i * 5
                path.lineTo((vertices[idx + 0] * 4.0), (image.height.toDouble() - (vertices[idx + 1] * 4.0)))
            }
            path.closePath()
            g.fill(path)
        }
        g.composite = oldComposite
    }

    override fun draw(request: Runnable) { request.run() }
}

class MockTexture(val texName: String, width: Int, height: Int) : Texture(MockTextureData(width, height)) {
    init { this.width = width; this.height = height }
}

class MockTextureData(val w: Int, val h: Int) : TextureData {
    override fun isCustom(): Boolean = true
    override fun isPrepared(): Boolean = true
    override fun prepare() {}
    override fun consumePixmap(): Pixmap = MockPixmap(w, h)
    override fun disposePixmap(): Boolean = true
    override fun consumeCustomData(target: Int) {}
    override fun getWidth(): Int = w
    override fun getHeight(): Int = h
    override fun getFormat(): Pixmap.Format = Pixmap.Format.rgba8888
    override fun useMipMaps(): Boolean = false
}

class MockPixmap(val img: BufferedImage) : Pixmap(img.width, img.height) {
    constructor(width: Int, height: Int) : this(BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB))
    private fun convA(argb: Int) = (argb ushr 24) and 0xff
    private fun convR(argb: Int) = (argb ushr 16) and 0xff
    private fun convG(argb: Int) = (argb ushr 8) and 0xff
    private fun convB(argb: Int) = argb and 0xff

    override fun get(x: Int, y: Int): Int {
        if(x !in 0 until width || y !in 0 until height) return 0
        val argb = img.getRGB(x, y)
        return (convR(argb) shl 24) or (convG(argb) shl 16) or (convB(argb) shl 8) or convA(argb)
    }
    override fun getRaw(x: Int, y: Int): Int = get(x, y)
    override fun getA(x: Int, y: Int): Int = (img.getRGB(x, y) ushr 24) and 0xff
    override fun setRaw(x: Int, y: Int, color: Int) { 
        if (x in 0 until width && y in 0 until height) {
            val r = (color ushr 24) and 0xff; val g = (color ushr 16) and 0xff; val b = (color ushr 8) and 0xff; val a = color and 0xff
            img.setRGB(x, y, (a shl 24) or (r shl 16) or (g shl 8) or b)
        }
    }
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

class MockPixmapRegion(val pix: MockPixmap, x: Int = 0, y: Int = 0, w: Int = pix.width, h: Int = pix.height) : PixmapRegion(pix, x, y, w, h) {
    override fun get(x: Int, y: Int): Int = pix.get(this.x + x, this.y + y)
    override fun getA(x: Int, y: Int): Int = pix.getA(this.x + x, this.y + y)
}
