package message.renderer

import arc.*
import arc.graphics.g2d.*
import arc.mock.*
import arc.struct.*
import arc.util.io.*
import message.api.*
import mindustry.*
import mindustry.content.*
import mindustry.core.*
import mindustry.world.*
import mindustry.entities.units.*
import mindustry.game.*
import mindustry.io.*
import mindustry.io.SaveFileReader.*
import mindustry.world.blocks.environment.*
import mindustry.ctype.*
import arc.graphics.g2d.TextureAtlas.*
import org.slf4j.*
import java.awt.image.*
import java.io.*
import java.util.zip.*
import javax.imageio.*
import java.awt.*

class StableProvider(assetsDir: File) : MindustryProvider {
    override val version = "v146"
    private val sprites = mutableMapOf<String, BufferedImage>()
    private val batch = AwtBatch(sprites)

    private val atlas: TextureAtlas
    private val content: ContentLoader
    private val state: GameState
    private val world: World

    private val logger = LoggerFactory.getLogger(StableProvider::class.java)

    init {
        Core.gl = MockGL20(); Core.gl20 = Core.gl
        Core.settings = MockSettings(); Core.graphics = MockGraphics()

        Vars.headless = true
        content = ContentLoader(); Vars.content = content
        content.createBaseContent()
        content.each { try { it.init() } catch (_: Throwable) {} }

        state = GameState(); Vars.state = state
        world = object : World() { override fun tile(x: Int, y: Int): Tile = Tile(x, y) }
        Vars.world = world

        val atlasData = File(assetsDir, "sprites.aatls")
        atlas = if (atlasData.exists()) {
            val data = TextureAtlasData(arc.files.Fi.get(atlasData.absolutePath), arc.files.Fi.get(assetsDir.absolutePath), false)
            val res = object : TextureAtlas() {
                val customRegionMap = ObjectMap<String, AtlasRegion>()
                val errorReg = AtlasRegion(MockTexture("error", 32, 32), 0, 0, 32, 32).apply { name = "error" }
                init { error = errorReg }
                override fun find(name: String): AtlasRegion = customRegionMap.get(name, errorReg)
                override fun has(name: String): Boolean = customRegionMap.containsKey(name)
                override fun getPixmap(region: AtlasRegion): PixmapRegion {
                    val pageName = (region.texture as? MockTexture)?.texName
                    val sprite = sprites[pageName] ?: return MockPixmapRegion(MockPixmap(32, 32))
                    return MockPixmapRegion(MockPixmap(sprite), region.getX(), region.getY(), region.width, region.height)
                }
                override fun isFound(region: TextureRegion): Boolean = region != errorReg
                override fun find(name: String, def: TextureRegion): TextureRegion { val r = find(name); return if (isFound(r)) r else def }
                override fun find(name: String, def: String): AtlasRegion { val r = find(name); return if (isFound(r)) r else find(def) }
            }

            val pageImages = ObjectMap<TextureAtlasData.AtlasPage, BufferedImage>()
            for (page in data.pages) {
                val rawImg = ImageIO.read(page.textureFile.file())
                val img = if (rawImg.type == BufferedImage.TYPE_INT_ARGB) rawImg else {
                    val converted = BufferedImage(rawImg.width, rawImg.height, BufferedImage.TYPE_INT_ARGB)
                    val g2 = converted.createGraphics()
                    g2.drawImage(rawImg, 0, 0, null)
                    g2.dispose()
                    converted
                }
                pageImages.put(page, img)
                sprites[page.textureFile.nameWithoutExtension()] = img
            }

            for (reg in data.regions) {
                val pageImg = pageImages.get(reg.page)
                if (pageImg != null) {
                    val regionImg = pageImg.getSubimage(reg.left, reg.top, reg.width, reg.height)
                    sprites[reg.name] = regionImg
                    
                    val currentTexture = MockTexture(reg.page.textureFile.nameWithoutExtension(), pageImg.width, pageImg.height)
                    val region = AtlasRegion(currentTexture, reg.left, reg.top, reg.width, reg.height)
                    region.name = reg.name
                    region.offsetX = reg.offsetX; region.offsetY = reg.offsetY
                    region.originalWidth = reg.originalWidth; region.originalHeight = reg.originalHeight
                    region.rotate = reg.rotate; region.splits = reg.splits; region.pads = reg.pads
                    res.customRegionMap.put(reg.name, region)
                }
            }
            res
        } else {
            object : TextureAtlas() {
                private val regions = ObjectMap<String, AtlasRegion>()
                private val errorReg = AtlasRegion(MockTexture("error", 32, 32), 0, 0, 32, 32).apply { name = "error" }
                init { error = errorReg }
                override fun find(name: String): AtlasRegion {
                    var reg = regions.get(name); if (reg != null && reg != errorReg) return reg
                    val names = listOf(name, "$name-0", "$name-default", "$name-base")
                    for (n in names) {
                        val pix = sprites[n]
                        if (pix != null) {
                            reg = AtlasRegion(MockTexture(n, pix.width, pix.height), 0, 0, pix.width, pix.height).apply { this.name = n }     
                            regions.put(name, reg); return reg
                        }
                    }
                    return errorReg
                }
                override fun has(name: String): Boolean = sprites.containsKey(name) || sprites.containsKey("$name-0")
                override fun getPixmap(region: AtlasRegion): PixmapRegion {
                    val sprite = sprites[region.name] ?: return MockPixmapRegion(MockPixmap(32, 32))
                    return MockPixmapRegion(MockPixmap(sprite))
                }
                override fun isFound(region: TextureRegion): Boolean = region != errorReg
                override fun find(name: String, def: TextureRegion): TextureRegion { val r = find(name); return if (isFound(r)) r else def }
                override fun find(name: String, def: String): AtlasRegion { val r = find(name); return if (isFound(r)) r else find(def) }
            }
        }
        Core.atlas = atlas; Core.batch = batch
        Draw.scl = 0.25f; Lines.useLegacyLine = true

        content.each { try { it.load() } catch (_: Throwable) {} }
        content.each { c -> if (c is UnlockableContent) try { c.loadIcon() } catch (_: Throwable) {} }

        try {
            val colorsFile = File(assetsDir, "block_colors.png")
            if (colorsFile.exists()) {
                val image = ImageIO.read(colorsFile)
                for (block in content.blocks()) {
                    if (block.id.toInt() < image.width) {
                        block.mapColor.argb8888(image.getRGB(block.id.toInt(), 0)); block.hasColor = true
                    }
                    if (block is OreBlock) { block.mapColor.set(block.itemDrop.color); block.hasColor = true }
                }
            }
        } catch (_: Exception) {}
    }

