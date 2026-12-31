package com.faultory.core.shop

import com.faultory.core.content.MachineRecipe
import com.faultory.core.content.MachineShapeTile
import com.faultory.core.content.MachineSlotSpec
import com.faultory.core.content.MachineSlotType
import com.faultory.core.content.MachineSpec
import com.faultory.core.content.MachineType
import com.faultory.core.content.Manuality
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * What may stand near a door. The shop is a room of 5 x 5 with its door in the middle of the west
 * wall and a belt along the east wall, so a wall of machines on one column seals the door off.
 */
class ShopFloorDoorTest {
    private val box = machine("box")
    private val bar = machine("bar", shape = listOf(MachineShapeTile(0, 0), MachineShapeTile(1, 0)))
    private val tower = machine(
        "tower",
        shape = listOf(MachineShapeTile(0, 0), MachineShapeTile(0, 1))
    )
    private val lathe = machine("lathe").copy(
        manuality = Manuality.HUMAN_OPERATED,
        slots = listOf(MachineSlotSpec(x = 0, y = 0, side = Orientation.WEST, type = MachineSlotType.OPERATOR))
    )

    private fun machine(id: String, shape: List<MachineShapeTile> = listOf(MachineShapeTile(0, 0))) = MachineSpec(
        id = id,
        level = 1,
        type = MachineType.PRODUCER,
        manuality = Manuality.AUTOMATIC,
        skin = id,
        shape = shape,
        installCost = 0,
        operationDurationSeconds = 1f,
        recipe = MachineRecipe(inputs = emptyList(), outputProductId = "wheel", durationSeconds = 1f)
    )

    private fun floor(
        vararg placements: PlacedShopObject,
        doors: List<ShopDoor> = listOf(ShopDoor("west", door, Orientation.WEST)),
        belts: List<ConveyorBelt> = listOf(belt)
    ) = ShopFloor(
        blueprint = ShopBlueprint(
            id = "door-test",
            qualityThresholdPercent = 65f,
            shiftLengthSeconds = 60f,
            floor = TileRect(0, 0, 5, 5),
            conveyorBelts = belts,
            doors = doors
        ),
        machineSpecsById = listOf(box, bar, tower, lathe).associateBy { it.id },
        snapshot = ShopFloorSnapshot(placements.toList()),
        availableUpgradeIds = listOf("tower")
    )

    private fun box(x: Int, y: Int, catalogId: String = "box") =
        PlacedShopObject.Machine("$catalogId-$x$y", catalogId, TileCoordinate(x, y), Orientation.NORTH)

    private fun wallWithGapAt(vararg gaps: Int) = (0..4).filter { it !in gaps }.map { box(1, it) }.toTypedArray()

    @Test
    fun `nothing stands on a door`() {
        val floor = floor()

        assertFalse(floor.canPlaceObject(box(0, 2)))
        assertFalse(floor.canPlaceObject(PlacedShopObject.Worker("worker-1", "anyone", door)))
        assertTrue(floor.canPlaceObject(box(0, 1)))
    }

    @Test
    fun `nobody works on a door`() {
        assertFalse(floor().canPlaceObject(box(1, 2, "lathe")), "its operator would stand on the door")
        assertTrue(floor().canPlaceObject(box(2, 2, "lathe")))

        val beltAtDoor = ConveyorBelt("at-door", listOf(TileCoordinate(1, 0), TileCoordinate(1, 4)))
        assertFalse(floor(belts = listOf(beltAtDoor)).isQaPostSite(door))
    }

    @Test
    fun `the last gap to the belt stays open`() {
        val floor = floor(*wallWithGapAt(1, 4))

        assertTrue(floor.placeObject(box(1, 4)))
        assertFalse(floor.placeObject(box(1, 1)))
        assertFalse(floor.canPlaceObject(box(0, 1)), "the door then has no neighbour that leads to the gap")
        assertTrue(floor.canPlaceObject(box(2, 0)))
    }

    @Test
    fun `a sold machine opens its gap again`() {
        val floor = floor(*wallWithGapAt(1))
        assertFalse(floor.canPlaceObject(box(1, 1)))

        floor.sell("box-14", isShiftStarted = false)

        assertTrue(floor.canPlaceObject(box(1, 1)))
    }

    @Test
    fun `people do not count as walls`() {
        val people = (0..4).filter { it != 1 }.map {
            PlacedShopObject.Worker("worker-$it", "anyone", TileCoordinate(1, it))
        }

        assertTrue(floor(*people.toTypedArray()).canPlaceObject(box(1, 1)))
    }

    @Test
    fun `a machine does not turn into the last gap`() {
        // Lying on the door's row it leaves (1, 1) free. One quarter turn covers that, the other an occupied tile.
        val pieces = arrayOf<PlacedShopObject>(box(1, 0), box(1, 3), box(1, 4), box(1, 2, "bar"))
        val turns = listOf(Orientation.EAST, Orientation.WEST)

        assertEquals(1, turns.count { floor(*pieces, doors = emptyList()).rotateMachine("bar-12", it) })

        val floor = floor(*pieces)
        assertTrue(turns.none { floor.rotateMachine("bar-12", it) })
        assertFalse(floor.rotateMachine("bar-12", Orientation.SOUTH), "it would cover the door")
        assertEquals(Orientation.NORTH, floor.findObjectById("bar-12")?.orientation)
    }

    @Test
    fun `an upgrade does not grow into the last gap`() {
        val walled = floor(*wallWithGapAt(4), box(3, 4))
        assertFalse(walled.tryUpgradeObject("box-13", "tower", cost = 0))
        assertTrue(walled.tryUpgradeObject("box-34", "tower", cost = 0).not(), "it would leave the floor")

        val open = floor(box(1, 2), box(1, 3))
        assertTrue(open.tryUpgradeObject("box-13", "tower", cost = 0))
    }

    @Test
    fun `a shop without doors, or with one that never had a way, takes any machine`() {
        val wall = wallWithGapAt(1)

        assertTrue(floor(*wall, doors = emptyList()).canPlaceObject(box(1, 1)))
        assertTrue(floor(*wall, belts = emptyList()).canPlaceObject(box(1, 1)))
    }

    private companion object {
        val door = TileCoordinate(0, 2)
        val belt = ConveyorBelt("belt", listOf(TileCoordinate(4, 0), TileCoordinate(4, 4)))
    }
}
