package com.faultory.editor.graphics

import com.faultory.core.graphics.SkinActionCatalog
import com.faultory.core.graphics.SpriteAction
import com.faultory.core.shop.Orientation
import com.faultory.editor.graphics.ase.AseFileBuilder
import com.faultory.editor.graphics.ase.AseFileBuilder.Companion.layer
import com.faultory.editor.graphics.ase.AseFileBuilder.Companion.rgbaCel
import com.faultory.editor.graphics.ase.AseFileBuilder.Companion.tags
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeBytes
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AseFrameStageTest {

    private lateinit var tempRoot: Path
    private lateinit var stage: AseFrameStage
    private val knownActions = SkinActionCatalog.worker

    @BeforeTest
    fun setUp() {
        tempRoot = createTempDirectory("ase-frame-stage-")
        val stagingRoot = Files.createDirectories(tempRoot.resolve("stage"))
        stage = AseFrameStage { stagingRoot }
    }

    @AfterTest
    fun tearDown() {
        tempRoot.toFile().deleteRecursively()
    }

    @Test
    fun `stages every frame as a PNG holding the composited pixels`() {
        val red = 0xFFFF0000.toInt()
        val file = write("walk_north.ase", frames(count = 1) { red })

        val staged = stage.stage(file)

        val image = ImageIO.read(staged.single().toFile())
        assertEquals(2, image.width)
        assertEquals(red, image.getRGB(0, 0))
    }

    @Test
    fun `an untagged file is one cell named after the file, in frame order past nine`() {
        val file = write("walk_north.ase", frames(count = 12) { it })

        val group = FrameBatchPlanner.plan(listOf(file), knownActions, stage).single()

        assertEquals(SpriteAction.WALK.id, group.action)
        assertEquals(Orientation.NORTH, group.orientation)
        val firstPixels = group.files.map { ImageIO.read(it.toFile()).getRGB(0, 0) and 0xFF }
        assertEquals((0 until 12).toList(), firstPixels, "frame 10 must follow frame 9")
    }

    @Test
    fun `each tag becomes its own cell`() {
        val bytes = AseFileBuilder()
            .frame(layer("body"), tags("walk_north" to 0..1, "idle_east" to 2..2), rgbaCel(0, 2, 2, IntArray(4)))
            .frame()
            .frame()
            .build()
        val file = write("worker.ase", bytes)

        val groups = FrameBatchPlanner.plan(listOf(file), knownActions, stage)

        val walk = groups.single { it.action == SpriteAction.WALK.id }
        assertEquals(Orientation.NORTH, walk.orientation)
        assertEquals(2, walk.files.size)
        val idle = groups.single { it.action == SpriteAction.IDLE.id }
        assertEquals(Orientation.EAST, idle.orientation)
        assertEquals(1, idle.files.size)
    }

    @Test
    fun `a dropped folder picks up Aseprite files beside PNGs`() {
        write("walk_north.aseprite", frames(count = 2) { 0 })
        write("readme.txt", byteArrayOf(1))

        val frames = FrameBatchPlanner.orderFrames(listOf(tempRoot.resolve("drop")), stage)

        assertEquals(2, frames.size)
        assertTrue(frames.all { it.fileName.toString().endsWith(".png") })
    }

    /** A 2x2 RGBA file whose frame `n` is filled with `0xFF000000 or fill(n)`. */
    private fun frames(count: Int, fill: (Int) -> Int): ByteArray {
        val builder = AseFileBuilder()
        repeat(count) { index ->
            val pixel = 0xFF000000.toInt() or fill(index)
            val cel = rgbaCel(0, 2, 2, IntArray(4) { pixel })
            if (index == 0) builder.frame(layer("body"), cel) else builder.frame(cel)
        }
        return builder.build()
    }

    private fun write(name: String, bytes: ByteArray): Path {
        val directory = Files.createDirectories(tempRoot.resolve("drop"))
        return directory.resolve(name).also { it.writeBytes(bytes) }
    }
}
