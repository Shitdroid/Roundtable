package com.shitdroid.roundtable.server

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LoveLetterMatchTest {
    private fun game(deck: List<Int>): LoveLetterMatch = LoveLetterMatch { deck }

    @Test
    fun cardCatalogCarriesRulesAndTargeting() {
        val match = game(LlCard.FULL_DECK)
        assertTrue(match.startMatch(listOf("a", "b")))
        val catalog = match.viewFor("a").cardCatalog
        assertEquals(8, catalog.size)
        val guard = catalog.first { it.value == LlCard.GUARD }
        assertEquals("Guard", guard.name)
        assertTrue(guard.needsTarget && guard.needsOpponent && guard.needsGuess)
        val prince = catalog.first { it.value == LlCard.PRINCE }
        assertTrue(prince.needsTarget && !prince.needsOpponent && !prince.needsGuess)
        val countess = catalog.first { it.value == LlCard.COUNTESS }
        assertEquals(listOf(LlCard.KING, LlCard.PRINCE), countess.forcedByHold)
    }

    @Test
    fun guardHitEliminatesTargetAndAwardsToken() {
        val match = game(LlCard.FULL_DECK)
        assertTrue(match.startMatch(listOf("a", "b")))
        assertEquals(listOf(1, 2), match.viewFor("a").hand)
        assertEquals(listOf(2), match.viewFor("b").hand)
        assertEquals(9, match.viewFor("a").deckCount)

        assertNull(match.play("a", LlCard.GUARD, "b", 2))

        val ended = match.viewFor("a")
        assertEquals(LlPhase.ROUND_OVER, ended.phase)
        assertEquals(listOf("a"), ended.roundWinnerSeatIds)
        assertEquals(1, ended.tokens["a"])
        assertEquals(0, ended.tokens["b"])
        assertTrue("b" in ended.eliminatedSeatIds)
        assertEquals(true, ended.lastPlay?.guardHit)
        // b's hand is discarded face up when eliminated.
        assertTrue(ended.discardPile.any { it.seatId == "b" && it.cardValue == 2 })

        assertTrue(match.nextRound())
        val next = match.viewFor("a")
        assertEquals(LlPhase.PLAYING, next.phase)
        assertEquals(2, next.roundNumber)
        assertEquals("a", next.turnSeatId)
        assertEquals(1, next.tokens["a"])
    }

    @Test
    fun countessMustBePlayedWhileHoldingKingOrPrince() {
        val deck = listOf(1, 1, 1, 1, 7, 2, 6, 1, 2, 3, 3, 4, 4, 5, 5, 8)
        val match = game(deck)
        assertTrue(match.startMatch(listOf("a", "b")))
        assertEquals(listOf(7, 6), match.viewFor("a").hand)

        val error = match.play("a", LlCard.KING, "b", null)
        assertNotNull(error)
        assertTrue(error.contains("Countess"))
        assertEquals(LlPhase.PLAYING, match.viewFor("a").phase)

        assertNull(match.play("a", LlCard.COUNTESS, null, null))
        val after = match.viewFor("a")
        assertEquals("b", after.turnSeatId)
        assertEquals(LlPhase.PLAYING, after.phase)
    }

    @Test
    fun princeDiscardsPrincessAndEliminatesTarget() {
        val deck = listOf(1, 1, 1, 1, 5, 8, 1, 2, 2, 3, 3, 4, 4, 5, 6, 7)
        val match = game(deck)
        assertTrue(match.startMatch(listOf("a", "b")))

        assertNull(match.play("a", LlCard.PRINCE, "b", null))
        val ended = match.viewFor("a")
        assertEquals(LlPhase.ROUND_OVER, ended.phase)
        assertEquals(listOf("a"), ended.roundWinnerSeatIds)
        assertEquals("b", ended.lastPlay?.eliminatedSeatId)
        assertEquals(LlCard.PRINCESS, ended.lastPlay?.discardedCardValue)
        assertEquals(false, ended.lastPlay?.drewReplacement)
        assertTrue("b" in ended.eliminatedSeatIds)
    }

    @Test
    fun baronComparesHandsAndEliminatesLowerCard() {
        val deck = listOf(1, 1, 1, 1, 3, 7, 2, 1, 2, 3, 4, 4, 5, 5, 6, 8)
        val match = game(deck)
        assertTrue(match.startMatch(listOf("a", "b")))

        assertNull(match.play("a", LlCard.BARON, "b", null))
        val ended = match.viewFor("a")
        assertEquals(LlPhase.ROUND_OVER, ended.phase)
        assertEquals(listOf("b"), ended.roundWinnerSeatIds)
        assertEquals(1, ended.tokens["b"])
        assertTrue("a" in ended.eliminatedSeatIds)
        val revealed = ended.lastPlay?.revealed.orEmpty().associate { it.seatId to it.cardValue }
        assertEquals(LlCard.PRIEST, revealed["a"])
        assertEquals(LlCard.COUNTESS, revealed["b"])
        // The losing hand was discarded face up.
        assertTrue(ended.discardPile.any { it.seatId == "a" && it.cardValue == LlCard.PRIEST })
    }

    @Test
    fun baronComparisonIsSecretFromEveryoneElse() {
        // hidden=Guard, a=Priest, b=Handmaid, c=Prince, a draws Baron.
        val deck = listOf(1, 2, 4, 5, 3, 1, 1, 1, 1, 1, 1, 1)
        val match = game(deck)
        assertTrue(match.startMatch(listOf("a", "b", "c")))
        assertTrue(LlCard.BARON in match.viewFor("a").hand)

        assertNull(match.play("a", LlCard.BARON, "b", null))

        assertEquals(2, match.viewFor("a").lastPlay?.revealed?.size)
        assertEquals(2, match.viewFor("b").lastPlay?.revealed?.size)
        assertTrue(match.viewFor("c").lastPlay?.revealed.orEmpty().isEmpty())
        assertTrue(match.viewFor(null).lastPlay?.revealed.orEmpty().isEmpty())
        // Everyone still learns who the Baron was played on and who is out.
        assertEquals("b", match.viewFor("c").lastPlay?.targetSeatId)
        assertEquals("a", match.viewFor("c").lastPlay?.eliminatedSeatId)
    }

    @Test
    fun handmaidProtectionBlocksTargetsAndEndsOnOwnTurn() {
        val deck = listOf(1, 1, 1, 1, 4, 2, 1, 2, 3, 3, 4, 5, 5, 6, 7, 8)
        val match = game(deck)
        assertTrue(match.startMatch(listOf("a", "b")))
        assertEquals(listOf(4, 1), match.viewFor("a").hand)

        assertNull(match.play("a", LlCard.HANDMAID, null, null))
        assertTrue("a" in match.viewFor("a").protectedSeatIds)
        assertEquals("b", match.viewFor("a").turnSeatId)
        assertEquals(listOf(2, 2), match.viewFor("b").hand)

        val blocked = match.play("b", LlCard.PRIEST, "a", null)
        assertNotNull(blocked)
        assertTrue(blocked.contains("Handmaid"))

        // No legal target: the card is discarded with no effect instead of locking the turn.
        assertNull(match.play("b", LlCard.PRIEST, null, null))
        val aTurn = match.viewFor("a")
        assertEquals("a", aTurn.turnSeatId)
        assertTrue(aTurn.protectedSeatIds.isEmpty())
        assertEquals(2, aTurn.hand.size)
        assertNull(aTurn.lastPlay?.targetSeatId)
    }

    @Test
    fun priestPeekIsPrivateAndClearedWhenRoundEnds() {
        val deck = listOf(1, 1, 1, 1, 2, 8, 1, 5, 2, 3, 3, 4, 4, 5, 6, 7)
        val match = game(deck)
        assertTrue(match.startMatch(listOf("a", "b")))
        assertNull(match.play("a", LlCard.PRIEST, "b", null))

        val peek = match.viewFor("a").peeks.single()
        assertEquals("b", peek.targetSeatId)
        assertEquals(LlCard.PRINCESS, peek.cardValue)
        assertTrue(match.viewFor("b").peeks.isEmpty())
        assertTrue(match.viewFor(null).peeks.isEmpty())
        assertTrue(match.viewFor(null).hand.isEmpty())

        // b draws the Prince and must play it on themself, discarding the Princess.
        assertEquals("b", match.viewFor("b").turnSeatId)
        assertNull(match.play("b", LlCard.PRINCE, "b", null))
        val ended = match.viewFor("a")
        assertEquals(LlPhase.ROUND_OVER, ended.phase)
        assertEquals(listOf("a"), ended.roundWinnerSeatIds)
        assertTrue(ended.peeks.isEmpty())
    }

    @Test
    fun matchUsesOfficialTargetsAndLimitsPlayToFour() {
        val match = game(LlCard.FULL_DECK)
        assertTrue(match.startMatch(listOf("a", "b", "c")))
        assertEquals(5, match.viewFor("a").tokenTarget)
        assertEquals(listOf("a", "b", "c"), match.viewFor("a").activeSeatIds)

        val four = game(LlCard.FULL_DECK)
        assertTrue(four.startMatch(listOf("a", "b", "c", "d", "e")))
        val view = four.viewFor("e")
        assertEquals(listOf("a", "b", "c", "d"), view.activeSeatIds)
        assertEquals(4, view.tokenTarget)
        assertTrue(view.hand.isEmpty())
        assertTrue(view.peeks.isEmpty())
        assertTrue(four.viewFor("a").hand.isNotEmpty())
    }

    @Test
    fun matchEndsWhenTokenTargetIsReached() {
        val deck = listOf(1, 1, 1, 1, 5, 8, 1, 2, 2, 3, 3, 4, 4, 5, 6, 7)
        var match = game(deck)
        assertTrue(match.startMatch(listOf("a", "b")))
        // Force the same winning setup until a reaches 7 tokens by restoring a snapshot with a fresh deck.
        repeat(7) { round ->
            if (round > 0) {
                // Re-deal the same deck by restoring a snapshot after the previous round started.
                val fresh = game(deck)
                assertTrue(fresh.startMatch(listOf("a", "b")))
                val snap = fresh.snapshot().copy(tokens = mapOf("a" to round, "b" to 0))
                match = game(deck)
                match.restore(snap)
            }
            assertEquals("a", match.viewFor("a").turnSeatId)
            assertNull(match.play("a", LlCard.PRINCE, "b", null))
        }
        val ended = match.viewFor("a")
        assertEquals(LlPhase.MATCH_OVER, ended.phase)
        assertEquals("a", ended.matchWinnerSeatId)
        assertEquals(7, ended.tokens["a"])
        assertTrue(!match.nextRound())
    }

    @Test
    fun autoPlayMakesALegalRandomMoveAndPassesTheTurn() {
        val deck = listOf(1, 1, 1, 1, 7, 2, 6, 1, 2, 3, 3, 4, 4, 5, 5, 8)
        val match = game(deck)
        assertTrue(match.startMatch(listOf("a", "b")))
        assertEquals(listOf(7, 6), match.viewFor("a").hand)

        // Only the Countess is legal while holding the King.
        assertNull(match.autoPlay("a", Random(1)))
        val after = match.viewFor("a")
        assertEquals(LlCard.COUNTESS, after.lastPlay?.cardValue)
        assertEquals("b", after.turnSeatId)
        assertEquals(LlPhase.PLAYING, after.phase)

        // A seat cannot auto play out of turn.
        assertNotNull(match.autoPlay("a", Random(1)))
    }

    @Test
    fun removingPlayerDuringRoundEliminatesThemAndPassesTheTurn() {
        val deck = listOf(1, 1, 1, 1, 4, 2, 1, 2, 3, 3, 4, 5, 5, 6, 7, 8)
        val match = game(deck)
        assertTrue(match.startMatch(listOf("a", "b", "c")))
        assertEquals("a", match.viewFor("a").turnSeatId)

        assertTrue(match.removeSeat("a"))
        val view = match.viewFor("b")
        assertEquals(LlPhase.PLAYING, view.phase)
        assertEquals("b", view.turnSeatId)
        assertTrue("a" in view.eliminatedSeatIds)
        assertTrue(view.hand.isNotEmpty())
    }

    @Test
    fun removingPlayerBetweenRoundsUpdatesTheMatchOrReturnsToLobby() {
        val base = game(LlCard.FULL_DECK)
        assertTrue(base.startMatch(listOf("a", "b", "c")))
        val roundOver = base.snapshot().copy(
            phase = LlPhase.ROUND_OVER,
            turnSeatId = null,
            roundWinnerSeatIds = listOf("a"),
            tokens = mapOf("a" to 1, "b" to 0, "c" to 0),
        )
        val match = game(LlCard.FULL_DECK)
        match.restore(roundOver)

        assertTrue(match.removeSeat("c"))
        val after = match.viewFor("a")
        assertEquals(LlPhase.ROUND_OVER, after.phase)
        assertEquals(listOf("a", "b"), after.activeSeatIds)

        assertTrue(match.removeSeat("b"))
        val lobby = match.viewFor("a")
        assertEquals(LlPhase.LOBBY, lobby.phase)
        assertTrue(lobby.activeSeatIds.isEmpty())
    }

    @Test
    fun snapshotRestoresHandsTurnAndPeekNotes() {
        val deck = listOf(1, 1, 1, 1, 2, 8, 1, 5, 2, 3, 3, 4, 4, 5, 6, 7)
        val match = game(deck)
        assertTrue(match.startMatch(listOf("a", "b")))
        assertNull(match.play("a", LlCard.PRIEST, "b", null))

        val restored = LoveLetterMatch { error("shuffle must not run on restore") }
        restored.restore(match.snapshot())

        val aView = restored.viewFor("a")
        assertEquals(LlPhase.PLAYING, aView.phase)
        assertEquals("b", aView.turnSeatId)
        assertEquals(LlCard.PRINCESS, aView.peeks.single().cardValue)
        assertEquals(listOf(8, 5), restored.viewFor("b").hand)
        assertNull(restored.play("b", LlCard.PRINCE, "b", null))
        assertEquals(LlPhase.ROUND_OVER, restored.viewFor("a").phase)
    }

}
