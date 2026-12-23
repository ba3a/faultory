package com.faultory.core.screens.factorymap

import com.faultory.core.i18n.CatalogMessageKey
import com.faultory.core.i18n.Messages
import com.faultory.core.i18n.UiMessageKey
import kotlin.math.roundToInt

/** What [card] says, in the current language. */
fun cardTextOf(card: OpenCard, levelCard: (String) -> LevelCard?): CardText? = when (card) {
    is OpenCard.Text -> plotText(card.textId)
    is OpenCard.ActorText -> plotText(card.textId)
    is OpenCard.Level -> levelCard(card.levelId)?.let(::levelText)
}

private fun plotText(textId: String) = CardText(title = "", body = Messages.catalog(CatalogMessageKey.MAP_TEXT, textId))

private fun levelText(level: LevelCard): CardText {
    val id = level.levelId
    val play = if (level.hasUnfinishedShift) UiMessageKey.FACTORY_MAP_CONTINUE else UiMessageKey.FACTORY_MAP_PLAY
    return CardText(
        title = Messages.catalog(CatalogMessageKey.LEVEL_DISPLAYNAME, id),
        subtitle = Messages.catalog(CatalogMessageKey.LEVEL_SUBTITLE, id),
        body = Messages.catalog(CatalogMessageKey.LEVEL_DESCRIPTION, id),
        stars = level.stars.takeUnless { level.isLocked },
        lastRun = level.lastRun?.let(::lastRunText),
        hint = lockedHint(id).takeIf { level.isLocked },
        playLabel = Messages.text(play),
        isPlayEnabled = !level.isLocked,
        restartLabel = Messages.text(UiMessageKey.FACTORY_MAP_RESTART).takeIf { level.hasUnfinishedShift }
    )
}

private fun lastRunText(run: LastRun): String {
    val quality = run.qualityPercent
        ?: return Messages.format(UiMessageKey.FACTORY_MAP_LAST_RUN, run.goodProducts)
    return Messages.format(UiMessageKey.FACTORY_MAP_LAST_RUN_QUALITY, run.goodProducts, quality.roundToInt())
}

private fun lockedHint(levelId: String): String {
    val hint = Messages.catalog(CatalogMessageKey.LEVEL_LOCKED_HINT, levelId)
    return if (hint == levelId) Messages.text(UiMessageKey.FACTORY_MAP_LOCKED_HINT) else hint
}
