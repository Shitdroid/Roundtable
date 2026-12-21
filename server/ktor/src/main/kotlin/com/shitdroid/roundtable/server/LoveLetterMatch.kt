package com.shitdroid.roundtable.server

import com.shitdroid.roundtable.protocol.LL_MAX_PLAYERS
import com.shitdroid.roundtable.protocol.LlCardInfo
import com.shitdroid.roundtable.protocol.LlDiscardView
import com.shitdroid.roundtable.protocol.LlLastPlayView
import com.shitdroid.roundtable.protocol.LlPeekView
import com.shitdroid.roundtable.protocol.LlRevealedCard
import com.shitdroid.roundtable.protocol.LoveLetterView
import kotlin.random.Random
import kotlinx.serialization.Serializable

object LlPhase {
    const val LOBBY = "LOBBY"
    const val PLAYING = "PLAYING"
    const val ROUND_OVER = "ROUND_OVER"
    const val MATCH_OVER = "MATCH_OVER"
}

object LlCard {
    const val GUARD = 1
    const val PRIEST = 2
    const val BARON = 3
    const val HANDMAID = 4
    const val PRINCE = 5
    const val KING = 6
    const val COUNTESS = 7
    const val PRINCESS = 8

    val FULL_DECK: List<Int> = listOf(1, 1, 1, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 7, 8)

    /** Card names, rule text and targeting rules. The web client renders these. */
    val catalog: List<LlCardInfo> = listOf(
        LlCardInfo(
            value = GUARD,
            name = "Guard",
            text = "Guess another player’s card, from 2 to 8. If you are right, they are out.",
            needsTarget = true,
            needsOpponent = true,
            needsGuess = true,
        ),
        LlCardInfo(
            value = PRIEST,
            name = "Priest",
            text = "Privately look at another player’s hand. Your note stays until the round ends.",
            needsTarget = true,
            needsOpponent = true,
        ),
        LlCardInfo(
            value = BARON,
            name = "Baron",
            text = "Compare hands with another player. The lower card is out.",
            needsTarget = true,
            needsOpponent = true,
        ),
        LlCardInfo(
            value = HANDMAID,
            name = "Handmaid",
            text = "You are protected from other players’ cards until your next turn.",
        ),
        LlCardInfo(
            value = PRINCE,
            name = "Prince",
            text = "Choose a player. They discard their hand and draw a new card. If it was the Princess, they are out.",
            needsTarget = true,
        ),
        LlCardInfo(
            value = KING,
            name = "King",
            text = "Trade hands with another player.",
            needsTarget = true,
            needsOpponent = true,
        ),
        LlCardInfo(
            value = COUNTESS,
            name = "Countess",
            text = "No effect. You must play the Countess if you also hold the King or Prince.",
            forcedByHold = listOf(KING, PRINCE),
        ),
        LlCardInfo(
            value = PRINCESS,
            name = "Princess",
            text = "If you play or discard the Princess, you are out.",
        ),
    )
    private val byValue: Map<Int, LlCardInfo> = catalog.associateBy { it.value }

    fun info(value: Int): LlCardInfo = byValue[value] ?: LlCardInfo(value, "Card $value", "")

    fun name(value: Int): String = info(value).name

    /** The card that must be played now, if the hand holds a forced pair such as Countess and King. */
    fun forcedCardIn(hand: List<Int>): LlCardInfo? = catalog.firstOrNull { card ->
        card.value in hand && card.forcedByHold.any { other -> other in hand }
    }
}

@Serializable
data class LoveLetterSnapshot(
    val phase: String = LlPhase.LOBBY,
    val roundNumber: Int = 0,
    val activeOrder: List<String> = emptyList(),
    val tokens: Map<String, Int> = emptyMap(),
    val tokenTarget: Int = 7,
    val starterSeatId: String? = null,
    val turnSeatId: String? = null,
    val protectedSeatIds: List<String> = emptyList(),
    val eliminatedSeatIds: List<String> = emptyList(),
    val deck: List<Int> = emptyList(),
    val hiddenCard: Int? = null,
    val setAside: List<Int> = emptyList(),
    val hands: Map<String, List<Int>> = emptyMap(),
    val peekNotes: Map<String, Map<String, Int>> = emptyMap(),
    val discardPile: List<LlDiscardView> = emptyList(),
    val discardTotals: Map<String, Int> = emptyMap(),
    val lastPlay: LlLastPlayView? = null,
    val roundWinnerSeatIds: List<String> = emptyList(),
    val roundEndReason: String? = null,
    val revealedHands: List<LlRevealedCard> = emptyList(),
    val matchWinnerSeatId: String? = null,
)

