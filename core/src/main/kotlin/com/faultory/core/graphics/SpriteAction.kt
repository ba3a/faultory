package com.faultory.core.graphics

import com.faultory.core.graphics.SpriteKind.BELT
import com.faultory.core.graphics.SpriteKind.BUILDING
import com.faultory.core.graphics.SpriteKind.EFFECT
import com.faultory.core.graphics.SpriteKind.MACHINE
import com.faultory.core.graphics.SpriteKind.PRODUCT
import com.faultory.core.graphics.SpriteKind.PROP
import com.faultory.core.graphics.SpriteKind.TILE
import com.faultory.core.graphics.SpriteKind.UI
import com.faultory.core.graphics.SpriteKind.VEHICLE
import com.faultory.core.graphics.SpriteKind.WORKER
import com.faultory.core.shop.BeltTileShape
import com.faultory.core.shop.ProductFaultReason

/**
 * What a skin is drawn for, which decides the actions it may author. [TILE] is a static grid piece
 * of the scenery - a ground tile or a shop wall piece - drawn with nothing but [SpriteAction.IDLE].
 * [BUILDING], [VEHICLE] and [PROP] stand on the factory map only; its people are [WORKER]s. [UI] is
 * the art of an interface part, which the theme's slots name. [EFFECT] is an effect of the shop floor.
 */
enum class SpriteKind { WORKER, MACHINE, PRODUCT, BELT, TILE, BUILDING, VEHICLE, PROP, UI, EFFECT }

/**
 * Every animation action the runtime can request, declared once.
 *
 * The per-kind lists in [SkinActionCatalog] and the stand-in chain in [SkinFrameResolver] both
 * derive from this table, and every resolver / renderer names its action as `SpriteAction.X.id` —
 * so an action added here is authorable ([SkinActionCatalog]), catalogued for the editor and given
 * its fallback in a single edit. `SkinActionCatalogTest` drives the resolvers to prove nothing asks
 * for an action this table does not list.
 *
 * Declaration order is authoring order: [IDLE] leads so every kind's list starts with it, and the
 * rest follow the order the editor should show them in. Handing over is deliberately absent: it is
 * an interaction whose clip names are authored per interaction and merged in by
 * [SkinActionCatalog.workerActions]. [CARRY] is a walk cycle with the arms posed for a payload,
 * which a person's walk cannot fake; the payload itself still rides the `hands` socket.
 */
enum class SpriteAction(
    val id: String,
    val kinds: Set<SpriteKind>,
    /** Action id to borrow when this one is unauthored, tried before `idle`; see [SkinFrameResolver]. */
    val standInId: String? = null
) {
    IDLE("idle", setOf(WORKER, MACHINE, PRODUCT, BELT, TILE, BUILDING, VEHICLE, PROP, UI, EFFECT)),
    WALK("walk", setOf(WORKER)),
    CARRY("carry", setOf(WORKER), standInId = "walk"),
    BELT_ENTER("belt_enter", setOf(WORKER), standInId = "belt_ride"),
    BELT_RIDE("belt_ride", setOf(WORKER)),
    BELT_EXIT("belt_exit", setOf(WORKER), standInId = "belt_ride"),
    PURSUE("pursue", setOf(WORKER), standInId = "walk"),
    FALL("fall", setOf(WORKER), standInId = "lie"),
    LIE("lie", setOf(WORKER)),
    STAND_UP("stand_up", setOf(WORKER)),
    DESTROY("destroy", setOf(WORKER)),

    /** Standing with a beverage in hand: a tipsy worker. */
    DRINK("drink", setOf(WORKER), standInId = "idle"),

    /** On a machine, a belt or in a box: a cat. */
    SIT("sit", setOf(WORKER), standInId = "idle"),

    /** Standing at a machine with a cat on it: its operator. */
    PET("pet", setOf(WORKER), standInId = "idle"),

    /** Standing with a notebook: an inspector who writes a violation up. */
    WRITE("write", setOf(WORKER), standInId = "idle"),

    /** Standing at a machine with a tool in hand: a protester who breaks it. */
    BREAK("break", setOf(WORKER), standInId = "destroy"),

    /** Carrying a crate to or from a vehicle on the factory map. */
    LOAD("load", setOf(WORKER), standInId = "carry"),
    PROTEST("protest", setOf(WORKER)),
    LOCKED("locked", setOf(BUILDING)),
    WORKING("working", setOf(MACHINE, BUILDING)),
    UNLOCKING("unlocking", setOf(BUILDING)),
    INSPECT("inspect", setOf(MACHINE)),
    BLOCKED("blocked", setOf(MACHINE)),

    /** Until its repair is done. */
    BROKEN("broken", setOf(MACHINE), standInId = "idle"),
    PRODUCING("producing", setOf(PRODUCT)),
    ON_BELT("on_belt", setOf(PRODUCT)),
    CARRIED("carried", setOf(PRODUCT)),
    INSPECTED("inspected", setOf(PRODUCT)),
    DESTROYING("destroying", setOf(PRODUCT)),

    /** Overlay masks drawn on top of the base frame to mark a faulty product. */
    FAULT_DEFECT("fault_defect", setOf(PRODUCT)),
    FAULT_SABOTAGE("fault_sabotage", setOf(PRODUCT)),

    BELT_STRAIGHT("straight", setOf(BELT)),
    BELT_TURN_CW("turn_cw", setOf(BELT)),
    BELT_TURN_CCW("turn_ccw", setOf(BELT)),
    BELT_START("start", setOf(BELT)),
    BELT_END("end", setOf(BELT)),

    DRIVE("drive", setOf(VEHICLE)),
    LOADING("loading", setOf(VEHICLE)),
    UNLOADING("unloading", setOf(VEHICLE)),

    HOVER("hover", setOf(UI), standInId = "idle"),

    /** An empty star, and a button, card or menu row that cannot be used. */
    DISABLED("disabled", setOf(UI), standInId = "idle");

    companion object {
        /** The ids a [kind] can request, in declaration (authoring) order, leading with `idle`. */
        fun idsFor(kind: SpriteKind): List<String> =
            entries.filter { kind in it.kinds }.map { it.id }

        /**
         * `id -> [stand-in id, its stand-in id, ...]`, nearest first: the shape
         * [SkinFrameResolver.actionCandidates] consumes.
         */
        val standIns: Map<String, List<String>> = entries
            .filter { it.standInId != null }
            .associate { action -> action.id to standInChain(action) }

        private fun standInChain(action: SpriteAction): List<String> =
            generateSequence(action.standInId) { id -> entries.first { it.id == id }.standInId }.toList()

        /** The overlay mask for a faulty product's base frame, or null when it is sound. */
        fun faultOverlayFor(reason: ProductFaultReason?): SpriteAction? = when (reason) {
            ProductFaultReason.PRODUCTION_DEFECT -> FAULT_DEFECT
            ProductFaultReason.SABOTAGE -> FAULT_SABOTAGE
            null -> null
        }

        /** The belt-tile action for a [shape] derived by [com.faultory.core.shop.BeltTopology]. */
        fun forBeltShape(shape: BeltTileShape): SpriteAction = when (shape) {
            BeltTileShape.START -> BELT_START
            BeltTileShape.STRAIGHT -> BELT_STRAIGHT
            BeltTileShape.TURN_CW -> BELT_TURN_CW
            BeltTileShape.TURN_CCW -> BELT_TURN_CCW
            BeltTileShape.END -> BELT_END
        }
    }
}