    private fun setupContext(localBatch: Batch) {
        Core.atlas = atlas; Core.batch = localBatch; Vars.content = content; Vars.state = state; Vars.world = world
    }

    override fun previewSchematic(base64: String): BufferedImage? = synchronized(MindustryProvider.LOCK) {
        val localBatch = AwtBatch(sprites); setupContext(localBatch)
        return try {
            val schem = Schematics.readBase64(base64)
            if (schem.tiles.isEmpty) return null
            val image = BufferedImage(schem.width * 32, schem.height * 32, BufferedImage.TYPE_INT_ARGB)
            val g = image.createGraphics().apply {
                setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR)
                setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF)
            }
            localBatch.g = g; localBatch.image = image
            val plans = Seq<BuildPlan>()
            schem.tiles.each { plans.add(BuildPlan(it.x.toInt(), it.y.toInt(), it.rotation.toInt(), it.block, it.config).apply { worldContext = false; animScale = 1f }) }
            plans.forEach { Draw.reset(); Draw.scl = 0.25f; it.block.drawPlanRegion(it, plans) }
            plans.forEach { Draw.reset(); Draw.scl = 0.25f; it.block.drawPlanConfigTop(it, plans) }
            g.dispose(); image
        } catch (e: Exception) { logger.error("Error rendering schematic", e); null }
    }

    override fun previewMap(file: File): BufferedImage? = synchronized(MindustryProvider.LOCK) {
        val localBatch = AwtBatch(sprites); setupContext(localBatch)
        return try {
            val ifs = InflaterInputStream(file.inputStream()); val counter = CounterInputStream(ifs); val stream = DataInputStream(counter)
            SaveIO.readHeader(stream); val version = stream.readInt()
            val ver = SaveIO.getSaveWriter(version) ?: return null
            var width = 0; var height = 0
            val regionMethod = ver::class.java.methods.find { it.name == "region" || it.name == "readRegion" }
            fun readReg(n: String, r: IORunner<DataInput>) { regionMethod?.invoke(ver, n, stream, counter, r) }
            readReg("meta") { inStream -> val meta = ver.readStringMap(inStream); width = meta.getInt("width"); height = meta.getInt("height") }
            if (width <= 0 || height <= 0) return null
            val floors = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB); val walls = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
            readReg("content") { inStream -> ver.readContentHeader(inStream) }
            if (version >= 11) {
                readReg("patches") { inStream ->
                    try {
                        ver::class.java.getMethod("skipContentPatches", DataInput::class.java).invoke(ver, inStream)
                    } catch (_: NoSuchMethodException) {}
                }
            }
            val floorIds = ShortArray(width * height); val overlays = BooleanArray(width * height)
            val tile = object : CachedTile() {
                override fun setBlock(type: Block) {
                    super.setBlock(type)
                    val c = MapIO.colorFor(block(), Blocks.air, Blocks.air, team())
                    if (c != 255 && c != 0) walls.setRGB(x.toInt(), floors.height - 1 - y.toInt(), conv(c))
                }
            }
            readReg("map") { inStream ->
                ver.readMap(inStream, object : WorldContext {
                    override fun resize(w: Int, h: Int) {}
                    override fun isGenerating(): Boolean = false
                    override fun begin() { Vars.world.isGenerating = true }
                    override fun end() { Vars.world.isGenerating = false }
                    override fun onReadBuilding() {
                        if (tile.build != null) {
                            val c = tile.build.team.color.argb8888(); val size = tile.block().size; val offset = -(size - 1) / 2
                            for (dx in 0 until size) for (dy in 0 until size) {
                                val drawx = tile.x + dx + offset; val drawy = tile.y + dy + offset
                                if (drawx in 0 until width && drawy in 0 until height) walls.setRGB(drawx, floors.height - 1 - drawy, c)
                            }
                        }
                    }
                    override fun tile(index: Int): Tile { tile.x = (index % width).toShort(); tile.y = (index / width).toShort(); return tile }
                    override fun create(x: Int, y: Int, floorID: Int, overlayID: Int, wallID: Int): Tile {
                        val floor = Vars.content.block(floorID); val overlay = Vars.content.block(overlayID); val wall = Vars.content.block(wallID)
                        if (overlayID != 0) floors.setRGB(x, floors.height - 1 - y, conv(MapIO.colorFor(Blocks.air, Blocks.air, overlay, Team.derelict)))
                        else floors.setRGB(x, floors.height - 1 - y, conv(MapIO.colorFor(Blocks.air, floor, Blocks.air, Team.derelict)))
                        if (wall != Blocks.air) {
                            val c = MapIO.colorFor(wall, Blocks.air, Blocks.air, Team.derelict)
                            if (c != 0) walls.setRGB(x, floors.height - 1 - y, conv(c))
                        }
                        floorIds[x + y * width] = floorID.toShort(); overlays[x + y * width] = overlayID != 0
                        return tile
                    }
                    override fun onReadTileData() {
                        val block = tile.block(); val floor = Vars.content.block(floorIds[tile.x + tile.y * width].toInt())
                        if (!block.synthetic() && block != Blocks.air) {
                            val color = block.minimapColor(tile)
                            if (color != 0) walls.setRGB(tile.x.toInt(), floors.height - 1 - tile.y.toInt(), conv(color))
                        } else if (!overlays[tile.x + tile.y * width] && block == Blocks.air) {
                            val color = floor.minimapColor(tile)
                            if (color != 0) floors.setRGB(tile.x.toInt(), floors.height - 1 - tile.y.toInt(), conv(color))
                        }
                    }
                })
            }
            floors.createGraphics().apply { drawImage(walls, 0, 0, null); dispose() }
            floors
        } catch (e: Exception) { logger.error("Error rendering map", e); null }
    }
    private fun conv(rgba: Int): Int {
        val r = (rgba ushr 24) and 0xff; val g = (rgba ushr 16) and 0xff; val b = (rgba ushr 8) and 0xff; val a = rgba and 0xff
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }
}
