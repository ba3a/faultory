package com.faultory.core.shop.systems

import com.faultory.core.encounters.InteractionAbandonedEvent
import com.faultory.core.encounters.InteractionCompletedEvent
import com.faultory.core.encounters.InteractionStartedEvent
import com.faultory.core.encounters.ProductHandedOverEvent
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.graphics.InteractionCatalog
import com.faultory.core.shop.ActiveInteraction
import com.faultory.core.shop.InteractionRole
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ShopProductState

/**
 * Lets another system start a two-actor interaction without depending on [InteractionSystem].
 * [CleanerSystem] asks for this, not the whole system.
 */
internal interface InteractionStarter {
    /**
     * Pairs two objects into an interaction, facing each other and standing still for its duration.
     * Returns false when either side is already busy, so the caller can fall back rather than stack
     * two interactions onto one worker.
     */
    fun begin(
        definitionId: String,
        initiatorId: String,
        recipientId: String,
        payloadProductId: String?
    ): Boolean
}

/** Lets a command that removes an object end its interaction at once, not on the next tick. */
internal interface InteractionCanceller {
    /** Unpairs [objectId] and its partner. A payload not yet transferred stays with the giver. */
    fun cancel(objectId: String)
}

/**
 * Runs in-flight two-actor interactions: ticks both sides, moves the payload at the authored
 * transfer point, and clears the pairing when the clip ends — plus [begin], the entry point other
 * systems use to start one.
 *
 * Interactions used to be instantaneous — a handoff swapped [PlacedShopObject.Worker.carriedProductId]
 * between two workers within a single frame, leaving nothing for the renderer to show. Giving them a
 * duration is what makes a give/take animation possible at all, and centralising the bookkeeping
 * here is what stops each new interaction adding another field and another resolver branch.
 *
 * A missing catalog is not fatal: interactions then complete on their fallback duration and the
 * payload still changes hands, so gameplay never depends on the presentation asset loading.
 *
 * [InteractionSystem] is the thin [SimulationSystem] that calls [advanceAll] once per frame.
 */
