package message.stable

import arc.Core
import arc.graphics.*
import arc.graphics.g2d.*
import arc.mock.*
import arc.struct.*
import arc.util.io.*
import message.api.MindustryProvider
import mindustry.Vars
import mindustry.content.Blocks
import mindustry.core.ContentLoader
import mindustry.core.GameState
import mindustry.core.World
import mindustry.world.Tile
import mindustry.entities.units.BuildPlan
import mindustry.game.Schematics
import mindustry.game.Team
import mindustry.io.MapIO
import mindustry.io.SaveIO
import mindustry.io.SaveFileReader.IORunner
import mindustry.world.WorldContext
import mindustry.world.Block
import mindustry.world.CachedTile
import mindustry.world.blocks.environment.OreBlock
import mindustry.ctype.UnlockableContent
import org.slf4j.LoggerFactory
import java.awt.image.BufferedImage
import java.io.DataInput
import java.io.DataInputStream
import java.io.File
import java.util.zip.InflaterInputStream
import javax.imageio.ImageIO
import java.awt.RenderingHints

/**
 * It may not be reasonable to split logic into stable and beta, and to have implementations that are that different from each other. But what there is, there is.
 * @author stabu_
 */
class StableProvider(assetsDir: File? = null) : MindustryProvider {
    override val version = "v146"
    private val sprites = mutableMapOf<String, BufferedImage>()
    private val batch = AwtBatch(sprites)
    private val tmpColor = Color()
    
    private val atlas: TextureAtlas
    private val content: ContentLoader
    private val state: GameState
    private val world: World
    
    private val logger = LoggerFactory.getLogger(StableProvider::class.java)

