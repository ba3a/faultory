package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.math.Rectangle
import com.faultory.core.TestAssets
import com.faultory.core.config.GameConfig
import com.faultory.core.content.FileSystemContentSource
import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.Manuality
import com.faultory.core.content.PurchaseOffer
import com.faultory.core.content.counterItem
import com.faultory.core.encounters.EvaluationContext
import com.faultory.core.i18n.LocaleManager
import com.faultory.core.i18n.SupportedLocale
import com.faultory.core.i18n.useShippedTexts
import com.faultory.core.save.EncounterProgress
import com.faultory.core.save.InMemorySaveRepository
import com.faultory.core.screens.worldview.ChromeElement
import com.faultory.core.shop.PlacedShopObjectKind
import kotlin.math.ceil
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ItemCardTest {
    private val content = FileSystemContentSource(TestAssets.root).load()
    private val lookup = CatalogLookup(content.shopCatalog)

    @BeforeTest
    fun useShippedText() {
        useShippedTexts()
    }

    @Test
    fun `a worker card shows the price, the stats of each role and the flavour`() {
        val texts = linesFor("wheel-works", worker("target-intern")).map { it.text }

        assertEquals("Intern", texts.first())
        assertTrue("\$120" in texts, "$texts")
        assertTrue("Walks 1.9 tiles/s" in texts, "$texts")
        assertTrue("Makes defects at 30% of the machine's rate" in texts, "$texts")
        assertTrue("Sabotages 25% of products" in texts, "$texts")
        assertTrue("Finds 55% of faults" in texts, "$texts")
        assertTrue("Has a diploma. Has not yet found the door to the canteen." in texts, "$texts")
    }

    @Test
    fun `a machine card shows its recipe or its inspection values`() {
        val station = linesFor("servo-rush", machine("servo-station")).map { it.text }
        assertTrue("Recipe: Spring + Gear -> Servo" in station, "$station")
        assertTrue("Time per product: 1.5 s" in station, "$station")

        val gate = linesFor("wheel-works", machine("camera-gate")).map { it.text }
        assertTrue("Inspection: 0.35 s" in gate, "$gate")
        assertTrue("Finds 86% of faults" in gate, "$gate")
    }

    @Test
    fun `a counter item card shows its reach, and its guard if it needs one`() {
        val desk = counterItem("desk").copy(manuality = Manuality.HUMAN_OPERATED)
        val catalog = CatalogLookup(content.shopCatalog.copy(machines = listOf(counterItem("box"), desk)))
        fun texts(id: String) =
            ItemCardContent(catalog, level("wheel-works"), context()).linesFor(machine(id)).map { it.text }

        assertTrue("Works within 3 tiles" in texts("box"), "${texts("box")}")
        assertTrue("Needs a guard to watch it" !in texts("box"))
        assertTrue("Needs a guard to watch it" in texts("desk"), "${texts("desk")}")
    }

    @Test
    fun `the cards of the party items show how far they work and what they do`() {
        val table = linesFor("office-party", machine("snack-table")).map { it.text }
        assertTrue("Draws friends from 15 tiles away" in table, "$table")
        assertTrue("Drinks reach workers within 2 tiles" in table, "$table")

        val coffee = linesFor("office-party", machine("coffee-machine")).map { it.text }
        assertTrue("Works within 3 tiles" in coffee, "$coffee")
        assertTrue("Sobers workers up in 5 s" in coffee, "$coffee")
    }

    @Test
    fun `the card of the cardboard box shows how far it works and for how long`() {
        val box = linesFor("cat-visit", machine("cardboard-box")).map { it.text }
        assertTrue("Draws one cat from 12 tiles away" in box, "$box")
        assertTrue("Keeps the cat for 60 s" in box, "$box")
    }

    @Test
    fun `the card of the leaky barrel shows what it wets and how often it is written up`() {
        val barrel = linesFor("safety-audit", machine("leaky-barrel")).map { it.text }
        assertTrue("Wets the floor 1 tile around it" in barrel, "$barrel")
        assertTrue("Written up 3 times a visit, every 10 s" in barrel, "$barrel")
    }

    @Test
    fun `the card of the paperwork desk shows whom it stops and that it needs a guard`() {
        val desk = linesFor("agent-visit", machine("paperwork-desk")).map { it.text }
        assertTrue("Stops agents within 4 tiles" in desk, "$desk")
        assertTrue("Keeps each agent for 15 s, once" in desk, "$desk")
        assertTrue("Needs a guard to watch it" in desk, "$desk")
    }

    @Test
    fun `the upgrade tree marks what this level does not offer and what is locked`() {
        val elsewhere = linesFor("wheel-works", worker("anywork-1")).filter { it.style == ItemCardStyle.DIMMED }
        assertEquals(
            listOf("Uncle Bob  \$50 (not on this level)" to 1, "Veteran Hank  \$40 (not on this level)" to 2),
            elsewhere.map { it.text to it.indent }
        )

        val here = linesFor("gear-hall", worker("anywork-1"))
        assertTrue(ItemCardLine("Uncle Bob  \$50", ItemCardStyle.BODY, 1) in here, "$here")
        assertTrue(ItemCardLine("Veteran Hank  \$40 (locked)", ItemCardStyle.DIMMED, 2) in here, "$here")
    }

    @Test
    fun `every card of every level lies fully on screen above the bank`() {
        for (locale in SupportedLocale.all) {
            LocaleManager.setLocale(locale)
            content.levelCatalog.levels.forEach(::assertCardsFit)
        }
    }

    @Test
    fun `a hidden card neither opens nor pins`() {
        val panel = BankPanel(lookup)
        val overlay = ItemCardOverlay(panel, { it != ChromeElement.ITEM_CARD }, { emptyList() }, { _, _ -> 0f })

        assertEquals(false, overlay.pin(worker("anywork-1")))
        assertNull(overlay.offer)
    }

    private fun assertCardsFit(level: LevelDefinition) {
        val width = GameConfig.virtualWidth
        val anchors = listOf(Rectangle(0f, 14f, 120f, 108f), Rectangle(width - 120f, 14f, 120f, 108f))
        val screen = Rectangle(0f, GameConfig.bankHeight, width, GameConfig.virtualHeight - GameConfig.bankHeight)
        val offers = level.availableWorkerIds.map(::worker) + level.availableMachineIds.map(::machine)
        val cards = offers.flatMap { offer -> anchors.map { offer to it } }
        for ((offer, anchor) in cards) {
            val layout = ItemCardLayout.of(linesFor(level.id, offer), anchor, ::roughTextHeight)
            assertTrue(screen.contains(layout.box), "${level.id} ${offer.catalogId} ${layout.box}")
            layout.rows.forEach { assertTrue(layout.box.contains(it.x, it.top), "${it.line}") }
        }
    }

    private fun linesFor(levelId: String, offer: PurchaseOffer): List<ItemCardLine> =
        ItemCardContent(lookup, level(levelId), context()).linesFor(offer)

    private fun level(id: String): LevelDefinition = content.levelCatalog.levels.first { it.id == id }

    private fun context() = EvaluationContext(InMemorySaveRepository(), EncounterProgress(), content.conditionLibrary)

    private fun worker(id: String) = PurchaseOffer(PlacedShopObjectKind.WORKER, id)

    private fun machine(id: String) = PurchaseOffer(PlacedShopObjectKind.MACHINE, id)

    /** The game's 16 px mono font: about 10 px a character and 20 px a line. */
    private fun roughTextHeight(text: String, width: Float): Float = ceil(text.length * 10f / width) * 20f
}
