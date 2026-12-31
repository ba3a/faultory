package com.faultory.core.save

/** Everything the player earned. Preferences are not progress, so they stay. */
class ProgressReset(
    private val saves: SaveRepository,
    private val tutorial: TutorialProgressRepository,
    private val map: MapProgressRepository
) {
    /** The encounter engine keeps its progress in memory and clears it itself. */
    fun run(levelIds: List<String>) {
        levelIds.forEach(saves::delete)
        tutorial.save(TutorialProgress())
        map.save(MapProgress())
    }
}
