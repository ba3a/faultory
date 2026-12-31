package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.graphics.Color
import com.faultory.core.config.DebugFlags
import com.faultory.core.config.GameConfig
import com.faultory.core.graphics.MachineActionResolver
import com.faultory.core.graphics.Odometer
import com.faultory.core.graphics.ProductActionResolver
import com.faultory.core.graphics.SpriteAction
import com.faultory.core.graphics.SkinDefinition
import com.faultory.core.graphics.SkinFrameLookup
import com.faultory.core.graphics.SkinRegistry
import com.faultory.core.graphics.SocketNames
import com.faultory.core.graphics.SocketPoint
import com.faultory.core.shop.InteractionRole
import com.faultory.core.shop.Orientation
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.ShopFloor
import com.faultory.core.shop.ShopProduct
import com.faultory.core.shop.ShopProductState
import kotlin.math.abs

/**
 * Draws every sprite-backed entity — workers, machines and products alike — in one globally sorted
 * pass.
 *
 * Sorting them together is what lets a held product sit *inside* its holder. While workers and
 * products were separate layers every product necessarily drew above every worker, so a crate could
 * only ever be pasted on top of a body, and a product lying south of a worker drew over their head.
 *
 * Each entity contributes a small group of fragments sharing one sort position: cutout parts below
 * and above the base sprite, and any attachment sitting at its socket's depth between them.
 */
