package com.faultory.core.graphics

import com.faultory.core.shop.ActiveInteraction
import com.faultory.core.shop.BeltRidePhase
import com.faultory.core.shop.InteractionRole
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.UnitPhase
import com.faultory.core.shop.WorkerAnimationState
import kotlin.test.Test
import kotlin.test.assertEquals

class WorkerActionResolverTest {
    @Test
    fun `action is walk while worker is moving along a path`() {
        assertEquals(
            SpriteAction.WALK.id,
            WorkerActionResolver.actionFor(
                worker(
                    movementPath = listOf(TileCoordinate(6, 5)),
                    movementProgress = 0.4f
                ),
                WorkerAnimationState()
            )
        )
    }

    @Test
    fun `action is idle when worker has no remaining movement`() {
        assertEquals(
            SpriteAction.IDLE.id,
            WorkerActionResolver.actionFor(
                worker(
                    movementPath = listOf(TileCoordinate(6, 5)),
                    movementProgress = 1f
                ),
                WorkerAnimationState()
            )
        )
    }

    @Test
    fun `orientation follows the vector toward the next path tile`() {
        assertEquals(
            Orientation.EAST,
            WorkerActionResolver.orientationFor(
                worker(
                    orientation = Orientation.SOUTH,
                    movementPath = listOf(TileCoordinate(6, 5))
                ),
                WorkerAnimationState()
            )
        )
    }

    @Test
    fun `orientation falls back to placed orientation when path is empty`() {
        assertEquals(
            Orientation.WEST,
            WorkerActionResolver.orientationFor(
                worker(
                    orientation = Orientation.WEST,
                    movementPath = emptyList()
                ),
                WorkerAnimationState()
            )
        )
    }

    private fun worker(
        orientation: Orientation = Orientation.SOUTH,
        movementPath: List<TileCoordinate>,
        movementProgress: Float = 0f
    ): PlacedShopObject.Worker {
        return PlacedShopObject.Worker(
            id = "worker-1",
            catalogId = "line-inspector",
            position = TileCoordinate(5, 5),
            orientation = orientation,
            movementPath = movementPath,
            movementProgress = movementProgress
        )
    }

    @Test
    fun `a guard closing on a saboteur pursues instead of walking`() {
        val chasing = worker(
            movementPath = listOf(TileCoordinate(6, 5)),
            movementProgress = 0.4f
        ).copy(pursuitTargetWorkerId = "worker-9")

        assertEquals(SpriteAction.PURSUE.id, WorkerActionResolver.actionFor(chasing, WorkerAnimationState()))
    }

    private fun tipsyActionFor(worker: PlacedShopObject.Worker) =
        WorkerActionResolver.actionFor(worker, WorkerAnimationState(), pastime = SpriteAction.DRINK)

    @Test
    fun `a tipsy worker drinks when it stands, and walks when it walks`() {
        val standing = worker(movementPath = emptyList())
        val walking = worker(movementPath = listOf(TileCoordinate(5, 6)))

        assertEquals(SpriteAction.DRINK.id, tipsyActionFor(standing))
        assertEquals(SpriteAction.WALK.id, tipsyActionFor(walking))
        val holding = standing.copy(carriedProductId = "product-1")
        assertEquals(SpriteAction.IDLE.id, tipsyActionFor(holding))
    }

    @Test
    fun `a worker carrying a product while moving plays carry`() {
        val carrier = worker(
            movementPath = listOf(TileCoordinate(6, 5)),
            movementProgress = 0.4f
        ).copy(carriedProductId = "product-1")

        assertEquals(SpriteAction.CARRY.id, WorkerActionResolver.actionFor(carrier, WorkerAnimationState()))
    }

    @Test
    fun `a worker standing still with a product is idle`() {
        val holder = worker(movementPath = emptyList()).copy(carriedProductId = "product-1")

        assertEquals(SpriteAction.IDLE.id, WorkerActionResolver.actionFor(holder, WorkerAnimationState()))
    }

    @Test
    fun `a guard standing still mid-chase is idle rather than pursuing`() {
        // Pursuit is alert locomotion; a stationary run pose would read as a glitch.
        val replanning = worker(movementPath = emptyList()).copy(pursuitTargetWorkerId = "worker-9")

        assertEquals(SpriteAction.IDLE.id, WorkerActionResolver.actionFor(replanning, WorkerAnimationState()))
    }

