package message.beta

import arc.Core
import arc.graphics.Color
import arc.graphics.g2d.Batch
import arc.graphics.g2d.TextureAtlas
import arc.graphics.g2d.TextureAtlas.AtlasRegion
import arc.graphics.g2d.TextureRegion
import arc.util.io.CounterInputStream
import message.api.MindustryProvider
import mindustry.Vars
import mindustry.content.Blocks
import mindustry.core.GameState
import mindustry.core.World
import mindustry.game.Team
import mindustry.io.MapIO
import mindustry.io.SaveIO
import mindustry.io.SaveFileReader.IORunner
import mindustry.world.Block
import mindustry.world.CachedTile
import mindustry.world.Tile
import mindustry.world.WorldContext
import org.slf4j.LoggerFactory
import java.awt.image.BufferedImage
import java.io.DataInput
import java.io.DataInputStream
import java.io.File
import java.util.zip.InflaterInputStream
import javax.imageio.ImageIO

import mindustry.world.blocks.environment.OreBlock

/**
 * It may be weird or overdone sometimes, but hey, it works at least.
 * @author stabu_
 */
class BetaProvider(val assetsDir: File? = null) : MindustryProvider {
    override val version: String = "Beta"
    
    private val sprites = mutableMapOf<String, BufferedImage>()
    private val localBatch = AwtBatch(sprites)
    private val tmpColor = Color()
    private val atlas = BetaAtlas(this)
    
    private val logger = LoggerFactory.getLogger(BetaProvider::class.java)

    init {
        if (Vars.content == null || Vars.content.blocks().isEmpty) {
            Vars.headless = true
            Vars.content = mindustry.core.ContentLoader()
            Vars.state = GameState()
            Vars.world = World()
            
            Vars.content.createBaseContent()
            Vars.content.load()
            Vars.content.init()
        }
        
        if (assetsDir != null) {
            loadAssets(assetsDir)
        }
    }

    fun loadAssets(dir: File) {
        dir.walkTopDown().filter { it.isFile && it.extension == "png" }.forEach {
            try {
                sprites[it.nameWithoutExtension] = ImageIO.read(it)
            } catch (_: Exception) {}
        }
        logger.info("Loaded {} sprites for Beta.", sprites.size)
        if (!sprites.containsKey("white")) {
            val white = BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB)
            white.setRGB(0, 0, -1)
            sprites["white"] = white
            sprites["whiteui"] = white
        }
    }

    fun find(name: String): AtlasRegion {
        val sprite = sprites[name] ?: sprites["$name-0"] ?: sprites["$name-default"] ?: sprites["$name-base"]
        return if (sprite != null) {
            AtlasRegion(MockTexture(name, sprite.width, sprite.height), 0, 0, sprite.width, sprite.height).apply { this.name = name }
        } else {
            AtlasRegion(MockTexture("error", 32, 32), 0, 0, 32, 32).apply { this.name = "error" }
        }
    }

    override fun previewSchematic(base64: String): BufferedImage? {
        return null
    }

    private fun setupContext(batch: Batch) {
        Core.batch = batch
        Core.atlas = atlas
        
        var colorsImage: BufferedImage? = null
        val file = assetsDir?.resolve("block_colors.png") ?: File("assets/beta/block_colors.png")
        
        try {
            if (file.exists()) {
                colorsImage = ImageIO.read(file)
                logger.info("Loading colors from {}", file.absolutePath)
            } else {
                logger.warn("block_colors.png not found at {}", file.absolutePath)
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

            if (version >= 11) {
                readReg("patches") { inStream ->
                    ver.skipContentPatches(inStream)
                }
            }

            val floorIds = ShortArray(width * height)
            val overlays = BooleanArray(width * height)
            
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

                        floorIds[x + y * width] = floorID.toShort()
                        overlays[x + y * width] = overlayID != 0
                        return tile
                    }

                    override fun onReadTileData() {
                        val block = tile.block()
                        val floor = Vars.content.block(floorIds[tile.x + tile.y * width].toInt())

                        if (!block.synthetic() && block != Blocks.air) {
                            val color = block.minimapColor(tile)
                            if (color != 0) {
                                walls.setRGB(tile.x.toInt(), floors.height - 1 - tile.y.toInt(), conv(color))
                            }
                        } else if (!overlays[tile.x + tile.y * width] && block == Blocks.air) {
                            val color = floor.minimapColor(tile)
                            if (color != 0) {
                                floors.setRGB(tile.x.toInt(), floors.height - 1 - tile.y.toInt(), conv(color))
                            }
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

    
    private fun conv(rgba: Int): Int = tmpColor.set(rgba).argb8888()
}

class BetaAtlas(val provider: BetaProvider) : TextureAtlas() {
    override fun find(name: String): AtlasRegion = provider.find(name)
    override fun find(name: String, def: TextureRegion): TextureRegion {
        val reg = find(name)
        return if (reg.name == "error") def else reg
    }
}
