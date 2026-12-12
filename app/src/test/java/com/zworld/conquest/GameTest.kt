package com.zworld.conquest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameTest {
    @Test
    fun mapHasOneLandmassAndEveryoneSpawns() {
        val g = Game(seed = 7)
        assertTrue(g.landTiles > g.w * g.h / 4)
        assertTrue(g.nations.all { it.tiles > 0 })
    }

    @Test
    fun attackingWildernessGrowsTerritory() {
        val g = Game(seed = 1, botCount = 0)
        val before = g.player.tiles
        g.sendAttack(PLAYER, NEUTRAL, 500.0)
        repeat(50) { g.step(0.1) }
        // 500 troops at 10 per tile is ~50 tiles
        assertTrue("tiles ${g.player.tiles}", g.player.tiles in before + 40..before + 50)
        assertTrue(g.attacks.isEmpty())
    }

    @Test
    fun attackOnNeighbourTakesTheirLand() {
        val g = Game(seed = 3, botCount = 1)
        val bot = g.nation(2)
        // give the bot all the wilderness so the two nations share a border
        for (i in g.owner.indices) if (g.owner[i] == NEUTRAL) g.owner[i] = 2
        g.step(0.0)
        assertTrue(g.borders(PLAYER, 2))
        val before = g.player.tiles
        val botBefore = bot.tiles
        g.player.troops = 1e6
        bot.troops = 100.0
        assertNull(g.playerAttack(g.owner.indexOfFirst { it == 2 }, 0.5))
        repeat(100) { g.step(0.1) }
        assertTrue("player ${g.player.tiles}", g.player.tiles > before + 1000)
        assertTrue(bot.tiles < botBefore - 1000)
    }

    @Test
    fun buildRules() {
        val g = Game(seed = 2, botCount = 0)
        val mine = g.owner.indexOfFirst { it == PLAYER }
        val wild = g.owner.indexOfFirst { it == NEUTRAL }
        assertNotNull(g.build(PLAYER, BuildType.CITY, mine)) // no gold yet
        g.player.gold = 10_000.0
        assertNotNull(g.build(PLAYER, BuildType.CITY, wild))
        assertNull(g.build(PLAYER, BuildType.CITY, mine))
        assertEquals(8000.0, g.player.gold, 0.001)
        assertEquals(4000.0, g.player.cost(BuildType.CITY), 0.001) // second one costs double
    }

    @Test
    fun formatsLikeTheHud() {
        assertEquals("950", fmt(950.0))
        assertEquals("55.4K", fmt(55_400.0))
        assertEquals("124K", fmt(124_000.0))
        assertEquals("1.50M", fmt(1_500_000.0))
    }
}
