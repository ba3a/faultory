package com.faultory.core.shop

import com.faultory.core.TestAssets
import com.faultory.core.content.FileSystemContentSource
import kotlin.test.Test
import kotlin.test.assertEquals

/** The tiles of the shipped belts, in flow order. A deliberate change of a shipped shop updates them. */
class ShippedShopBeltsTest {
    private val content = FileSystemContentSource(TestAssets.root).load()

    @Test
    fun `each shipped belt covers its tiles in order`() {
        val actual = content.levelCatalog.levels.associate { level ->
            val blueprint = content.blueprintFor(level)
            val beltIds = blueprint.conveyorBelts.map { it.id }
            blueprint.id to beltIds.zip(ShopGrid(blueprint).orderedBeltPaths).toMap()
        }

        assertEquals(expected, actual)
    }

    private val expected: Map<String, Map<String, List<TileCoordinate>>> = mapOf(
        "wheel-works" to mapOf(
            "belt-a" to tiles(
                "3,13 4,13 5,13 6,13 7,13 8,13 9,13 10,13 10,12 10,11 10,10 10,9",
                "10,8 10,7 11,7 12,7 13,7 14,7 15,7 16,7 17,7 18,7 19,7 20,7",
                "21,7 22,7 23,7 23,8 23,9 23,10 23,11 23,12 23,13 23,14 23,15 24,15",
                "25,15 26,15 27,15 28,15 29,15 30,15 31,15 32,15 33,15 34,15 35,15 36,15",
                "37,15 38,15 39,15"
            )
        ),
        "cat-visit" to mapOf(
            "belt-a" to tiles(
                "26,11 27,11 28,11 29,11 30,11 31,11 32,11 33,11 34,11 35,11 36,11 37,11",
                "38,11 39,11"
            )
        ),
        "spring-shop" to mapOf(
            "belt-a" to tiles(
                "26,8 27,8 28,8 29,8 30,8 31,8 32,8 33,8 34,8 35,8 36,8 37,8",
                "38,8 39,8"
            )
        ),
        "gear-hall" to mapOf(
            "belt-a" to tiles(
                "3,8 4,8 5,8 6,8 7,8 8,8 9,8 10,8 11,8 12,8 12,9 12,10",
                "12,11 12,12 12,13 12,14 12,15 13,15 14,15 15,15 16,15 17,15 18,15 19,15",
                "20,15 21,15 22,15 23,15 24,15 25,15 26,15 27,15 28,15 28,14 28,13 28,12",
                "28,11 29,11 30,11 31,11 32,11 33,11 34,11 35,11 36,11 37,11 38,11 39,11"
            )
        ),
        "servo-rush" to mapOf(
            "feeder-a" to tiles(
                "0,14 1,14 2,14 3,14 4,14 5,14 6,14 7,14 8,14 8,13 8,12 8,11",
                "8,10 9,10 10,10 11,10 12,10 13,10 14,10 15,10 16,10 17,10 18,10"
            ),
            "belt-a" to tiles(
                "20,10 21,10 22,10 23,10 24,10 25,10 26,10 27,10 28,10 28,11 28,12 28,13",
                "28,14 28,15 28,16 29,16 30,16 31,16 32,16 33,16 34,16 35,16 36,16 37,16",
                "38,16 39,16"
            )
        ),
        "office-party" to mapOf(
            "belt-a" to tiles(
                "6,10 7,10 8,10 9,10 10,10 11,10 12,10 13,10 14,10 15,10 16,10 17,10",
                "18,10 19,10 20,10 21,10 22,10 23,10 24,10 25,10 26,10 27,10 28,10 29,10",
                "30,10 31,10 32,10 33,10 34,10 35,10 36,10 37,10 38,10 39,10"
            )
        ),
        "safety-audit" to mapOf(
            "belt-a" to tiles(
                "24,6 25,6 26,6 27,6 28,6 29,6 30,6 31,6 32,6 33,6 34,6 35,6 36,6 37,6 38,6 39,6"
            )
        ),
        "agent-visit" to mapOf(
            "belt-a" to tiles(
                "24,11 25,11 26,11 27,11 28,11 29,11 30,11 31,11 32,11 33,11 34,11 35,11 36,11 37,11 38,11 39,11"
            )
        ),
        "system-update" to mapOf(
            "belt-a" to tiles(
                "12,7 13,7 14,7 15,7 16,7 17,7 18,7 19,7 20,7 21,7 22,7 23,7 24,7 25,7",
                "26,7 27,7 28,7 29,7 30,7 31,7 32,7 33,7 34,7 35,7 36,7 37,7 38,7 39,7"
            ),
            "belt-b" to tiles(
                "12,12 13,12 14,12 15,12 16,12 17,12 18,12 19,12 20,12 21,12 22,12 23,12 24,12 25,12",
                "26,12 27,12 28,12 29,12 30,12 31,12 32,12 33,12 34,12 35,12 36,12 37,12 38,12 39,12"
            ),
            "belt-c" to tiles(
                "12,17 13,17 14,17 15,17 16,17 17,17 18,17 19,17 20,17 21,17 22,17 23,17 24,17 25,17",
                "26,17 27,17 28,17 29,17 30,17 31,17 32,17 33,17 34,17 35,17 36,17 37,17 38,17 39,17"
            )
        ),
        "protest-day" to mapOf(
            "feeder-a" to tiles(
                "0,18 1,18 2,18 3,18 4,18 5,18 6,18 6,17 6,16 6,15 6,14 6,13 6,12 6,11 6,10 6,9",
                "6,8 7,8 8,8 9,8 10,8"
            ),
            "belt-a" to tiles(
                "12,8 13,8 14,8 15,8 16,8 17,8 18,8 19,8 20,8 21,8 22,8 23,8 24,8 25,8",
                "26,8 27,8 28,8 29,8 30,8 31,8 32,8 33,8 34,8 35,8 36,8 37,8 38,8 39,8"
            )
        )
    )

    /** Reads "x,y" pairs separated by spaces. */
    private fun tiles(vararg rows: String): List<TileCoordinate> = rows.flatMap { it.split(" ") }.map { pair ->
        val (x, y) = pair.split(",").map(String::toInt)
        TileCoordinate(x, y)
    }
}
