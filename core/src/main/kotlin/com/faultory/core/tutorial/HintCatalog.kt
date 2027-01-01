package com.faultory.core.tutorial

import kotlinx.serialization.Serializable

/** Every authored hint (`content/hints.json`). */
@Serializable
data class HintCatalog(
    val hints: List<HintDefinition> = emptyList(),
    /** Seconds without useful progress before a hint appears. */
    val quietSeconds: Float = 8f,
    /** Seconds between two escalations of a shown hint. */
    val stepSeconds: Float = 6f
)

/** Its line is the catalog text `hints/<id>`. */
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
    /** The hint waits until this skill is learned. */
    val requiredSkill: HintSkill? = null
)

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
    FEED_SERVO,
    PLACE_BOX,
    WEAR_COSTUME,
    REPAIR_MACHINE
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
    MACHINE_LACKS_INPUT,
    CAT_WITHOUT_BOX,
    WORKER_TAKEN,
    MACHINE_BROKEN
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