/**
 * Rules engine for one Love Letter table. One instance holds lobby, current
 * round and match state. All methods run under RoomHub's mutex.
 */
class LoveLetterMatch(
    private val shuffle: (List<Int>) -> List<Int> = { it.shuffled() },
) {
    var phase: String = LlPhase.LOBBY
        private set
    var roundNumber: Int = 0
        private set
    var activeOrder: List<String> = emptyList()
        private set
    private val tokens = linkedMapOf<String, Int>()
    var tokenTarget: Int = 7
        private set
    var starterSeatId: String? = null
        private set
    var turnSeatId: String? = null
        private set
    private val protectedSeats = mutableSetOf<String>()
    private val eliminatedSeats = mutableSetOf<String>()
    private val deck = mutableListOf<Int>()
    private var hiddenCard: Int? = null
    private val setAside = mutableListOf<Int>()
    private val hands = linkedMapOf<String, MutableList<Int>>()
    private val peekNotes = linkedMapOf<String, MutableMap<String, Int>>()
    private val discardPile = mutableListOf<LlDiscardView>()
    private val discardTotals = mutableMapOf<String, Int>()
    private var lastPlay: LlLastPlayView? = null
    private var roundWinnerSeatIds: List<String> = emptyList()
    private var roundEndReason: String? = null
    private var revealedHands: List<LlRevealedCard> = emptyList()
    private var matchWinnerSeatId: String? = null

    fun resetToLobby() {
        phase = LlPhase.LOBBY
        roundNumber = 0
        activeOrder = emptyList()
        tokens.clear()
        tokenTarget = 7
        starterSeatId = null
        turnSeatId = null
        protectedSeats.clear()
        eliminatedSeats.clear()
        deck.clear()
        hiddenCard = null
        setAside.clear()
        hands.clear()
        peekNotes.clear()
        discardPile.clear()
        discardTotals.clear()
        lastPlay = null
        roundWinnerSeatIds = emptyList()
        roundEndReason = null
        revealedHands = emptyList()
        matchWinnerSeatId = null
    }

    /** Starts a match with the first [LL_MAX_PLAYERS] connected seats. Others watch. */
    fun startMatch(connectedSeatIds: List<String>): Boolean {
        if (phase != LlPhase.LOBBY) return false
        val participants = connectedSeatIds.take(LL_MAX_PLAYERS)
        if (participants.size < 2) return false
        resetToLobby()
        activeOrder = participants
        participants.forEach { tokens[it] = 0 }
        tokenTarget = when (participants.size) {
            2 -> 7
            3 -> 5
            else -> 4
        }
        matchWinnerSeatId = null
        starterSeatId = participants.first()
        startRound(participants.first())
        return true
    }

    /** Starts the next round after [ROUND_OVER]. The previous winner starts. */
    fun nextRound(): Boolean {
        if (phase != LlPhase.ROUND_OVER) return false
        val starter = starterSeatId?.takeIf { it in activeOrder } ?: activeOrder.first()
        startRound(starter)
        return true
    }

    private fun startRound(starter: String) {
        roundNumber += 1
        protectedSeats.clear()
        eliminatedSeats.clear()
        hands.clear()
        peekNotes.clear()
        discardPile.clear()
        discardTotals.clear()
        lastPlay = null
        roundWinnerSeatIds = emptyList()
        roundEndReason = null
        revealedHands = emptyList()
        setAside.clear()
        deck.clear()
        deck.addAll(shuffle(LlCard.FULL_DECK))
        hiddenCard = deck.removeAt(0)
        if (activeOrder.size == 2) {
            repeat(3) { setAside.add(deck.removeAt(0)) }
        }
        activeOrder.forEach { seat -> hands[seat] = mutableListOf(deck.removeAt(0)) }
        phase = LlPhase.PLAYING
        startTurn(starter)
    }

    private fun startTurn(seatId: String) {
        // Handmaid protection ends at the start of that player's next turn.
        protectedSeats.remove(seatId)
        turnSeatId = seatId
        if (deck.isEmpty()) {
            endByDeck()
            return
        }
        hands.getOrPut(seatId) { mutableListOf() }.add(deck.removeAt(0))
    }

    /**
     * Plays one card for [seatId]. Returns null on success, or a player-facing
     * error message. The caller checks [turnSeatId] through this method only.
     */
    fun play(seatId: String, cardValue: Int, targetSeatId: String?, guess: Int?): String? {
        if (phase != LlPhase.PLAYING) return "A round is not in play."
        if (turnSeatId != seatId) return "It is not your turn."
        if (seatId in eliminatedSeats) return "You are out of this round."
        val hand = hands[seatId] ?: return "You are not in this round."
        if (hand.none { it == cardValue }) return "That card is not in your hand."
        val card = LlCard.info(cardValue)
        val forced = LlCard.forcedCardIn(hand)
        if (forced != null && cardValue != forced.value) {
            val heldNames = forced.forcedByHold.map { LlCard.name(it) }.joinToString(" or ")
            return "You must play the ${forced.name} while you hold the $heldNames."
        }

        val needsOpponent = card.needsOpponent
        val needsTarget = card.needsTarget
        var target: String? = null
        if (needsTarget) {
            val legal = legalTargets(seatId, opponentsOnly = needsOpponent)
            val chosen = targetSeatId
            if (chosen == null) {
                // Official rule: if no player can be chosen, the card is discarded with no effect.
                if (legal.isNotEmpty()) return "Choose a target."
            } else if (chosen !in legal) {
                if (chosen !in activeOrder || chosen in eliminatedSeats) {
                    return "Choose a player still in the round."
                }
                if (needsOpponent && chosen == seatId) return "Choose another player."
                if (chosen in protectedSeats && chosen != seatId) {
                    return "That player is protected by the Handmaid."
                }
                return "Choose a valid target."
            } else {
                target = chosen
            }
        }
        if (card.needsGuess && target != null && (guess == null || guess !in 2..8)) {
            return "Guess a card value from 2 to 8."
        }

        hand.remove(cardValue)
        addDiscard(seatId, cardValue)

        when (cardValue) {
            LlCard.GUARD -> if (target == null) {
                lastPlay = LlLastPlayView(seatId, cardValue)
            } else {
                playGuard(seatId, target, guess!!)
            }
            LlCard.PRIEST -> if (target == null) {
                lastPlay = LlLastPlayView(seatId, cardValue)
            } else {
                peekNotes.getOrPut(seatId) { linkedMapOf() }[target] = hands[target]!!.first()
                lastPlay = LlLastPlayView(seatId, cardValue, targetSeatId = target)
            }
            LlCard.BARON -> if (target == null) {
                lastPlay = LlLastPlayView(seatId, cardValue)
            } else {
                playBaron(seatId, target)
            }
            LlCard.HANDMAID -> {
                protectedSeats.add(seatId)
                lastPlay = LlLastPlayView(seatId, cardValue)
            }
            LlCard.PRINCE -> playPrince(seatId, target!!)
            LlCard.KING -> if (target == null) {
                lastPlay = LlLastPlayView(seatId, cardValue)
            } else {
                val mine = hands[seatId]!!
                val theirs = hands[target]!!
                hands[seatId] = theirs
                hands[target] = mine
                lastPlay = LlLastPlayView(seatId, cardValue, targetSeatId = target)
            }
            LlCard.COUNTESS -> lastPlay = LlLastPlayView(seatId, cardValue)
            LlCard.PRINCESS -> {
                lastPlay = LlLastPlayView(seatId, cardValue, eliminatedSeatId = seatId)
                eliminate(seatId, discardHand = true)
            }
        }

        if (activeCount() == 1) {
            endByLastPlayer()
        } else if (deck.isEmpty()) {
            endByDeck()
        } else {
            startTurn(nextActiveAfter(seatId))
        }
        return null
    }

    private fun legalTargets(seatId: String, opponentsOnly: Boolean): List<String> = activeOrder.filter { id ->
        id !in eliminatedSeats &&
            !(opponentsOnly && id == seatId) &&
            !(id in protectedSeats && id != seatId)
    }

    private fun playGuard(seatId: String, target: String, guess: Int) {
        val targetCard = hands[target]?.firstOrNull()
        val hit = targetCard != null && targetCard == guess
        if (hit) eliminate(target, discardHand = true)
        lastPlay = LlLastPlayView(
            actorSeatId = seatId,
            cardValue = LlCard.GUARD,
            targetSeatId = target,
            guessedValue = guess,
            guardHit = hit,
            eliminatedSeatId = if (hit) target else null,
        )
    }

    private fun playBaron(seatId: String, target: String) {
        val mine = hands[seatId]!!.first()
        val theirs = hands[target]!!.first()
        var eliminated: String? = null
        if (mine < theirs) {
            eliminate(seatId, discardHand = true)
            eliminated = seatId
        } else if (theirs < mine) {
            eliminate(target, discardHand = true)
            eliminated = target
        }
        lastPlay = LlLastPlayView(
            actorSeatId = seatId,
            cardValue = LlCard.BARON,
            targetSeatId = target,
            revealed = listOf(LlRevealedCard(seatId, mine), LlRevealedCard(target, theirs)),
            eliminatedSeatId = eliminated,
        )
    }

    private fun playPrince(seatId: String, target: String) {
        val targetHand = hands[target]!!
        val discarded = targetHand.removeAt(0)
        addDiscard(target, discarded)
        var eliminated: String? = null
        var drew = false
        if (discarded == LlCard.PRINCESS) {
            eliminate(target, discardHand = false)
            eliminated = target
        } else {
            val nextCard = if (deck.isNotEmpty()) {
                deck.removeAt(0)
            } else {
                hiddenCard?.also { hiddenCard = null }
            }
            if (nextCard != null) {
                targetHand.add(nextCard)
                drew = true
            }
        }
        lastPlay = LlLastPlayView(
            actorSeatId = seatId,
            cardValue = LlCard.PRINCE,
            targetSeatId = target,
            eliminatedSeatId = eliminated,
            discardedCardValue = discarded,
            drewReplacement = drew,
        )
    }

    private fun addDiscard(seatId: String, cardValue: Int) {
        discardPile.add(LlDiscardView(seatId, cardValue))
        discardTotals[seatId] = (discardTotals[seatId] ?: 0) + cardValue
    }

    /** Removes [seatId] from the round. Their hand is discarded face up. */
    private fun eliminate(seatId: String, discardHand: Boolean) {
        if (discardHand) {
            val remaining = hands[seatId]
            if (remaining != null) {
                val cards = remaining.toList()
                remaining.clear()
                cards.forEach { addDiscard(seatId, it) }
            }
        }
        eliminatedSeats.add(seatId)
        protectedSeats.remove(seatId)
    }

    private fun activeCount(): Int = activeOrder.count { it !in eliminatedSeats }

    private fun nextActiveAfter(seatId: String): String {
        val start = activeOrder.indexOf(seatId)
        for (step in 1..activeOrder.size) {
            val candidate = activeOrder[(start + step) % activeOrder.size]
            if (candidate !in eliminatedSeats) return candidate
        }
        return seatId
    }

    private fun endByLastPlayer() {
        val survivor = activeOrder.first { it !in eliminatedSeats }
        roundWinnerSeatIds = listOf(survivor)
        roundEndReason = "LAST_PLAYER"
        finishRound()
    }

    private fun endByDeck() {
        val remaining = activeOrder.filter { it !in eliminatedSeats }
        val cards = remaining.associateWith { hands[it]?.firstOrNull() ?: 0 }
        revealedHands = remaining.map { LlRevealedCard(it, cards[it] ?: 0) }
        val highest = cards.values.maxOrNull() ?: 0
        var tied = remaining.filter { cards[it] == highest }
        if (tied.size > 1) {
            val topDiscard = tied.maxOf { discardTotals[it] ?: 0 }
            val byDiscard = tied.filter { (discardTotals[it] ?: 0) == topDiscard }
            if (byDiscard.isNotEmpty()) tied = byDiscard
        }
        roundWinnerSeatIds = tied
        roundEndReason = "DECK_EMPTY"
        finishRound()
    }

    private fun finishRound() {
        turnSeatId = null
        peekNotes.clear()
        roundWinnerSeatIds.forEach { tokens[it] = (tokens[it] ?: 0) + 1 }
        val reached = activeOrder.filter { (tokens[it] ?: 0) >= tokenTarget }
        if (reached.isNotEmpty()) {
            phase = LlPhase.MATCH_OVER
            matchWinnerSeatId = reached.first()
        } else {
            phase = LlPhase.ROUND_OVER
        }
        starterSeatId = roundWinnerSeatIds.firstOrNull() ?: activeOrder.first()
    }

    /**
     * Plays one random legal move for [seatId]. Used by the turn timer. Returns
     * null on success, or an error message if no move could be played.
     */
    fun autoPlay(seatId: String, random: Random = Random.Default): String? {
        if (phase != LlPhase.PLAYING) return "A round is not in play."
        if (turnSeatId != seatId) return "It is not your turn."
        val hand = hands[seatId] ?: return "You are not in this round."
        val forced = LlCard.forcedCardIn(hand)
        val cards = if (forced != null) listOf(forced.value) else hand.distinct().shuffled(random)
        var lastError = "You cannot play that card now."
        for (cardValue in cards) {
            val card = LlCard.info(cardValue)
            val legal = if (card.needsTarget) {
                legalTargets(seatId, opponentsOnly = card.needsOpponent)
            } else {
                emptyList()
            }
            val target = if (card.needsTarget) legal.randomOrNull(random) else null
            if (card.needsTarget && target == null && legal.isNotEmpty()) continue
            val guess = if (card.needsGuess && target != null) (2..8).random(random) else null
            val error = play(seatId, cardValue, target, guess)
            if (error == null) return null
            lastError = error
        }
        return lastError
    }

    /**
     * Removes a seat that left or was kicked. During a round the seat is out of
     * the round and the turn passes on. Between rounds the seat leaves the match;
     * with fewer than 2 players left the match resets to the lobby.
     */
    fun removeSeat(seatId: String): Boolean {
        if (seatId !in activeOrder) return false
        when (phase) {
            LlPhase.PLAYING -> {
                val wasTurn = turnSeatId == seatId
                if (seatId !in eliminatedSeats) eliminate(seatId, discardHand = true)
                peekNotes.remove(seatId)
                peekNotes.values.forEach { it.remove(seatId) }
                when {
                    activeCount() == 1 -> endByLastPlayer()
                    activeCount() <= 0 -> resetToLobby()
                    wasTurn -> startTurn(nextActiveAfter(seatId))
                }
            }
            LlPhase.ROUND_OVER, LlPhase.MATCH_OVER -> {
                activeOrder = activeOrder.filter { it != seatId }
                tokens.remove(seatId)
                peekNotes.remove(seatId)
                protectedSeats.remove(seatId)
                eliminatedSeats.remove(seatId)
                discardPile.removeAll { it.seatId == seatId }
                discardTotals.remove(seatId)
                discardPile.removeAll { it.seatId !in activeOrder }
                roundWinnerSeatIds = roundWinnerSeatIds.filter { it != seatId }
                revealedHands = revealedHands.filter { it.seatId != seatId }
                if (matchWinnerSeatId == seatId) matchWinnerSeatId = null
                val noWinner = phase == LlPhase.MATCH_OVER && matchWinnerSeatId == null
                if (activeOrder.size < 2 || noWinner) {
                    resetToLobby()
                } else if (starterSeatId == seatId) {
                    starterSeatId = roundWinnerSeatIds.firstOrNull() ?: activeOrder.first()
                }
            }
            else -> return false
        }
        return true
    }

    /** Baron compares hands in secret: only the two players involved see the cards. */
    private fun LlLastPlayView.visibleTo(viewerSeatId: String?): LlLastPlayView =
        if (revealed.isEmpty() || viewerSeatId == actorSeatId || viewerSeatId == targetSeatId) {
            this
        } else {
            copy(revealed = emptyList())
        }

    fun viewFor(viewerSeatId: String?): LoveLetterView {
        val inRound = viewerSeatId != null && viewerSeatId in activeOrder
        val hand = if (inRound && viewerSeatId !in eliminatedSeats) {
            hands[viewerSeatId]?.toList() ?: emptyList()
        } else {
            emptyList()
        }
        val peeks = if (phase == LlPhase.PLAYING && viewerSeatId != null) {
            peekNotes[viewerSeatId]?.map { (target, card) -> LlPeekView(target, card) } ?: emptyList()
        } else {
            emptyList()
        }
        return LoveLetterView(
            phase = phase,
            roundNumber = roundNumber,
            activeSeatIds = activeOrder,
            cardCatalog = LlCard.catalog,
            tokens = activeOrder.associateWith { tokens[it] ?: 0 },
            tokenTarget = tokenTarget,
            turnSeatId = if (phase == LlPhase.PLAYING) turnSeatId else null,
            protectedSeatIds = if (phase == LlPhase.PLAYING) protectedSeats.toList() else emptyList(),
            eliminatedSeatIds = if (roundNumber > 0) eliminatedSeats.toList() else emptyList(),
            deckCount = deck.size,
            setAsideCards = setAside.toList(),
            discardPile = discardPile.toList(),
            lastPlay = lastPlay?.visibleTo(viewerSeatId),
            hand = hand,
            peeks = peeks,
            roundWinnerSeatIds = roundWinnerSeatIds,
            roundEndReason = roundEndReason,
            revealedHands = revealedHands,
            matchWinnerSeatId = matchWinnerSeatId,
        )
    }

    fun snapshot(): LoveLetterSnapshot = LoveLetterSnapshot(
        phase = phase,
        roundNumber = roundNumber,
        activeOrder = activeOrder,
        tokens = tokens.toMap(),
        tokenTarget = tokenTarget,
        starterSeatId = starterSeatId,
        turnSeatId = turnSeatId,
        protectedSeatIds = protectedSeats.toList(),
        eliminatedSeatIds = eliminatedSeats.toList(),
        deck = deck.toList(),
        hiddenCard = hiddenCard,
        setAside = setAside.toList(),
        hands = hands.mapValues { it.value.toList() },
        peekNotes = peekNotes.mapValues { it.value.toMap() },
        discardPile = discardPile.toList(),
        discardTotals = discardTotals.toMap(),
        lastPlay = lastPlay,
        roundWinnerSeatIds = roundWinnerSeatIds,
        roundEndReason = roundEndReason,
        revealedHands = revealedHands,
        matchWinnerSeatId = matchWinnerSeatId,
    )

    fun restore(snapshot: LoveLetterSnapshot) {
        resetToLobby()
        phase = snapshot.phase
        roundNumber = snapshot.roundNumber
        activeOrder = snapshot.activeOrder
        tokens.clear()
        tokens.putAll(snapshot.tokens)
        tokenTarget = snapshot.tokenTarget
        starterSeatId = snapshot.starterSeatId
        turnSeatId = snapshot.turnSeatId
        protectedSeats.clear()
        protectedSeats.addAll(snapshot.protectedSeatIds)
        eliminatedSeats.clear()
        eliminatedSeats.addAll(snapshot.eliminatedSeatIds)
        deck.clear()
        deck.addAll(snapshot.deck)
        hiddenCard = snapshot.hiddenCard
        setAside.clear()
        setAside.addAll(snapshot.setAside)
        hands.clear()
        snapshot.hands.forEach { (seat, cards) -> hands[seat] = cards.toMutableList() }
        peekNotes.clear()
        snapshot.peekNotes.forEach { (viewer, notes) ->
            peekNotes[viewer] = linkedMapOf<String, Int>().apply { putAll(notes) }
        }
        discardPile.clear()
        discardPile.addAll(snapshot.discardPile)
        discardTotals.clear()
        discardTotals.putAll(snapshot.discardTotals)
        lastPlay = snapshot.lastPlay
        roundWinnerSeatIds = snapshot.roundWinnerSeatIds
        roundEndReason = snapshot.roundEndReason
        revealedHands = snapshot.revealedHands
        matchWinnerSeatId = snapshot.matchWinnerSeatId
    }
}
