package com.shitdroid.roundtable.server

import com.shitdroid.roundtable.protocol.WW_VOTE_SKIP
import com.shitdroid.roundtable.protocol.WwActionKind
import com.shitdroid.roundtable.protocol.WwNoteKind
import com.shitdroid.roundtable.protocol.WwPhase
import com.shitdroid.roundtable.protocol.WwRole
import com.shitdroid.roundtable.protocol.WwSide
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WerewolfMatchTest {
    /** Acts and then reads the result, as a player would, so the night moves on. */
    private fun WerewolfMatch.actAndRead(seatId: String, targets: List<String>): String? {
        val error = submitAction(seatId, targets)
        if (error == null) acknowledge(seatId)
        return error
    }

    private fun fixedDeal(count: Int): WerewolfMatch = WerewolfMatch(shuffle = { it }).also {
        assertTrue(it.startMatch((1..count).map { n -> "s$n" }))
    }

    /** Three players with no night actions, plus one Werewolf in the center. */
    private fun noActionMatch(): WerewolfMatch = WerewolfMatch(shuffle = { it }).also { match ->
        assertTrue(
            match.setDeck(
                listOf(
                    WwRole.TANNER, WwRole.VILLAGER, WwRole.VILLAGER,
                    WwRole.WEREWOLF, WwRole.SEER, WwRole.SEER,
                ),
                3,
            ),
        )
        assertTrue(match.startMatch(listOf("s1", "s2", "s3")))
    }

    @Test
    fun defaultDeckFitsEveryPlayerCount() {
        for (count in 3..10) {
            val roles = WerewolfMatch.defaultDeckFor(count)
            assertEquals(count + 3, roles.size, "count=$count")
            val wolves = roles.count { it == WwRole.WEREWOLF }
            assertTrue(wolves >= 1, "count=$count")
            assertTrue(wolves < count, "count=$count")
            assertTrue(WwRole.SEER in roles, "count=$count")
        }
        assertEquals(
            listOf(
                WwRole.WEREWOLF, WwRole.SEER, WwRole.VILLAGER,
                WwRole.TANNER, WwRole.ROBBER, WwRole.TROUBLEMAKER,
            ),
            WerewolfMatch.defaultDeckFor(3),
        )
        val ids = WerewolfMatch.catalog.map { it.id }
        assertEquals(ids.size, ids.distinct().size)
        assertTrue(WwRole.DRUNK in ids)
        assertTrue(WwRole.TANNER in ids)
    }

    @Test
    fun startedMatchNeedsThreePlayers() {
        val match = WerewolfMatch(shuffle = { it })
        assertFalse(match.startMatch(listOf("s1", "s2")))
        assertEquals(WwPhase.LOBBY, match.phase)
        assertTrue(match.startMatch(listOf("s1", "s2", "s3")))
        assertEquals(WwPhase.NIGHT, match.phase)
        assertEquals(1, match.roundNumber)
        assertEquals(3, match.viewFor("s1").centerCount)
    }

    @Test
    fun nightActionsArePrivateAndVillageWinsOnWerewolfVote() {
        // 5 players: s1 wolf, s2 seer, s3 robber, s4 troublemaker, s5 villager.
        val match = fixedDeal(5)
        // The lone Werewolf acts first and skips the center look.
        assertEquals(WwRole.WEREWOLF, match.viewFor("s3").nightStep)
        assertNull(match.viewFor("s3").pendingAction)
        assertNull(match.actAndRead("s1", emptyList()))

        assertEquals(WwRole.SEER, match.viewFor("s3").nightStep)
        assertNull(match.viewFor("s3").pendingAction)
        assertEquals(
            listOf(WwActionKind.INSPECT_ONE, WwActionKind.INSPECT_TWO_CENTER),
            match.viewFor("s2").pendingAction?.modes?.map { it.kind },
        )
        assertEquals("You cannot act now.", match.submitAction("s3", emptyList()))

        // Only the Seer can act now.
        assertEquals("Choose one player or two center cards.", match.submitAction("s2", listOf("s2")))
        assertNull(match.actAndRead("s2", listOf("s1")))
        val seerView = match.viewFor("s2")
        val seerNote = seerView.notes.firstOrNull { it.kind == WwNoteKind.SAW_ROLE }
        assertNotNull(seerNote)
        assertEquals(WwRole.WEREWOLF, seerNote.role)
        assertEquals("s1", seerNote.seatId)
        assertTrue(match.viewFor("s3").notes.isEmpty())
        assertEquals(WwRole.ROBBER, match.viewFor("s2").nightStep)

        // Robber does not swap.
        assertNull(match.viewFor("s4").pendingAction)
        assertEquals(WwActionKind.SWAP_SELF_OTHER, match.viewFor("s3").pendingAction?.modes?.single()?.kind)
        assertNull(match.actAndRead("s3", emptyList()))
        assertEquals(WwRole.ROBBER, match.viewFor("s3").role)
        assertEquals(WwRole.TROUBLEMAKER, match.viewFor("s3").nightStep)

        // Troublemaker swaps s1 and s5. Neither is told.
        assertNull(match.actAndRead("s4", listOf("s1", "s5")))
        assertEquals(WwPhase.DISCUSSION, match.viewFor("s1").phase)
        assertNull(match.viewFor("s1").nightStep)
        assertEquals(WwRole.WEREWOLF, match.viewFor("s1").role)
        assertEquals(WwRole.VILLAGER, match.viewFor("s5").role)
        assertEquals(WwRole.TROUBLEMAKER, match.viewFor("s4").role)
        // Secrets stay hidden from watchers and the host view (viewer null).
        assertNull(match.viewFor(null).role)
        assertTrue(match.viewFor(null).finalRoles.isEmpty())
        assertTrue(match.viewFor(null).notes.isEmpty())
        // The dealt lone Werewolf is told so at night. The Troublemaker records the swap for themself only.
        assertEquals(listOf(WwNoteKind.LONE_WEREWOLF), match.viewFor("s1").notes.map { it.kind })
        assertEquals(listOf(WwNoteKind.SWAPPED_TWO), match.viewFor("s4").notes.map { it.kind })
        assertTrue(match.viewFor("s2").notes.none { it.kind == WwNoteKind.TEAMMATE })

        assertTrue(match.startVote())
        assertEquals(WwPhase.VOTE, match.viewFor("s1").phase)
        assertNull(match.vote("s1", "s2"))
        assertNull(match.vote("s2", "s5"))
        assertNull(match.vote("s3", "s5"))
        assertEquals(WwPhase.VOTE, match.phase)
        assertEquals(setOf("s1", "s2", "s3"), match.viewFor("s4").votedSeatIds.toSet())
        assertNull(match.vote("s4", "s5"))
        // Last vote resolves the match. s5 now holds the Werewolf card.
        assertEquals(WwPhase.VOTE, match.phase)
        assertNull(match.vote("s5", "s2"))

        val revealed = match.viewFor("s1")
        assertEquals(WwPhase.REVEALED, revealed.phase)
        assertEquals(WwSide.VILLAGE, revealed.winningSide)
        assertEquals("s5", revealed.eliminatedSeatId)
        assertEquals(setOf("s1", "s2", "s3", "s4"), revealed.winnerSeatIds.toSet())
        assertEquals(WwRole.WEREWOLF, revealed.finalRoles.first { it.seatId == "s5" }.role)
        assertEquals(5, revealed.votes.size)
        assertEquals("s5", revealed.votes.first { it.voterSeatId == "s4" }.targetSeatId)
        assertTrue(revealed.notes.isEmpty())
        assertNull(match.viewFor(null).role)
        assertEquals(WwSide.VILLAGE, match.viewFor(null).winningSide)
    }

    @Test
    fun robberSwapChangesRoleAndInsomniacSeesFinalCard() {
        // 7 players: s1 wolf, s2 wolf, s3 seer, s4 robber, s5 troublemaker, s6 insomniac, s7 villager.
        val match = fixedDeal(7)
        val wolfNotes = match.viewFor("s1").notes.filter { it.kind == WwNoteKind.TEAMMATE }
        assertEquals(listOf("s2"), wolfNotes.map { it.seatId })
        assertEquals(
            listOf("s1"),
            match.viewFor("s2").notes.filter { it.kind == WwNoteKind.TEAMMATE }.map { it.seatId },
        )
        assertNull(match.viewFor(null).role)

        assertNull(match.actAndRead("s3", listOf("s1")))
        assertNull(match.actAndRead("s4", listOf("s7")))
        // The Robber learns the new card. The villager is not told.
        assertEquals(WwRole.VILLAGER, match.viewFor("s4").role)
        assertEquals(
            WwRole.VILLAGER,
            match.viewFor("s4").notes.first { it.kind == WwNoteKind.ROBBED }.role,
        )
        assertEquals("s7", match.viewFor("s4").notes.first { it.kind == WwNoteKind.ROBBED }.seatId)
        assertEquals(WwRole.VILLAGER, match.viewFor("s7").role)
        assertTrue(match.viewFor("s7").notes.isEmpty())
        // Troublemaker does not swap.
        assertNull(match.actAndRead("s5", emptyList()))
        assertEquals(WwPhase.DISCUSSION, match.phase)
        // The Insomniac sees their own final card after all swaps.
        assertEquals(
            WwRole.INSOMNIAC,
            match.viewFor("s6").notes.first { it.kind == WwNoteKind.YOUR_CARD }.role,
        )
        assertTrue(match.viewFor("s1").notes.none { it.kind == WwNoteKind.YOUR_CARD })
        // Invalid actions are refused after the night ends.
        assertEquals("It is not night.", match.submitAction("s3", listOf("s1")))
        assertTrue(match.startVote())
        assertNull(match.vote("s1", "s2"))
        assertNull(match.vote("s2", "s1"))
        assertNull(match.vote("s3", "s1"))
        assertNull(match.vote("s4", "s2"))
        assertNull(match.vote("s5", "s3"))
        assertNull(match.vote("s6", "s4"))
        assertNull(match.vote("s7", "s5"))
        val revealed = match.viewFor("s7")
        // Top vote is a tie between s1 and s2: nobody is out, so Werewolves win.
        assertEquals(WwPhase.REVEALED, revealed.phase)
        assertEquals(WwSide.WEREWOLF, revealed.winningSide)
        assertNull(revealed.eliminatedSeatId)
        assertEquals(setOf("s1", "s2"), revealed.winnerSeatIds.toSet())
        assertEquals(WwRole.ROBBER, revealed.finalRoles.first { it.seatId == "s7" }.role)
        assertEquals(WwRole.VILLAGER, revealed.finalRoles.first { it.seatId == "s4" }.role)
    }

    @Test
    fun disconnectedRoleHoldersAreSkippedAndMissingVotesAbstain() {
        val match = fixedDeal(5)
        // The lone Werewolf skips the center look.
        assertNull(match.actAndRead("s1", emptyList()))
        // Seer and Robber are gone; the Troublemaker is still connected.
        match.skipUnavailable(setOf("s1", "s4", "s5"))
        assertEquals(WwRole.TROUBLEMAKER, match.viewFor("s4").nightStep)
        assertEquals(WwActionKind.SWAP_TWO_OTHERS, match.viewFor("s4").pendingAction?.modes?.single()?.kind)
        assertNull(match.actAndRead("s4", listOf("s1", "s5")))
        assertEquals(WwPhase.DISCUSSION, match.phase)
        assertTrue(match.startVote())
        assertNull(match.vote("s3", "s5"))
        // Finish early: only one vote is in, so s5 (now the Werewolf) is out and the village wins.
        assertTrue(match.finishVote())
        val revealed = match.viewFor("s3")
        assertEquals(WwSide.VILLAGE, revealed.winningSide)
        assertEquals("s5", revealed.eliminatedSeatId)
        assertEquals(setOf("s1", "s2", "s3", "s4"), revealed.winnerSeatIds.toSet())
        assertEquals("The village wins!", revealed.outcomeTitle)
        assertEquals("A Werewolf was voted out, so every village player wins.", revealed.outcomeDetail)
        assertNull(revealed.votes.first { it.voterSeatId == "s5" }.targetSeatId)
    }

    @Test
    fun voteRulesRejectBadTargetsAndAllowSkip() {
        val match = fixedDeal(3)
        assertNull(match.actAndRead("s1", emptyList()))
        assertNull(match.actAndRead("s2", listOf("s1")))
        assertEquals(WwPhase.DISCUSSION, match.phase)
        assertEquals("The vote is not open.", match.vote("s1", "s2"))
        assertTrue(match.startVote())
        val match2 = fixedDeal(3)
        assertNull(match2.actAndRead("s1", emptyList()))
        assertNull(match2.actAndRead("s2", listOf("s1")))
        assertTrue(match2.startVote())
        assertEquals("You cannot vote for yourself.", match2.vote("s1", "s1"))
        assertEquals("Choose a player in this match.", match2.vote("s1", "s9"))
        assertNull(match2.vote("s1", null))
        assertEquals(WW_VOTE_SKIP, match2.viewFor("s1").myVoteTargetId)
        assertNull(match2.vote("s1", "s2"))
        assertEquals("s2", match2.viewFor("s1").myVoteTargetId)
    }

    @Test
    fun snapshotRestoresMidNightAndReveal() {
        val match = fixedDeal(5)
        assertNull(match.actAndRead("s1", emptyList()))
        assertNull(match.actAndRead("s2", listOf("s1")))
        val saved = match.snapshot()
        val restored = WerewolfMatch(shuffle = { it })
        restored.restore(saved)
        assertEquals(WwRole.ROBBER, restored.viewFor("s3").nightStep)
        assertEquals(
            WwRole.WEREWOLF,
            restored.viewFor("s2").notes.first { it.kind == WwNoteKind.SAW_ROLE }.role,
        )
        assertEquals(WwActionKind.SWAP_SELF_OTHER, restored.viewFor("s3").pendingAction?.modes?.single()?.kind)
        assertNull(restored.actAndRead("s3", emptyList()))
        assertNull(restored.actAndRead("s4", listOf("s1", "s5")))
        assertTrue(restored.startVote())
        assertTrue(restored.finishVote())
        val finalSaved = restored.snapshot()
        val finalRestored = WerewolfMatch(shuffle = { it }).also { it.restore(finalSaved) }
        assertEquals(WwPhase.REVEALED, finalRestored.viewFor("s1").phase)
        assertEquals(WwSide.WEREWOLF, finalRestored.viewFor("s1").winningSide)
    }

    @Test
    fun removingPlayersCanResetTheMatch() {
        val match = fixedDeal(5)
        assertNull(match.actAndRead("s1", emptyList()))
        assertNull(match.actAndRead("s2", listOf("s1")))
        assertTrue(match.removeSeat("s3"))
        // The Robber left, so the Troublemaker is next.
        assertEquals(WwRole.TROUBLEMAKER, match.viewFor("s4").nightStep)
        assertTrue(match.removeSeat("s4"))
        // Three players remain: the night ends and discussion starts.
        assertEquals(WwPhase.DISCUSSION, match.phase)
        assertTrue(match.removeSeat("s5"))
        assertEquals(WwPhase.LOBBY, match.phase)
        assertTrue(match.viewFor("s1").activeSeatIds.isEmpty())
    }

    @Test
    fun drunkSwapsWithCenterCardWithoutSeeingIt() {
        val match = WerewolfMatch(shuffle = { it })
        assertTrue(
            match.setDeck(
                listOf(
                    WwRole.WEREWOLF, WwRole.DRUNK, WwRole.VILLAGER,
                    WwRole.SEER, WwRole.ROBBER, WwRole.TROUBLEMAKER,
                ),
                3,
            ),
        )
        assertTrue(match.startMatch(listOf("s1", "s2", "s3")))
        // s1 wolf, s2 drunk, s3 villager, center:0 seer, center:1 robber, center:2 troublemaker.
        val wolfAction = match.viewFor("s1").pendingAction
        assertNotNull(wolfAction)
        assertEquals(WwActionKind.INSPECT_CENTER, wolfAction.modes.single().kind)
        assertNull(match.actAndRead("s1", emptyList()))
        assertEquals(listOf(WwNoteKind.LONE_WEREWOLF), match.viewFor("s1").notes.map { it.kind })

        assertEquals(WwRole.DRUNK, match.viewFor("s2").nightStep)
        val action = match.viewFor("s2").pendingAction
        assertNotNull(action)
        val mode = action.modes.single()
        assertEquals(WwActionKind.SWAP_CENTER, mode.kind)
        assertEquals(listOf("center:0", "center:1", "center:2"), mode.targets.map { it.id })
        assertEquals("Left card", mode.targets.first().label)
        assertNull(match.viewFor("s3").pendingAction)

        assertEquals("Choose a center card.", match.submitAction("s2", listOf("s1")))
        assertNull(match.actAndRead("s2", listOf("center:0")))
        assertEquals(WwPhase.DISCUSSION, match.phase)
        // The Drunk does not look at the new card. They only record which card they swapped with.
        assertEquals(WwRole.DRUNK, match.viewFor("s2").role)
        assertEquals(listOf(WwNoteKind.SWAPPED_CENTER), match.viewFor("s2").notes.map { it.kind })
        assertNull(match.viewFor("s2").notes.single().role)

        assertTrue(match.startVote())
        assertTrue(match.finishVote())
        val revealed = match.viewFor("s1")
        assertEquals(WwSide.WEREWOLF, revealed.winningSide)
        assertEquals(WwRole.SEER, revealed.finalRoles.first { it.seatId == "s2" }.role)
        assertEquals(listOf(WwRole.DRUNK, WwRole.ROBBER, WwRole.TROUBLEMAKER), revealed.finalCenterRoles)
    }

    @Test
    fun hostDeckMustBeValidAndMatchThePlayerCount() {
        val match = WerewolfMatch(shuffle = { it })
        assertFalse(match.setDeck(List(6) { WwRole.VILLAGER }, 3))
        assertFalse(match.setDeck(listOf(WwRole.WEREWOLF, WwRole.SEER), 3))
        assertFalse(
            match.setDeck(
                listOf(
                    WwRole.WEREWOLF, WwRole.SEER, WwRole.VILLAGER,
                    WwRole.DRUNK, WwRole.ROBBER, WwRole.TROUBLEMAKER,
                ),
                4,
            ),
        )
        assertFalse(
            match.setDeck(
                listOf(
                    WwRole.WEREWOLF, WwRole.SEER, WwRole.VILLAGER,
                    WwRole.DRUNK, WwRole.ROBBER, "NOPE",
                ),
                3,
            ),
        )

        // Four player cards chosen, but only three players joined.
        assertTrue(
            match.setDeck(
                listOf(
                    WwRole.WEREWOLF, WwRole.SEER, WwRole.VILLAGER, WwRole.DRUNK,
                    WwRole.ROBBER, WwRole.TROUBLEMAKER, WwRole.INSOMNIAC,
                ),
                3,
            ),
        )
        assertFalse(match.startMatch(listOf("s1", "s2", "s3")))

        // Three player cards plus three center cards fit three players.
        assertTrue(
            match.setDeck(
                listOf(
                    WwRole.WEREWOLF, WwRole.SEER, WwRole.DRUNK,
                    WwRole.VILLAGER, WwRole.ROBBER, WwRole.TROUBLEMAKER,
                ),
                3,
            ),
        )
        assertTrue(match.startMatch(listOf("s1", "s2", "s3")))
        assertEquals(3, match.viewFor("s1").centerCount)
        assertEquals(listOf("s1", "s2", "s3"), match.viewFor("s1").activeSeatIds)
        assertTrue(match.viewFor("s1").roleCatalog.any { it.id == WwRole.DRUNK })
        assertTrue(match.viewFor("s1").roleCatalog.any { it.id == WwRole.TANNER })
    }

    @Test
    fun loneWerewolfMayLookAtOneCenterCard() {
        val match = WerewolfMatch(shuffle = { it })
        // s1 wolf, s2 villager, s3 villager, center:0..2 seer, seer, villager.
        assertTrue(
            match.setDeck(
                listOf(
                    WwRole.WEREWOLF, WwRole.VILLAGER, WwRole.VILLAGER,
                    WwRole.SEER, WwRole.SEER, WwRole.VILLAGER,
                ),
                3,
            ),
        )
        assertTrue(match.startMatch(listOf("s1", "s2", "s3")))
        val action = match.viewFor("s1").pendingAction
        assertNotNull(action)
        assertTrue(action.allowSkip)
        assertEquals("Do not look", action.skipLabel)
        val mode = action.modes.single()
        assertEquals(WwActionKind.INSPECT_CENTER, mode.kind)
        assertEquals(listOf("center:0", "center:1", "center:2"), mode.targets.map { it.id })
        assertNull(match.viewFor("s2").pendingAction)

        assertEquals("Choose a center card.", match.submitAction("s1", listOf("s2")))
        assertNull(match.actAndRead("s1", listOf("center:1")))
        assertEquals(WwPhase.DISCUSSION, match.phase)
        val note = match.viewFor("s1").notes.single { it.kind == WwNoteKind.SAW_ROLE }
        assertEquals("Middle card", note.label)
        assertEquals(WwRole.SEER, note.role)
        assertTrue(match.viewFor("s2").notes.isEmpty())
    }

    @Test
    fun twoWerewolvesDoNotLookAtCenterCards() {
        val match = WerewolfMatch(shuffle = { it })
        // s1 wolf, s2 wolf, s3 villager, three center cards. No role acts.
        assertTrue(
            match.setDeck(
                listOf(
                    WwRole.WEREWOLF, WwRole.WEREWOLF, WwRole.VILLAGER,
                    WwRole.SEER, WwRole.SEER, WwRole.SEER,
                ),
                3,
            ),
        )
        assertTrue(match.startMatch(listOf("s1", "s2", "s3")))
        assertEquals(WwPhase.DISCUSSION, match.phase)
        assertNull(match.viewFor("s1").pendingAction)
        assertEquals(
            listOf("s2"),
            match.viewFor("s1").notes.filter { it.kind == WwNoteKind.TEAMMATE }.map { it.seatId },
        )
    }

    @Test
    fun seerCanLookAtTwoCenterCards() {
        val match = WerewolfMatch(shuffle = { it })
        // s1 wolf, s2 wolf, s3 seer, three center cards.
        assertTrue(
            match.setDeck(
                listOf(
                    WwRole.WEREWOLF, WwRole.WEREWOLF, WwRole.SEER,
                    WwRole.VILLAGER, WwRole.VILLAGER, WwRole.VILLAGER,
                ),
                3,
            ),
        )
        assertTrue(match.startMatch(listOf("s1", "s2", "s3")))
        val action = match.viewFor("s3").pendingAction
        assertNotNull(action)
        assertEquals(
            listOf(WwActionKind.INSPECT_ONE, WwActionKind.INSPECT_TWO_CENTER),
            action.modes.map { it.kind },
        )
        val centerMode = action.modes.first { it.kind == WwActionKind.INSPECT_TWO_CENTER }
        assertEquals(listOf("center:0", "center:1", "center:2"), centerMode.targets.map { it.id })
        assertEquals(2, centerMode.choose)

        assertEquals("Choose one player or two center cards.", match.submitAction("s3", listOf("center:0")))
        assertNull(match.actAndRead("s3", listOf("center:0", "center:1")))
        assertEquals(WwPhase.DISCUSSION, match.phase)
        val notes = match.viewFor("s3").notes.filter { it.kind == WwNoteKind.SAW_ROLE }
        assertEquals(listOf("Left card", "Middle card"), notes.map { it.label })
        assertTrue(notes.all { it.role == WwRole.VILLAGER })
    }

    @Test
    fun deckAlwaysNeedsThreeCenterCards() {
        val match = WerewolfMatch(shuffle = { it })
        assertFalse(match.setDeck(listOf(WwRole.WEREWOLF, WwRole.DRUNK, WwRole.VILLAGER), 0))
        assertFalse(
            match.setDeck(
                listOf(
                    WwRole.WEREWOLF, WwRole.DRUNK, WwRole.VILLAGER,
                    WwRole.SEER, WwRole.SEER, WwRole.SEER,
                ),
                2,
            ),
        )
        assertFalse(
            match.setDeck(
                listOf(WwRole.WEREWOLF, WwRole.DRUNK, WwRole.VILLAGER, WwRole.SEER, WwRole.SEER),
                3,
            ),
        )
        val default = WerewolfMatch(shuffle = { it })
        assertTrue(default.startMatch(listOf("s1", "s2", "s3")))
        assertEquals(3, default.viewFor("s1").centerCount)
    }

    @Test
    fun tannerWinsWhenVotedOut() {
        val match = noActionMatch()
        // s1 Tanner, s2 and s3 villagers. The Werewolf is in the center.
        assertEquals(WwPhase.DISCUSSION, match.phase)
        assertTrue(match.startVote())
        assertNull(match.vote("s1", "s2"))
        assertNull(match.vote("s2", "s1"))
        assertNull(match.vote("s3", "s1"))
        val revealed = match.viewFor("s1")
        assertEquals(WwSide.TANNER, revealed.winningSide)
        assertEquals("s1", revealed.eliminatedSeatId)
        assertEquals(listOf("s1"), revealed.winnerSeatIds)
        assertEquals("The Tanner wins!", revealed.outcomeTitle)
        assertEquals("The Tanner wins alone.", revealed.outcomeDetail)
    }

    @Test
    fun tannerBeatsWerewolvesWhenVotedOut() {
        val match = WerewolfMatch(shuffle = { it })
        // s1 Tanner, s2 Werewolf, s3 Villager, three center Villagers.
        assertTrue(
            match.setDeck(
                listOf(
                    WwRole.TANNER, WwRole.WEREWOLF, WwRole.VILLAGER,
                    WwRole.VILLAGER, WwRole.VILLAGER, WwRole.VILLAGER,
                ),
                3,
            ),
        )
        assertTrue(match.startMatch(listOf("s1", "s2", "s3")))
        assertNull(match.actAndRead("s2", emptyList()))
        assertTrue(match.startVote())
        assertNull(match.vote("s1", "s2"))
        assertNull(match.vote("s2", "s1"))
        assertNull(match.vote("s3", "s1"))
        val revealed = match.viewFor("s1")
        assertEquals(WwSide.TANNER, revealed.winningSide)
        assertEquals(listOf("s1"), revealed.winnerSeatIds)
    }

    @Test
    fun noWerewolfSkipMajorityGivesVillageWin() {
        val match = noActionMatch()
        assertTrue(match.startVote())
        assertNull(match.vote("s1", null))
        assertNull(match.vote("s2", null))
        assertNull(match.vote("s3", "s2"))
        val revealed = match.viewFor("s1")
        assertEquals(WwSide.VILLAGE, revealed.winningSide)
        assertNull(revealed.eliminatedSeatId)
        assertEquals(setOf("s2", "s3"), revealed.winnerSeatIds.toSet())
        assertEquals("The village wins!", revealed.outcomeTitle)
        assertEquals(
            "No player holds a Werewolf card and no one was voted out, so every village player wins.",
            revealed.outcomeDetail,
        )
        assertEquals(WW_VOTE_SKIP, revealed.votes.first { it.voterSeatId == "s1" }.targetSeatId)
    }

    @Test
    fun noWerewolfAndPlayerVotedOutMakesVillageLose() {
        val match = noActionMatch()
        assertTrue(match.startVote())
        assertNull(match.vote("s1", "s2"))
        assertNull(match.vote("s2", "s3"))
        assertNull(match.vote("s3", "s2"))
        val revealed = match.viewFor("s1")
        assertEquals(WwSide.WEREWOLF, revealed.winningSide)
        assertEquals("s2", revealed.eliminatedSeatId)
        assertTrue(revealed.winnerSeatIds.isEmpty())
        assertEquals("The village loses!", revealed.outcomeTitle)
        assertEquals(
            "No player holds a Werewolf card and someone was voted out, so the village loses and no one scores.",
            revealed.outcomeDetail,
        )
    }

    @Test
    fun skipMajorityWithWerewolfGivesWerewolfWin() {
        val match = WerewolfMatch(shuffle = { it })
        // s1 Villager, s2 Werewolf, s3 Villager, three center Villagers.
        assertTrue(
            match.setDeck(
                listOf(
                    WwRole.VILLAGER, WwRole.WEREWOLF, WwRole.VILLAGER,
                    WwRole.VILLAGER, WwRole.VILLAGER, WwRole.VILLAGER,
                ),
                3,
            ),
        )
        assertTrue(match.startMatch(listOf("s1", "s2", "s3")))
        assertNull(match.actAndRead("s2", emptyList()))
        assertTrue(match.startVote())
        assertNull(match.vote("s1", null))
        assertNull(match.vote("s2", null))
        assertNull(match.vote("s3", "s2"))
        val revealed = match.viewFor("s1")
        assertEquals(WwSide.WEREWOLF, revealed.winningSide)
        assertNull(revealed.eliminatedSeatId)
        assertEquals(listOf("s2"), revealed.winnerSeatIds)
        assertEquals("The Werewolves win!", revealed.outcomeTitle)
        assertEquals("No single Werewolf was voted out, so every Werewolf wins.", revealed.outcomeDetail)
    }

    @Test
    fun nightWaitsUntilTheActorHasReadTheirResult() {
        // 5 players: s1 wolf, s2 seer, s3 robber, s4 troublemaker, s5 villager.
        val match = fixedDeal(5)
        assertNull(match.submitAction("s1", emptyList()))
        assertNull(match.submitAction("s2", listOf("s1")))
        // The Seer must read first. Nobody else gets a turn and the day does not start.
        assertEquals(WwPhase.NIGHT, match.phase)
        assertEquals(listOf("s2"), match.viewFor("s3").waitingOn)
        assertNull(match.viewFor("s3").pendingAction)
        assertEquals("Wait for the night to move on.", match.submitAction("s3", emptyList()))
        val review = match.viewFor("s2").review
        assertEquals(WwRole.WEREWOLF, review.single().role)
        assertTrue(match.viewFor("s3").review.isEmpty())
        assertFalse(match.acknowledge("s3"))
        assertTrue(match.acknowledge("s2"))
        assertTrue(match.viewFor("s2").review.isEmpty())
        assertNotNull(match.viewFor("s3").pendingAction)
    }

    @Test
    fun leavingOrDisconnectingWhileReadingDoesNotStallTheNight() {
        val match = fixedDeal(5)
        assertNull(match.submitAction("s1", emptyList()))
        assertNull(match.submitAction("s2", listOf("s1")))
        match.skipUnavailable(setOf("s1", "s3", "s4", "s5"))
        assertEquals(emptyList(), match.viewFor("s3").waitingOn)
        assertNotNull(match.viewFor("s3").pendingAction)
    }

    @Test
    fun troublemakerAndRobberKeepPrivateNotesOfTheirSwaps() {
        val match = fixedDeal(5)
        assertNull(match.actAndRead("s1", emptyList()))
        assertNull(match.actAndRead("s2", listOf("s1")))
        assertNull(match.actAndRead("s3", listOf("s1")))
        // The Robber took the Werewolf card. They are a Werewolf now, but not told who else is.
        val robber = match.viewFor("s3")
        assertEquals(WwRole.WEREWOLF, robber.role)
        assertEquals(listOf(WwNoteKind.ROBBED), robber.notes.map { it.kind })
        assertTrue(robber.notes.none { it.kind == WwNoteKind.LONE_WEREWOLF || it.kind == WwNoteKind.TEAMMATE })
        assertNull(match.actAndRead("s4", listOf("s2", "s5")))
        val maker = match.viewFor("s4").notes.single()
        assertEquals(WwNoteKind.SWAPPED_TWO, maker.kind)
        assertEquals(setOf("s2", "s5"), setOf(maker.seatId, maker.otherSeatId))
        assertTrue(match.viewFor("s5").notes.isEmpty())
        // The robbed Werewolf still holds what they learned at night.
        assertEquals(listOf(WwNoteKind.LONE_WEREWOLF), match.viewFor("s1").notes.map { it.kind })
    }

    @Test
    fun timelineIsOnlyVisibleAfterTheRevealAndKeepsNightOrder() {
        val match = fixedDeal(5)
        assertNull(match.actAndRead("s1", emptyList()))
        assertNull(match.actAndRead("s2", listOf("s1")))
        assertNull(match.actAndRead("s3", listOf("s1")))
        assertNull(match.actAndRead("s4", listOf("s2", "s5")))
        assertEquals(WwPhase.DISCUSSION, match.phase)
        assertTrue(match.viewFor("s1").timeline.isEmpty())
        assertTrue(match.startVote())
        assertTrue(match.finishVote())
        val events = match.viewFor("s1").timeline
        assertEquals(
            listOf("DEALT", "WEREWOLVES", "SKIPPED", "LOOKED", "ROBBED", "SWAPPED_TWO"),
            events.map { it.kind },
        )
        assertEquals("s2", events[3].seatId)
        assertEquals(listOf(WwRole.WEREWOLF), events[3].seen)
        assertEquals(listOf(WwRole.WEREWOLF), events[4].seen)
        assertEquals(listOf("s2", "s5"), events[5].targets.map { it.id })
        // Every step carries the table as it stood afterward: the Robber's swap and the final layout.
        assertEquals(WwRole.ROBBER, events[0].cards.first { it.seatId == "s3" }.role)
        assertEquals(WwRole.WEREWOLF, events[4].cards.first { it.seatId == "s3" }.role)
        assertEquals(WwRole.ROBBER, events[4].cards.first { it.seatId == "s1" }.role)
        assertEquals(3, events[0].center.size)
        assertEquals(match.viewFor("s1").finalRoles, events.last().cards)
    }

    @Test
    fun lastDeckIsRememberedForTheNextMatch() {
        val match = WerewolfMatch(shuffle = { it })
        val deck = listOf(
            WwRole.WEREWOLF, WwRole.WEREWOLF, WwRole.SEER,
            WwRole.TANNER, WwRole.VILLAGER, WwRole.VILLAGER,
        )
        assertTrue(match.setDeck(deck, 3))
        assertTrue(match.startMatch(listOf("s1", "s2", "s3")))
        match.endMatch()
        assertEquals(WwPhase.LOBBY, match.phase)
        assertEquals(deck, match.viewFor("s1").deckRoles)
        assertTrue(match.startMatch(listOf("s1", "s2", "s3")))
        assertEquals(deck, match.viewFor("s1").deckRoles)
    }
}
