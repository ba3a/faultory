package com.faultory.core.audio

import com.faultory.core.TestAssets
import com.faultory.core.assets.AssetPaths
import com.faultory.core.config.FaultoryJson
import com.faultory.core.encounters.EventCounters
import com.faultory.core.encounters.MachineUpdateStartedEvent
import com.faultory.core.encounters.VisitorEnteredEvent
import com.faultory.core.graphics.SpriteAction
import com.faultory.core.shop.TileCoordinate
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.isRegularFile
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.io.path.relativeTo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SoundCatalogAssetTest {
    private val catalog = FaultoryJson.instance.decodeFromString<SoundCatalog>(
        TestAssets.root.resolve(AssetPaths.soundCatalog).readText()
    )
    private val soundIds = catalog.sounds.map { it.id }
    private val loopIds = catalog.loops.map { it.id }

    @Test
    fun `everything that makes a sound names one that exists`() {
        assertEquals(soundIds.distinct(), soundIds)
        assertEquals(loopIds.distinct(), loopIds)
        val cued = catalog.actionCues.map { it.sound }
        val usedSounds = catalog.eventSounds.map { it.sound } + catalog.interfaceSounds.map { it.sound } + cued
        val usedLoops = catalog.actionLoops.map { it.loop } + listOfNotNull(catalog.beltLoop, catalog.roomLoop)
        assertEquals(soundIds.toSet(), usedSounds.toSet())
        assertEquals(loopIds.toSet(), usedLoops.toSet())
        assertEquals(InterfaceSound.entries, catalog.interfaceSounds.map { it.moment })
    }

    @Test
    fun `events and actions are ones the game has`() {
        val actions = SpriteAction.entries.map { it.id }
        catalog.eventSounds.map { it.counterName }.forEach { assertTrue(EventCounters.find(it) != null, it) }
        val sounding = catalog.actionCues.map { it.action } + catalog.actionLoops.map { it.action }
        sounding.forEach { assertTrue(it in actions, it) }
        catalog.actionCues.forEach { cue -> assertTrue(cue.moments.all { it.phase in 0f..<1f }, cue.action) }
    }

    @Test
    fun `each kind of visitor can have a sound of its own`() {
        fun arrivalOf(kindId: String) =
            catalog.soundOf(VisitorEnteredEvent("visitor-1", kindId, TileCoordinate(0, 0), levelId = "test"))

        assertEquals("cat_arrival", arrivalOf("cat"))
        assertEquals("arrival", arrivalOf("party-friend"))
        assertEquals("inspector_arrival", arrivalOf("safety-inspector"))
        assertEquals("agent_arrival", arrivalOf("agent"))
        assertEquals("protester_arrival", arrivalOf("protester"))
    }

    @Test
    fun `an update has a sound of its own`() {
        val event = MachineUpdateStartedEvent("machine-1", "wave", TileCoordinate(0, 0), levelId = "test")

        assertEquals("machine_update", catalog.soundOf(event))
    }

    @Test
    fun `every shipped file is used and there is no file missing`() {
        val shipped = Files.walk(TestAssets.root.resolve("audio")).use { files ->
            files.filter { it.isRegularFile() }
                .map { it.relativeTo(TestAssets.root).invariantSeparatorsPathString }
                .toList()
        }
        assertEquals(files().toSortedSet(), shipped.toSortedSet())
    }

    /** LibGDX pans only mono, and says nothing about a stereo file that stays in the middle. */
    @Test
    fun `a sound with a place on the floor is mono`() {
        val placed = catalog.sounds.filter { it.layer != SoundLayer.INTERFACE }.flatMap { it.files } +
            catalog.loops.filter { it.id != catalog.roomLoop }.map { it.file }
        placed.forEach { assertEquals(1, channelsOf(TestAssets.root.resolve(it)), it) }
    }

    /** The repository is public and its footage is published, so every file needs a known licence. */
    @Test
    fun `every file is listed with its source`() {
        val licences = TestAssets.root.resolveSibling("THIRD_PARTY_LICENSES.md")
        assertTrue(licences.exists())
        val text = licences.readText()
        files().forEach { file ->
            val family = file.substringAfterLast('/').removeSuffix(".ogg").replace(Regex("_\\d+$"), "")
            assertTrue("`$family`" in text, "$file is not in THIRD_PARTY_LICENSES.md")
        }
    }

    private fun files(): List<String> =
        catalog.sounds.flatMap { it.files } + catalog.loops.map { it.file } + listOfNotNull(catalog.music?.file)

    /** The channel count follows the 7-byte packet mark and the 4-byte version of a Vorbis header. */
    private fun channelsOf(file: Path): Int {
        val bytes = file.readBytes()
        val mark = String(bytes, Charsets.ISO_8859_1).indexOf("\u0001vorbis")
        return bytes[mark + 11].toInt()
    }
}
