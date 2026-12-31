package com.faultory.balance.bot

import com.faultory.balance.ShiftPlayer
import com.faultory.core.content.GameContent

/** What `bot_list` reports for one bot. */
data class BotInfo(val name: String, val tier: Int, val description: String)

/** The one table of named bots. `bot_list`, spec parsing and [RunEngine][com.faultory.balance.RunEngine] all read it. */
object BotRegistry {

    private class Entry(val info: BotInfo, val create: (GameContent, Long) -> ShiftPlayer)

    private val entries: List<Entry> = listOf(
        Entry(BotInfo("naive", 1, "Cheapest-first buyer, minimal optimisation"), ::NaiveBot),
        Entry(BotInfo("competent", 2, "Heuristic cost-value buyer, balances QA"), ::CompetentBot),
        Entry(BotInfo("lesson", 3, "Plays well and uses the level's lesson")) { content, seed ->
            LessonBot(content, seed, LessonStyle.KNOWS)
        },
        Entry(BotInfo("first-timer", 3, "Buys one counter only after the first wave has hit")) { content, seed ->
            LessonBot(content, seed, LessonStyle.REACTS)
        },
        Entry(BotInfo("lesson-blind", 3, "Plays like 'lesson' but ignores the level's lesson")) { content, seed ->
            LessonBot(content, seed, LessonStyle.IGNORES)
        }
    )

    fun list(): List<BotInfo> = entries.map { it.info }

    fun info(name: String): BotInfo = entries.firstOrNull { it.info.name == name }?.info
        ?: throw IllegalArgumentException(
            "Unknown bot '$name'; available: ${entries.joinToString { it.info.name }}"
        )

    /** A fresh bot for one shift; [seed] is the run seed, the bot's only source of randomness. */
    fun create(name: String, content: GameContent, seed: Long): ShiftPlayer {
        info(name)
        return entries.first { it.info.name == name }.create(content, seed)
    }
}