    init {
        Core.gl = MockGL20()
        Core.gl20 = Core.gl
        Core.settings = MockSettings()
        Core.graphics = MockGraphics()
        
        Vars.headless = true
        content = ContentLoader()
        Vars.content = content
        content.createBaseContent()
        
        content.each { 
            try { it.init() } catch (_: Throwable) {}
        }
        
        state = GameState()
        Vars.state = state
        world = object : World() {
            override fun tile(x: Int, y: Int): Tile = Tile(x, y)
        }
        Vars.world = world
        
        atlas = object : TextureAtlas() {
            private val regions = ObjectMap<String, AtlasRegion>()
            private val errorReg = AtlasRegion(MockTexture("error", 32, 32), 0, 0, 32, 32).apply { name = "error" }
            
            init {
                error = errorReg
            }

            override fun find(name: String): AtlasRegion {
                var reg = regions.get(name)
                if (reg != null && reg != errorReg) return reg
                
                val names = listOf(name, "$name-0", "$name-default", "$name-base")
                for (n in names) {
                    val pix = sprites[n]
                    if (pix != null) {
                        reg = AtlasRegion(MockTexture(n, pix.width, pix.height), 0, 0, pix.width, pix.height).apply { this.name = n }
                        regions.put(name, reg)
                        return reg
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
            override fun find(name: String, def: TextureRegion): TextureRegion {
                val r = find(name)
                return if (isFound(r)) r else def
            }
            override fun find(name: String, def: String): AtlasRegion {
                val r = find(name)
                return if (isFound(r)) r else find(def)
            }
        }
        Core.atlas = atlas
        
        Core.batch = batch
        Draw.scl = 0.25f
        Lines.useLegacyLine = true

        if (assetsDir != null) {
            loadAssets(assetsDir)
        }
        
        content.each { c ->
            try { 
                c.load()
            } catch (_: Throwable) {}
        }

        content.each { c ->
            if (c is UnlockableContent) {
                try {
                    c.loadIcon()
                } catch (_: Throwable) {}
            }
        }

        try {
            val colorsFile = if (assetsDir != null) File(assetsDir, "block_colors.png") else File("assets/sprites/block_colors.png")
            if (colorsFile.exists()) {
                val image = ImageIO.read(colorsFile)
                logger.info("Loading colors from {}", colorsFile.absolutePath)
                for (block in content.blocks()) {
                    if (block.id.toInt() < image.width) {
                        block.mapColor.argb8888(image.getRGB(block.id.toInt(), 0))
                        block.hasColor = true
                    }
                    if (block is OreBlock) {
                        block.mapColor.set(block.itemDrop.color)
                        block.hasColor = true
                    }
                }
            } else {
                logger.warn("block_colors.png not found at {}", colorsFile.absolutePath)
            }
        } catch (e: Exception) {
            logger.error("Error loading block colors", e)
        }
    }

    private fun setupContext(localBatch: Batch) {
        Core.atlas = atlas
        Core.batch = localBatch
        Vars.content = content
        Vars.state = state
        Vars.world = world
    }

    fun loadAssets(dir: File) {
        dir.walkTopDown().filter { it.isFile && it.extension == "png" }.forEach {
            sprites[it.nameWithoutExtension] = ImageIO.read(it)
        }
        logger.info("Loaded {} sprites for Stable.", sprites.size)
        if (!sprites.containsKey("white")) {
            val white = BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB)
            white.setRGB(0, 0, -1)
            sprites["white"] = white
            sprites["whiteui"] = white
        }
        if (!sprites.containsKey("error")) {
            val error = BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB)
            val g = error.createGraphics()
            g.color = java.awt.Color.MAGENTA
            g.fillRect(0, 0, 16, 16)
            g.fillRect(16, 16, 16, 16)
            g.color = java.awt.Color.BLACK
            g.fillRect(16, 0, 16, 16)
            g.fillRect(0, 16, 16, 16)
            g.dispose()
            sprites["error"] = error
        }
    }

    override fun previewSchematic(base64: String): BufferedImage? = synchronized(MindustryProvider.LOCK) {
        val localBatch = AwtBatch(sprites)
        setupContext(localBatch)
        
        return try {
            val schem = Schematics.readBase64(base64)
            if (schem.tiles.isEmpty) {
                logger.warn("Schematic is empty after reading (check base64 or content version)")
                return null
            }
            
            val image = BufferedImage(schem.width * 32, schem.height * 32, BufferedImage.TYPE_INT_ARGB)
            val g = image.createGraphics()
            
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR)
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF)

            localBatch.g = g
            localBatch.image = image
            
            val plans = Seq<BuildPlan>()
            schem.tiles.each { 
                plans.add(BuildPlan(it.x.toInt(), it.y.toInt(), it.rotation.toInt(), it.block, it.config).apply {
                    worldContext = false
                    animScale = 1f
                })
            }
            
            plans.forEach { plan ->
                Draw.reset()
                Draw.scl = 0.25f
                plan.block.drawPlanRegion(plan, plans)
            }
            
            plans.forEach { plan ->
                Draw.reset()
                Draw.scl = 0.25f
                plan.block.drawPlanConfigTop(plan, plans)
            }
            
            g.dispose()
            image
        } catch (e: Exception) {
            logger.error("Error rendering schematic", e)
            null
        }
    }

    override fun previewMap(file: File): BufferedImage? = synchronized(MindustryProvider.LOCK) {
        val localBatch = AwtBatch(sprites)
        setupContext(localBatch)
        
        return try {
            val ifs = InflaterInputStream(file.inputStream())
            val counter = CounterInputStream(ifs)
            val stream = DataInputStream(counter)
            
            SaveIO.readHeader(stream)
            val version = stream.readInt()
            val ver = SaveIO.getSaveWriter(version)
            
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
                        if (overlayID != 0) {
                            floors.setRGB(x, floors.height - 1 - y, conv(MapIO.colorFor(Blocks.air, Blocks.air, Vars.content.block(overlayID), Team.derelict)))
                        } else {
                            floors.setRGB(x, floors.height - 1 - y, conv(MapIO.colorFor(Blocks.air, Vars.content.block(floorID), Blocks.air, Team.derelict)))
                        }

                        val wall = Vars.content.block(wallID)
                        if (wall != Blocks.air) {
                            val c = MapIO.colorFor(wall, Blocks.air, Blocks.air, Team.derelict)
                            if (c != 0) {
                                walls.setRGB(x, floors.height - 1 - y, conv(c))
                            }
                        }
                        return tile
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

    private fun conv(rgba: Int): Int = tmpColor.set(rgba).argb8888()
}
