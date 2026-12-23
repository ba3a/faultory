package com.faultory.core.tutorial

import com.faultory.core.i18n.UiMessageKey
import kotlinx.serialization.Serializable

/** Every authored hint (`content/hints.json`). */
@Serializable
data class HintCatalog(
    val hints: List<HintDefinition> = emptyList()
) {
    init {
        require(hints.distinctBy { it.id }.size == hints.size) { "Hint ids must be unique" }
    }
}

@Serializable
data class HintDefinition(
    val id: String,
    /** Once learned, the hint never shows again. */
    val skill: HintSkill,
    val levels: List<String>,
    val situation: HintSituation,
    val target: HintTarget,
    val gesture: HintGesture,
    /** The eligible hint with the highest priority is the one shown. */
    val priority: Int,
    /** A [UiMessageKey.path]. */
    val textKey: String
) {
    init {
        require(UiMessageKey.entries.any { it.path == textKey }) { "Hint '$id' has an unknown text key '$textKey'" }
    }

    val messageKey: UiMessageKey
        get() = UiMessageKey.entries.first { it.path == textKey }
}

/** Something the player learns by doing it once, with or without a hint. Persisted by name. */
@Serializable
enum class HintSkill {
    PLACE_PRODUCER,
    PLACE_CARD,
    HIRE_WORKER,
    ASSIGN_WORKER,
    ASSIGN_BY_DRAG,
    OPEN_WORKER_MENU,
    ADD_QA,
    USE_AUTO_ASSIGN,
    HIRE_GUARD,
    STAFF_CAMERA,
    UPGRADE_UNIT,
    FEED_SERVO;

    /** A hint for this skill waits until this other one is learned. */
    val prerequisite: HintSkill?
        get() = if (this == OPEN_WORKER_MENU) ASSIGN_BY_DRAG else null
}

/** What on the floor calls for a hint; [HintSituations] decides each one. */
@Serializable
enum class HintSituation {
    NO_PRODUCER_PLACED,
    CARD_SELECTED,
    MACHINE_WITHOUT_WORKER,
    IDLE_WORKER_AND_UNSTAFFED_MACHINE,
    FAULTY_PRODUCT_WITHOUT_QA,
    SEVERAL_IDLE_WORKERS,
    QUALITY_BELOW_THRESHOLD,
    SABOTAGE_WITHOUT_GUARD,
    CAMERA_WITHOUT_OPERATOR,
    UPGRADE_AFFORDABLE,
    MACHINE_LACKS_INPUT
}

/** Which of the things a situation is about the hint points at. */
@Serializable
enum class HintTarget {
    CARDS,
    FREE_TILES,
    TILES_AND_CARDS,
    WORKER,
    WORKER_THEN_MACHINE,
    UNIT,
    AUTO_ASSIGN_BUTTON,
    QUALITY_METER
}

@Serializable
enum class HintGesture {
    NONE,
    CLICK,
    RIGHT_CLICK,
    DRAG
}
