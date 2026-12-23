package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.files.FileHandle
import com.faultory.core.TestAssets
import com.faultory.core.content.FileSystemContentSource
import com.faultory.core.content.PurchaseOffer
import com.faultory.core.headless.HeadlessGame
import com.faultory.core.save.LocalPlayerPreferencesRepository
import com.faultory.core.save.LocalTutorialProgressRepository
import com.faultory.core.shop.PlacedShopObjectKind
import com.faultory.core.shop.PurchaseResult
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.tutorial.TutorialSettings
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class NewBadgeTest {
    @Test
    fun `a card is new until its unit is bought`() {
        val panel = BankPanel(CatalogLookup(FileSystemContentSource(TestAssets.root).load().shopCatalog))
        val joe = PurchaseOffer(PlacedShopObjectKind.WORKER, "anywork-1")
        assertTrue(panel.isNew(joe))

        panel.markUsed("anywork-1")

        assertFalse(panel.isNew(joe))
    }

    @Test
    fun `a purchase is recorded for every level and kept over a restart and a tutorial replay`() {
        val file = Files.createTempDirectory("badges").resolve("tutorial.json").toFile()
        val repository = { LocalTutorialProgressRepository(handleFactory = { FileHandle(file) }) }
        val content = FileSystemContentSource(TestAssets.root).load()
        val game = HeadlessGame(content, tutorialProgressRepository = repository())
        val session = game.openLevel("wheel-works")

        session.buyAndPlace(PlacedShopObjectKind.MACHINE, "wheel-press", TileCoordinate(-1, -1))
        assertEquals(emptySet(), repository().load().usedUnitIds, "a refused purchase uses nothing")
        assertIs<PurchaseResult.Success>(
            session.buyAndPlace(PlacedShopObjectKind.MACHINE, "wheel-press", TileCoordinate(10, 5))
        )
        TutorialSettings(
            LocalPlayerPreferencesRepository(handleFactory = { FileHandle(file.resolveSibling("preferences.json")) }),
            repository()
        ).replayTutorial(content.levelCatalog.levels)

        assertEquals(setOf("wheel-press"), repository().load().usedUnitIds)
    }
}