internal class InteractionController(
    private val objects: PlacedObjectWrites,
    private val products: ProductWrites,
    private val animations: WorkerAnimationWrites,
    private val catalogProvider: () -> InteractionCatalog?,
    private val events: ShopFloorEvents = ShopFloorEvents()
) : InteractionStarter, InteractionCanceller {

    override fun cancel(objectId: String) {
        val interaction = animations.animationStateFor(objectId).interaction ?: return
        animations.updateAnimation(objectId) { it.copy(interaction = null) }
        val partner = objects.findObjectById(interaction.partnerObjectId) as? PlacedShopObject.Worker ?: return
        val partnerSide = animations.animationStateFor(partner.id).interaction ?: return
        releaseAbandoned(partner, partnerSide)
    }

    fun advanceAll(deltaSeconds: Float) {
        val noneInteracting = objects.placedObjects.none {
            it is PlacedShopObject.Worker && animations.animationStateFor(it.id).interaction != null
        }
        if (noneInteracting) {
            return
        }

        for (index in objects.placedObjects.indices) {
            val placed = objects.placedObjects[index] as? PlacedShopObject.Worker ?: continue
            val interaction = animations.animationStateFor(placed.id).interaction ?: continue
            // The partner drives release: if it vanished mid-shift - removed between shifts, or
            // destroyed - the survivor would otherwise hold a payload nobody can take.
            if (objects.findObjectById(interaction.partnerObjectId) == null) {
                releaseAbandoned(placed, interaction)
            } else {
                advance(placed, interaction, deltaSeconds)
            }
        }
    }

    private fun releaseAbandoned(placed: PlacedShopObject.Worker, interaction: ActiveInteraction) {
        animations.updateAnimation(placed.id) { it.copy(interaction = null) }
        events.publish {
            InteractionAbandonedEvent(
                definitionId = interaction.definitionId,
                objectId = placed.id,
                partnerObjectId = interaction.partnerObjectId,
                levelId = it
            )
        }
    }

    private fun advance(
        placed: PlacedShopObject.Worker,
        interaction: ActiveInteraction,
        deltaSeconds: Float
    ) {
        val ticked = interaction.copy(elapsedSeconds = interaction.elapsedSeconds + deltaSeconds)

        // Only the giver moves the payload, so the transfer runs exactly once even though both
        // sides tick their own clock.
        val transferred = if (ticked.role == InteractionRole.INITIATOR && ticked.isDueToTransfer) {
            transferPayload(placed, ticked)
        } else {
            ticked.payloadTransferred
        }

        if (ticked.isComplete) {
            animations.updateAnimation(placed.id) { it.copy(interaction = null) }
        } else {
            animations.updateAnimation(placed.id) {
                it.copy(interaction = ticked.copy(payloadTransferred = transferred))
            }
        }

        // Both sides tick their own clock, so - as with the transfer above - only the giver
        // reports, and the interaction is one event rather than two.
        if (ticked.isComplete && ticked.role == InteractionRole.INITIATOR) {
            events.publish {
                InteractionCompletedEvent(
                    definitionId = ticked.definitionId,
                    objectId = placed.id,
                    partnerObjectId = ticked.partnerObjectId,
                    levelId = it
                )
            }
        }
    }

    /**
     * Moves the payload and returns whether it moved. Hands can fill or empty while the clip runs, as
     * a machine or a quality check gives a worker a product. Then the giver keeps the payload: a taker
     * who took it as well would lose what they hold.
     */
    private fun transferPayload(giver: PlacedShopObject.Worker, interaction: ActiveInteraction): Boolean {
        val productId = interaction.payloadProductId ?: return false
        val taker = objects.findObjectById(interaction.partnerObjectId) as? PlacedShopObject.Worker ?: return false
        if (giver.carriedProductId != productId || taker.carriedProductId != null) {
            return false
        }

        val handed = products.updateProduct(productId) {
            it.state = ShopProductState.CARRIED
            it.tile = null
            it.carrierWorkerId = interaction.partnerObjectId
            it.holderObjectId = interaction.partnerObjectId
        }

        objects.updateWorker(taker.id) { it.carriedProductId = productId }
        objects.updateWorker(giver.id) { it.carriedProductId = null }

        // Reported here rather than where the interaction was requested: this is the frame the
        // product actually changes hands, partway through the clip.
        if (handed != null) {
            events.publish {
                ProductHandedOverEvent(
                    objectId = giver.id,
                    giverRole = giver.workerRole,
                    recipientObjectId = taker.id,
                    recipientRole = taker.workerRole,
                    productInstanceId = handed.id,
                    productId = handed.productId,
                    levelId = it
                )
            }
        }
        return true
    }

    override fun begin(
        definitionId: String,
        initiatorId: String,
        recipientId: String,
        payloadProductId: String?
    ): Boolean {
        if (initiatorId == recipientId) {
            return false
        }
        val initiator = objects.findObjectById(initiatorId) as? PlacedShopObject.Worker ?: return false
        val recipient = objects.findObjectById(recipientId) as? PlacedShopObject.Worker ?: return false
        if (animations.animationStateFor(initiatorId).interaction != null ||
            animations.animationStateFor(recipientId).interaction != null
        ) {
            return false
        }

        val definition = catalogProvider()?.find(definitionId)
        val duration = definition?.durationSeconds ?: FALLBACK_DURATION_SECONDS
        val transfer = definition?.transferSeconds ?: (duration * DEFAULT_TRANSFER_FRACTION)
        val facing = Orientation.between(initiator.position, recipient.position)

        objects.updateWorker(initiatorId) {
            it.movementPath = emptyList()
            it.movementProgress = 0f
            it.orientation = facing ?: it.orientation
        }
        objects.updateWorker(recipientId) {
            it.movementPath = emptyList()
            it.movementProgress = 0f
            it.orientation = facing?.opposite() ?: it.orientation
        }
        val initiatorSide = ActiveInteraction(
            definitionId = definitionId,
            partnerObjectId = recipientId,
            role = InteractionRole.INITIATOR,
            payloadProductId = payloadProductId,
            durationSeconds = duration,
            transferSeconds = transfer
        )
        animations.updateAnimation(initiatorId) { it.copy(interaction = initiatorSide) }
        animations.updateAnimation(recipientId) {
            it.copy(interaction = initiatorSide.copy(partnerObjectId = initiatorId, role = InteractionRole.RECIPIENT))
        }
        events.publish {
            InteractionStartedEvent(
                definitionId = definitionId,
                objectId = initiatorId,
                partnerObjectId = recipientId,
                payloadProductId = payloadProductId,
                levelId = it
            )
        }
        return true
    }

    companion object {
        /** Used when the catalog has not loaded, so gameplay never waits on a presentation asset. */
        const val FALLBACK_DURATION_SECONDS = 0.6f
        private const val DEFAULT_TRANSFER_FRACTION = 0.5f
    }
}
