package message.renderer

import arc.*
import arc.graphics.g2d.*
import arc.graphics.g2d.TextureAtlas.*
import arc.util.io.*
import message.api.*
import mindustry.*
import mindustry.content.*
import mindustry.core.*
import mindustry.game.*
import mindustry.io.*
import mindustry.io.SaveFileReader.*
import mindustry.world.blocks.environment.*
import mindustry.world.*
import arc.struct.*
import org.slf4j.*
import java.awt.image.*
import java.io.*
import java.util.zip.*
import javax.imageio.*

class BetaProvider(val assetsDir: File? = null) : MindustryProvider {
    override val version: String = "Beta"

    private val sprites = mutableMapOf<String, BufferedImage>()
    private val localBatch = AwtBatch(sprites)
    private val atlas: TextureAtlas

    private val logger = LoggerFactory.getLogger(BetaProvider::class.java)

    init {
        Core.gl = arc.mock.MockGL20(); Core.gl20 = Core.gl
        Core.settings = arc.mock.MockSettings(); Core.graphics = arc.mock.MockGraphics()
        
        val atlasData = if (assetsDir != null) File(assetsDir, "sprites.aatls") else null
        atlas = if (atlasData != null && atlasData.exists()) {
            val data = TextureAtlasData(arc.files.Fi.get(atlasData.absolutePath), arc.files.Fi.get(assetsDir!!.absolutePath), false)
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

        Core.atlas = atlas; Core.batch = localBatch
        
        if (Vars.content == null || Vars.content.blocks().isEmpty) {
            Vars.headless = true; Vars.content = ContentLoader(); Vars.state = GameState(); Vars.world = World()
            Vars.content.createBaseContent()
            Vars.content.each { try { it.init() } catch(_: Throwable){} }
            Vars.content.each { try { it.load() } catch(_: Throwable){} }
        }

        try {
            val colorsFile = File(assetsDir, "block_colors.png")
            if (colorsFile.exists()) {
                val image = ImageIO.read(colorsFile)
                for (block in Vars.content.blocks()) {
                    if (block.id.toInt() < image.width) {
                        block.mapColor.argb8888(image.getRGB(block.id.toInt(), 0)); block.hasColor = true
                    }
                    if (block is OreBlock) { block.mapColor.set(block.itemDrop.color); block.hasColor = true }
                }
            }
        } catch (_: Exception) {}
    }

    override fun previewSchematic(base64: String): BufferedImage? = synchronized(MindustryProvider.LOCK) {
        val localBatch = AwtBatch(sprites); setupContext(localBatch)
        return try {
            val schem = Schematics.readBase64(base64)
            if (schem.tiles.isEmpty) return null
            val image = BufferedImage(schem.width * 32, schem.height * 32, BufferedImage.TYPE_INT_ARGB)
            val g = image.createGraphics().apply {
                setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR)
                setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_OFF)
            }
            localBatch.g = g; localBatch.image = image
            val plans = Seq<mindustry.entities.units.BuildPlan>(schem.tiles.size)
            for (tile in schem.tiles) {
                plans.add(mindustry.entities.units.BuildPlan(tile.x.toInt(), tile.y.toInt(), tile.rotation.toInt(), tile.block, tile.config).apply { worldContext = false; animScale = 1f })
            }
            for (i in 0 until plans.size) {
                val plan = plans.get(i)
                Draw.reset(); Draw.scl = 0.25f
                plan.block.drawPlanRegion(plan, plans)
            }
            for (i in 0 until plans.size) {
                val plan = plans.get(i)
                Draw.reset(); Draw.scl = 0.25f
                plan.block.drawPlanConfigTop(plan, plans)
            }
            g.dispose(); image
        } catch (e: Exception) { logger.error("Error rendering schematic", e); null }
    }

    private fun setupContext(batch: Batch) {
        Core.batch = batch
        Core.atlas = atlas

        var colorsImage: BufferedImage? = null
        val file = assetsDir?.resolve("block_colors.png") ?: File("assets/beta/block_colors.png")

        try {
            if (file.exists()) {
                colorsImage = ImageIO.read(file)
            }
        } catch (e: Exception) {
            logger.error("Failed to load block_colors.png", e)
        }

        Vars.content.blocks().each { block ->
            if (block !is OreBlock && colorsImage != null && block.id.toInt() < colorsImage.width) {
                block.mapColor.argb8888(colorsImage.getRGB(block.id.toInt(), 0))
            }
        }
    }

    override fun previewMap(file: File): BufferedImage? = synchronized(MindustryProvider.LOCK) {
        setupContext(localBatch)

        return try {
            val ifs = InflaterInputStream(file.inputStream())
            val counter = CounterInputStream(ifs)
            val stream = DataInputStream(counter)

            SaveIO.readHeader(stream); val version = stream.readInt()
            val ver = SaveIO.getSaveWriter(version) ?: return null

            var width = 0
            var height = 0

            val regionMethod = ver::class.java.methods.find { it.name == "region" || it.name == "readRegion" }
            fun readReg(name: String, runner: IORunner<DataInput>) {
                regionMethod?.invoke(ver, name, stream, counter, runner)
            }

            readReg("meta") { inStream ->
                val meta = ver.readStringMap(inStream)
                width = meta.getInt("width")
                height = meta.getInt("height")
            }

            if (width <= 0 || height <= 0) {
                logger.error("Invalid map dimensions: {}x{}", width, height)
                return null
            }

            val floors = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
            val walls = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)

            readReg("content") { inStream ->
                ver.readContentHeader(inStream)
            }

            if (version >= 11) {
                readReg("patches") { inStream ->
                    try {
                        ver::class.java.getMethod("skipContentPatches", DataInput::class.java).invoke(ver, inStream)
                    } catch (_: NoSuchMethodException) {
                        // Not a beta version, skip
                    }
                }
            }

            val floorIds = ShortArray(width * height); val overlays = BooleanArray(width * height)
            val tile = object : CachedTile() {
                override fun setBlock(type: Block) {
                    super.setBlock(type)
                    val c = MapIO.colorFor(block(), Blocks.air, Blocks.air, team())
                    if (c != 255 && c != 0) {
                        walls.setRGB(x.toInt(), floors.height - 1 - y.toInt(), conv(c))
                    }
                }
            }

            readReg("map") { inStream ->
                ver.readMap(inStream, object : WorldContext {
                    override fun resize(w: Int, h: Int) {}
                    override fun isGenerating(): Boolean = false
                    override fun begin() {
                        Vars.world.isGenerating = true
                    }

                    override fun end() {
                        Vars.world.isGenerating = false
                    }

                    override fun onReadBuilding() {
                        if (tile.build != null) {
                            val c = tile.build.team.color.argb8888()
                            val size = tile.block().size
                            val offset = -(size - 1) / 2
                            for (dx in 0 until size) {
                                for (dy in 0 until size) {
                                    val drawx = tile.x + dx + offset
                                    val drawy = tile.y + dy + offset
                                    if (drawx in 0 until width && drawy in 0 until height) {
                                        walls.setRGB(drawx, floors.height - 1 - drawy, c)
                                    }
                                }
                            }
                        }
                    }

                    override fun tile(index: Int): Tile {
                        tile.x = (index % width).toShort()
                        tile.y = (index / width).toShort()
                        return tile
                    }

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

            val fgraphics = floors.createGraphics()
            fgraphics.drawImage(walls, 0, 0, null)
            fgraphics.dispose()
            floors
        } catch (e: Exception) {
            logger.error("Error rendering map", e)
            null
        }
    }

    private fun conv(rgba: Int): Int {
        val r = (rgba ushr 24) and 0xff; val g = (rgba ushr 16) and 0xff; val b = (rgba ushr 8) and 0xff; val a = rgba and 0xff
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }
}