    @Test
    fun `riding a belt outranks pursuit`() {
        val ridingWhileChasing = worker(
            movementPath = listOf(TileCoordinate(6, 5)),
            movementProgress = 0.4f
        ).copy(pursuitTargetWorkerId = "worker-9")
        val animation = WorkerAnimationState(beltRidePhase = BeltRidePhase.RIDING)

        assertEquals(SpriteAction.BELT_RIDE.id, WorkerActionResolver.actionFor(ridingWhileChasing, animation))
    }

    @Test
    fun `each unit phase plays its own pose`() {
        assertEquals(SpriteAction.FALL.id, actionFor(UnitPhase.FALLING))
        assertEquals(SpriteAction.LIE.id, actionFor(UnitPhase.LYING))
        assertEquals(SpriteAction.STAND_UP.id, actionFor(UnitPhase.STANDING))
        assertEquals(SpriteAction.DESTROY.id, actionFor(UnitPhase.DESTROYING_PRODUCT))
    }

    @Test
    fun `a unit phase outranks walking, belt riding and an interaction`() {
        // Slipping is involuntary: nothing the worker was doing beforehand still describes it.
        val slipped = worker(
            movementPath = listOf(TileCoordinate(6, 5)),
            movementProgress = 0.4f
        )
        val slippedAnimation = WorkerAnimationState(
            beltRidePhase = BeltRidePhase.RIDING,
            unitPhase = UnitPhase.FALLING,
            interaction = interaction(InteractionRole.INITIATOR)
        )

        assertEquals(
            SpriteAction.FALL.id,
            WorkerActionResolver.actionFor(slipped, slippedAnimation, catalogLookup = ::definitionFor)
        )
    }

    private fun actionFor(phase: UnitPhase): String =
        WorkerActionResolver.actionFor(worker(movementPath = emptyList()), WorkerAnimationState(unitPhase = phase))

    @Test
    fun `an interaction outranks walking and belt riding`() {
        // Both participants stand still for the exchange, so whatever they were doing before is no
        // longer what they are doing.
        val giver = worker(
            movementPath = listOf(TileCoordinate(6, 5)),
            movementProgress = 0.4f
        )
        val giverAnimation = WorkerAnimationState(
            beltRidePhase = BeltRidePhase.RIDING,
            interaction = interaction(InteractionRole.INITIATOR)
        )

        assertEquals(GIVE, WorkerActionResolver.actionFor(giver, giverAnimation, catalogLookup = ::definitionFor))
    }

    @Test
    fun `each role plays its own half of the exchange`() {
        val giver = worker(movementPath = emptyList())
        val taker = worker(movementPath = emptyList())
        val giverAnimation = WorkerAnimationState(interaction = interaction(InteractionRole.INITIATOR))
        val takerAnimation = WorkerAnimationState(interaction = interaction(InteractionRole.RECIPIENT))

        assertEquals(GIVE, WorkerActionResolver.actionFor(giver, giverAnimation, catalogLookup = ::definitionFor))
        assertEquals(TAKE, WorkerActionResolver.actionFor(taker, takerAnimation, catalogLookup = ::definitionFor))
    }

    @Test
    fun `an unauthored interaction falls through to the ordinary states`() {
        // A missing catalog entry must never strand a worker in a pose that does not exist.
        val walking = worker(
            movementPath = listOf(TileCoordinate(6, 5)),
            movementProgress = 0.4f
        )
        val walkingAnimation = WorkerAnimationState(interaction = interaction(InteractionRole.INITIATOR))

        assertEquals(SpriteAction.WALK.id, WorkerActionResolver.actionFor(walking, walkingAnimation) { null })
    }

    @Test
    fun `an interacting worker keeps the facing it was turned to`() {
        val facing = worker(
            movementPath = listOf(TileCoordinate(6, 5)),
            movementProgress = 0.4f
        ).copy(orientation = Orientation.WEST)
        val facingAnimation = WorkerAnimationState(interaction = interaction(InteractionRole.RECIPIENT))

        assertEquals(Orientation.WEST, WorkerActionResolver.orientationFor(facing, facingAnimation))
    }

    private fun interaction(role: InteractionRole): ActiveInteraction = ActiveInteraction(
        definitionId = InteractionIds.HAND_OFF,
        partnerObjectId = "worker-2",
        role = role,
        durationSeconds = 1f,
        transferSeconds = 0.5f
    )

    private fun definitionFor(id: String): InteractionDefinition? =
        if (id == InteractionIds.HAND_OFF) {
            InteractionDefinition(
                id = id,
                initiatorAction = GIVE,
                recipientAction = TAKE,
                durationSeconds = 1f
            )
        } else {
            null
        }

    private companion object {
        const val GIVE = "hand_off_give"
        const val TAKE = "hand_off_take"
    }
}