class EntitySpriteLayer(
    private val shopFloor: ShopFloor,
    private val catalogLookup: CatalogLookup,
    private val geometry: ShopFloorGeometry,
    private val drawnIds: MutableSet<String> = mutableSetOf(),
    private val drawnProductIds: MutableSet<String> = mutableSetOf()
) : ShopFloorLayer {
    private val planned = PlannedSpriteBuffer()
    private val odometer = Odometer()

    // Scratch geometry for a carried product: where its holder holds it, and where its handover
    // partner would. Both are read and consumed inside one product's planning pass.
    private val heldPlacement = SpritePlacement()
    private val towardPlacement = SpritePlacement()
    private val attachedPlacement = SpritePlacement()
    private val inProductionPlacement = SpritePlacement()

    // The animation clock is keyed by String, and a producing machine's key is not simply its object
    // id, so it used to be concatenated afresh for every producing machine every frame. Keyed by
    // machine id, which is bounded by the floor and long-lived — unlike product ids, which churn
    // constantly, so the fault overlay's key is deliberately not cached here.
    private val producingAnimationIds = mutableMapOf<String, String>()
    private val framesByObjectId = mutableMapOf<String, SkinFrameLookup.ResolvedFrame>()
    private val groupsByObjectId = mutableMapOf<String, InteractionRenderGroup>()

    fun drawnIdsView(): Set<String> = drawnIds

    fun drawnProductIdsView(): Set<String> = drawnProductIds

    /** How far the drawn animation of an object has run, or null when a shape stands in for it. */
    fun cyclesOf(objectId: String): Float? = framesByObjectId[objectId]?.cycles

    override fun prepare(ctx: ShopFloorRenderContext) {
        planned.clear()
        drawnIds.clear()
        drawnProductIds.clear()
        framesByObjectId.clear()
        groupsByObjectId.clear()
        if (DebugFlags.forceShapeRendering) {
            return
        }

        val skinRegistry = ctx.skinRegistry ?: return
        val delta = ctx.delta.coerceAtLeast(0f)

        // Groups first: they decide what every participant's fragments sort by, and reading
        // positions is cheap and advances no animation clock.
        buildRenderGroups(ctx)
        // Placed objects next: a carried product needs its holder's resolved frame to find the
        // hands socket, so the holder has to be resolved before anything can hang off it.
        planPlacedObjects(ctx, skinRegistry, delta)
        planProducts(ctx, skinRegistry, delta)
        planInMachineProduction(ctx, skinRegistry, delta)
        planned.sortBackToFront()
    }

    override fun drawSprite(ctx: ShopFloorRenderContext) {
        planned.drawAll(ctx.spriteBatch)
    }

    /**
     * Pools the participants of any interaction that authored a layer order into one sort unit.
     * Interactions without one are left alone and sort by the ordinary per-entity rules.
     */
    private fun buildRenderGroups(ctx: ShopFloorRenderContext) {
        for (placedObject in ctx.frame.placedObjects) {
            if (placedObject.id !in groupsByObjectId) {
                registerRenderGroup(ctx, placedObject)
            }
        }
    }

    /** Pairs [placedObject] with its interaction partner into one [InteractionRenderGroup], if any. */
    private fun registerRenderGroup(ctx: ShopFloorRenderContext, placedObject: PlacedShopObject) {
        if (placedObject !is PlacedShopObject.Worker) return
        val interaction = shopFloor.workerAnimationState(placedObject.id).interaction ?: return
        val definition = shopFloor.interactionDefinitionFor(interaction.definitionId) ?: return
        if (definition.layerOrder.isEmpty()) return
        val partner = shopFloor.findObjectById(interaction.partnerObjectId) ?: return

        val isInitiator = interaction.role == InteractionRole.INITIATOR
        val group = InteractionRenderGroup(
            definition = definition,
            initiatorId = if (isInitiator) placedObject.id else partner.id,
            recipientId = if (isInitiator) partner.id else placedObject.id,
            payloadProductId = interaction.payloadProductId,
            anchor = listOf(placedObject, partner)
                .map { ctx.frame.renderPositionOf(it) }
                .minWith(compareBy({ it.worldY }, { it.worldX }))
        )
        groupsByObjectId[placedObject.id] = group
        groupsByObjectId[partner.id] = group
    }

    private fun planPlacedObjects(ctx: ShopFloorRenderContext, skinRegistry: SkinRegistry, delta: Float) {
        for (placedObject in ctx.frame.placedObjects) {
            val definition = skinDefinitionFor(placedObject, skinRegistry) ?: continue
            val anchor = ctx.frame.renderPositionOf(placedObject)
            val frame = ctx.frameLookup.resolveFrame(
                definition = definition,
                animationId = placedObject.id,
                action = actionFor(placedObject),
                orientation = orientationFor(placedObject),
                delta = delta,
                distance = odometer.moveTo(placedObject.id, anchor.worldX, anchor.worldY)
            ) ?: continue

            // Cached because resolving twice in one frame would advance this entity's clock twice.
            framesByObjectId[placedObject.id] = frame

            val group = groupsByObjectId[placedObject.id]
            val roleKey = group?.roleKeyFor(placedObject.id)
            val seat = shopFloor.seatOf(placedObject.id)?.let(shopFloor::findObjectById)
            val sort = group?.anchor ?: seat?.let { inFrontOf(ctx.frame.renderPositionOf(it), anchor) } ?: anchor
            val lift = if (seat == null) 0f else SEATED_DEPTH

            val base = planned.obtain()
            base.setStandingOnTile(
                region = frame.region,
                tileWorldX = anchor.worldX,
                tileWorldY = anchor.worldY + ctx.frame.liftOf(placedObject),
                tileSize = GameConfig.tileSize,
                depth = depthFor(group, roleKey, SocketPoint.BASE_DEPTH + lift),
                sortAnchorX = sort.worldX,
                sortAnchorY = sort.worldY
            )
            planParts(frame, base.placement, group, roleKey, lift)
            drawnIds += placedObject.id
        }
        odometer.endFrame()
    }

    /** Sorts whoever sits on a machine with its nearest and rightmost part. */
    private fun inFrontOf(machine: RenderPosition, sitter: RenderPosition): RenderPosition =
        RenderPosition(maxOf(machine.worldX, sitter.worldX), minOf(machine.worldY, sitter.worldY))

    /**
     * Cutout layers composited around a base sprite, each at its own depth.
     *
     * Parts inherit the base fragment's exact position rather than being placed independently: they
     * are cutouts of the same pose registered on the same canvas, so re-centring each one would
     * break any part cropped tighter than the body — and would strand the parts of a carried
     * product back on its holder's tile instead of following it to the socket.
     */
    private fun planParts(
        frame: SkinFrameLookup.ResolvedFrame,
        base: SpritePlacement,
        group: InteractionRenderGroup? = null,
        roleKey: String? = null,
        depthLift: Float = 0f
    ) {
        for (part in frame.parts()) {
            val region = frame.partRegion(part) ?: continue
            val key = if (group != null && roleKey != null) group.partKey(roleKey, part.name) else null
            planned.obtain().setLayeredOver(
                region = region,
                source = base,
                depth = depthFor(group, key, part.depth + depthLift)
            )
        }
    }

    /** A group's authored slot for [key], or the fragment's own depth when it is not grouped. */
    private fun depthFor(group: InteractionRenderGroup?, key: String?, fallbackDepth: Float): Float =
        if (group != null && key != null) group.depthFor(key, fallbackDepth) else fallbackDepth

    private fun planProducts(ctx: ShopFloorRenderContext, skinRegistry: SkinRegistry, delta: Float) {
        for (product in ctx.frame.activeProducts) {
            val definition = skinDefinitionFor(product.productId, skinRegistry) ?: continue
            val action = ProductActionResolver.actionFor(shopFloor, product)
            val orientation = ProductActionResolver.orientationFor(shopFloor, product, ctx.productOrientations)
            val frame = ctx.frameLookup.resolveFrame(
                definition = definition,
                animationId = product.id,
                action = action,
                orientation = orientation,
                delta = delta
            ) ?: continue

            // With no mask art authored the base sprite is tinted instead, so a faulty product still
            // reads as faulty - the same information the shape renderer conveys through fill colour.
            val overlayRegion = overlayRegionFor(ctx, definition, product, orientation, delta)
            val tint = if (overlayRegion == null) ctx.colors.productFaultTint(product.faultReason) else null

            val base = planned.obtain()
            val placed = fillAttachedSprite(base, product, frame, tint) ||
                fillTileSprite(base, ctx, product, frame, tint)
            if (!placed) {
                planned.discardLast()
                continue
            }

            planParts(frame, base.placement)
            if (overlayRegion != null) {
                planned.obtain().setLayeredOver(
                    region = overlayRegion,
                    source = base.placement,
                    depth = base.placement.depth + OVERLAY_DEPTH_STEP
                )
            }
            drawnProductIds += product.id
        }
    }

    /**
     * A carried product hangs off its holder's hands socket, offset by its own grip point so it
     * lines up by the spot being held rather than by its corner. Returns null when the holder or the
     * socket is unauthored, and the caller places the product on a tile instead.
     */
    private fun fillAttachedSprite(
        target: PlannedSprite,
        product: ShopProduct,
        frame: SkinFrameLookup.ResolvedFrame,
        tint: Color?
    ): Boolean {
        if (product.state != ShopProductState.CARRIED) {
            return false
        }
        val holder = geometry.holderFor(product) ?: return false
        if (!fillSocketPlacement(heldPlacement, holder, frame)) return false
        fillHandoverPlacement(attachedPlacement, holder, product, frame, heldPlacement)

        // Inside a layered interaction the payload takes its authored slot, which is what puts a
        // product inside a machine with one of the worker's arms in front of it and one behind.
        val group = groupsByObjectId[holder.id]?.takeIf { it.payloadProductId == product.id }
        if (group != null) {
            attachedPlacement.depth = group.depthFor(InteractionRenderGroup.PAYLOAD, attachedPlacement.depth)
            attachedPlacement.groupX = group.anchor.worldX
            attachedPlacement.groupY = group.anchor.worldY
        }
        target.setAt(frame.region, attachedPlacement, tint)
        return true
    }

    /**
     * Slides a payload between the two participants' sockets while an exchange is in flight.
     *
     * The fraction peaks at the midpoint and falls away symmetrically, which is what makes the
     * motion continuous across the instant the product changes hands: before the transfer the
     * holder is the giver and the partner the taker, afterwards they swap, and the same curve read
     * from either side describes one unbroken path.
     */
    private fun fillHandoverPlacement(
        target: SpritePlacement,
        holder: PlacedShopObject,
        product: ShopProduct,
        frame: SkinFrameLookup.ResolvedFrame,
        held: SpritePlacement
    ) {
        target.setFrom(held)
        val interaction = (holder as? PlacedShopObject.Worker)
            ?.let { shopFloor.workerAnimationState(it.id).interaction }
            ?.takeIf { it.payloadProductId == product.id } ?: return
        val fraction = handoverFraction(
            elapsedSeconds = interaction.elapsedSeconds,
            transferSeconds = interaction.transferSeconds,
            durationSeconds = interaction.durationSeconds
        )
        if (fraction <= 0f) {
            return
        }
        val partner = shopFloor.findObjectById(interaction.partnerObjectId) ?: return
        if (!fillSocketPlacement(towardPlacement, partner, frame)) return

        target.setLerped(held, towardPlacement, fraction)
    }

    /** Where [holder] would hold [frame]; false when the holder authored no hands socket. */
    private fun fillSocketPlacement(
        target: SpritePlacement,
        holder: PlacedShopObject,
        frame: SkinFrameLookup.ResolvedFrame
    ): Boolean {
        val socket = framesByObjectId[holder.id]?.socket(SocketNames.HANDS) ?: return false
        val anchor = geometry.holderAnchorFor(holder)
        target.setAtSocket(
            regionWidth = frame.region.regionWidth.toFloat(),
            regionHeight = frame.region.regionHeight.toFloat(),
            holderTileWorldX = anchor.worldX,
            holderTileWorldY = anchor.worldY,
            tileSize = GameConfig.tileSize,
            socket = socket,
            grip = frame.socket(SocketNames.GRIP)
        )
        return true
    }

    private fun fillTileSprite(
        target: PlannedSprite,
        ctx: ShopFloorRenderContext,
        product: ShopProduct,
        frame: SkinFrameLookup.ResolvedFrame,
        tint: Color?
    ): Boolean {
        val anchor = ctx.frame.renderPositionOf(product) ?: return false
        target.setStandingOnTile(
            region = frame.region,
            tileWorldX = anchor.worldX,
            tileWorldY = anchor.worldY,
            tileSize = GameConfig.tileSize,
            tint = tint
        )
        return true
    }

    /**
     * A product still inside a machine has no [ShopProduct] row yet, so the producing state is
     * driven off the production state of the machine instead.
     *
     * No fault overlay here on purpose: marking it would reveal defects before QA ever inspects them.
     */
    private fun planInMachineProduction(ctx: ShopFloorRenderContext, skinRegistry: SkinRegistry, delta: Float) {
        for (productionState in ctx.frame.machineProductionStates) {
            val machine = shopFloor.findObjectById(productionState.machineId) ?: continue
            val definition = skinDefinitionFor(productionState.productId, skinRegistry) ?: continue
            val frame = ctx.frameLookup.resolveFrame(
                definition = definition,
                animationId = producingAnimationIds.getOrPut(productionState.machineId) {
                    "$PRODUCING_ANIMATION_PREFIX${productionState.machineId}"
                },
                action = SpriteAction.PRODUCING.id,
                orientation = machine.orientation,
                delta = delta
            ) ?: continue

            val anchor = geometry.machineCenterFor(machine)
            val socket = framesByObjectId[machine.id]?.socket(SocketNames.HANDS)
            val sprite = planned.obtain()
            if (socket != null) {
                inProductionPlacement.setAtSocket(
                    regionWidth = frame.region.regionWidth.toFloat(),
                    regionHeight = frame.region.regionHeight.toFloat(),
                    holderTileWorldX = anchor.worldX,
                    holderTileWorldY = anchor.worldY,
                    tileSize = GameConfig.tileSize,
                    socket = socket,
                    grip = frame.socket(SocketNames.GRIP)
                )
                sprite.setAt(frame.region, inProductionPlacement)
            } else {
                sprite.setStandingOnTile(
                    region = frame.region,
                    tileWorldX = anchor.worldX,
                    tileWorldY = anchor.worldY,
                    tileSize = GameConfig.tileSize
                )
            }
        }
    }

    private fun overlayRegionFor(
        ctx: ShopFloorRenderContext,
        definition: SkinDefinition,
        product: ShopProduct,
        orientation: Orientation,
        delta: Float
    ) = SpriteAction.faultOverlayFor(product.faultReason)?.id?.let { overlayAction ->
        ctx.frameLookup.overlayRegion(
            definition = definition,
            animationId = "${product.id}$FAULT_ANIMATION_SUFFIX",
            action = overlayAction,
            orientation = orientation,
            delta = delta
        )
    }

    private fun actionFor(placedObject: PlacedShopObject): String = when (placedObject) {
        is PlacedShopObject.Machine -> MachineActionResolver.actionFor(shopFloor, placedObject)
        is PlacedShopObject.Worker -> geometry.walkers.actionOf(placedObject)
    }

    private fun orientationFor(placedObject: PlacedShopObject): Orientation = when (placedObject) {
        is PlacedShopObject.Machine -> placedObject.orientation
        is PlacedShopObject.Worker -> geometry.walkers.orientationOf(placedObject)
    }

    private fun skinDefinitionFor(placedObject: PlacedShopObject, skinRegistry: SkinRegistry): SkinDefinition? {
        val skinId = when (placedObject) {
            is PlacedShopObject.Worker -> catalogLookup.workerProfilesById[placedObject.catalogId]?.skin
            is PlacedShopObject.Machine -> catalogLookup.machineSpecsById[placedObject.catalogId]?.skin
        } ?: return null

        return skinRegistry.get(skinId)
    }

    private fun skinDefinitionFor(productId: String, skinRegistry: SkinRegistry): SkinDefinition? {
        val skinId = catalogLookup.productDefinitionsById[productId]
            ?.skin
            ?.takeIf(String::isNotBlank)
            ?: return null
        return skinRegistry.get(skinId)
    }

    internal companion object {
        const val PRODUCING_ANIMATION_PREFIX = "producing:"
        const val FAULT_ANIMATION_SUFFIX = "#fault"

        /** Enough to hold a fault mask above the frame it marks, not enough to clear a near part. */
        const val OVERLAY_DEPTH_STEP = 0.001f

        /** Above every part of a machine and what is inside it, for a cat on top. */
        const val SEATED_DEPTH = 10f

        /** Half way between the two participants, reached exactly as the payload changes hands. */
        const val MIDPOINT = 0.5f

        /**
         * How far from the current holder toward its partner the payload sits, peaking at
         * [MIDPOINT] exactly at the transfer.
         *
         * Read from the giver before the transfer and from the taker after it, this one symmetric
         * curve describes a single unbroken path: at the transfer instant both sides agree on the
         * midpoint, so the product does not jump when [ShopProduct.holderObjectId] flips.
         *
         * The window is the shorter half of the clip, so the slide never runs past either end.
         */
        fun handoverFraction(
            elapsedSeconds: Float,
            transferSeconds: Float,
            durationSeconds: Float
        ): Float {
            val window = minOf(transferSeconds, durationSeconds - transferSeconds)
            if (window <= 0f) {
                return 0f
            }
            val distanceFromTransfer = abs(elapsedSeconds - transferSeconds)
            return MIDPOINT * (1f - distanceFromTransfer / window).coerceIn(0f, 1f)
        }
    }
}
