package com.shitdroid.roundtable.server

import com.shitdroid.roundtable.protocol.WW_MAX_CENTER
import com.shitdroid.roundtable.protocol.WW_MAX_PLAYERS
import com.shitdroid.roundtable.protocol.WW_MIN_PLAYERS
import com.shitdroid.roundtable.protocol.WerewolfView
import com.shitdroid.roundtable.protocol.WwActionKind
import com.shitdroid.roundtable.protocol.WwActionMode
import com.shitdroid.roundtable.protocol.WwActionView
import com.shitdroid.roundtable.protocol.WwEventKind
import com.shitdroid.roundtable.protocol.WwTimelineEvent
import com.shitdroid.roundtable.protocol.WwNoteKind
import com.shitdroid.roundtable.protocol.WwNoteView
import com.shitdroid.roundtable.protocol.WwPhase
import com.shitdroid.roundtable.protocol.WwRole
import com.shitdroid.roundtable.protocol.WwRoleCard
import com.shitdroid.roundtable.protocol.WwRoleInfo
import com.shitdroid.roundtable.protocol.WwSide
import com.shitdroid.roundtable.protocol.WwTarget
import com.shitdroid.roundtable.protocol.WwVoteView
import com.shitdroid.roundtable.protocol.WW_VOTE_SKIP
import kotlinx.serialization.Serializable

@Serializable
data class WerewolfSnapshot(
    val phase: String = WwPhase.LOBBY,
    val roundNumber: Int = 0,
    val activeOrder: List<String> = emptyList(),
    val deckRoles: List<String> = emptyList(),
    val centerCount: Int = 0,
    val deckChosen: Boolean = false,
    val dealtRoles: Map<String, String> = emptyMap(),
    val locations: Map<String, String> = emptyMap(),
    val knownRoles: Map<String, String> = emptyMap(),
    val notes: Map<String, List<WwNoteView>> = emptyMap(),
    val acted: List<String> = emptyList(),
    val reviewing: Map<String, List<WwNoteView>> = emptyMap(),
    val timeline: List<WwTimelineEvent> = emptyList(),
    val votes: Map<String, String> = emptyMap(),
    val finalRoles: List<WwRoleCard> = emptyList(),
    val finalCenterRoles: List<String> = emptyList(),
    val winningSide: String? = null,
    val winnerSeatIds: List<String> = emptyList(),
    val eliminatedSeatId: String? = null,
)

/** One role in the catalog. Add a role here and in [WerewolfMatch.catalog]; the engine stays the same. */
data class WerewolfRole(
    val id: String,
    val name: String,
    val text: String,
    val side: String,
    val nightOrder: Int = 0,
    val actionKinds: List<String> = emptyList(),
    val allowSkip: Boolean = false,
    val skipLabel: String = "Skip",
    val soloOnly: Boolean = false,
    val looksAtSelfAfterNight: Boolean = false,
    val maxCount: Int = 13,
) {
    fun toInfo() = WwRoleInfo(
        id = id,
        name = name,
        text = text,
        side = side,
        nightOrder = nightOrder,
        actsAtNight = actionKinds.isNotEmpty(),
        maxCount = maxCount,
    )
}

private data class NightStep(val seatId: String, val role: WerewolfRole)

/**
 * Rules engine for one one-night Werewolf table. All methods run under
 * RoomHub's mutex. The engine never exposes another player's hidden card.
 *
 * Cards live in [locations] under seat IDs and center keys (`center:0`, ...).
 * Night actions come from role definitions in [catalog] and use a small set
 * of generic action kinds. The engine keeps one step queue and generic notes.
 */
class WerewolfMatch(
    private val shuffle: (List<String>) -> List<String> = { it.shuffled() },
) {
    var phase: String = WwPhase.LOBBY
        private set
    var roundNumber: Int = 0
        private set
    var activeOrder: List<String> = emptyList()
        private set
    var centerCount: Int = 0
        private set
    private var deckChosen = false
    private val deckRoles = mutableListOf<String>()

    private val dealtRoles = linkedMapOf<String, String>()
    private val locations = linkedMapOf<String, String>()
    private val knownRoles = linkedMapOf<String, String>()
    private val notes = linkedMapOf<String, MutableList<WwNoteView>>()
    private val acted = mutableSetOf<String>()

    /** Players who acted and must read their result before the night moves on. */
    private val reviewing = linkedMapOf<String, List<WwNoteView>>()
    private val timeline = mutableListOf<WwTimelineEvent>()
    private val votes = linkedMapOf<String, String>()
    private var finalRoles: List<WwRoleCard> = emptyList()
    private var finalCenterRoles: List<String> = emptyList()
    private var winningSide: String? = null
    private var winnerSeatIds: List<String> = emptyList()
    private var eliminatedSeatId: String? = null

    /** Back to the lobby after a match. The host's last deck is remembered for the next one. */
    fun endMatch() {
        clearMatchState()
    }

    fun resetToLobby() {
        clearMatchState()
        deckRoles.clear()
        centerCount = 0
        deckChosen = false
    }

    private fun clearMatchState() {
        phase = WwPhase.LOBBY
        roundNumber = 0
        activeOrder = emptyList()
        dealtRoles.clear()
        locations.clear()
        knownRoles.clear()
        notes.clear()
        acted.clear()
        reviewing.clear()
        timeline.clear()
        votes.clear()
        finalRoles = emptyList()
        finalCenterRoles = emptyList()
        winningSide = null
        winnerSeatIds = emptyList()
        eliminatedSeatId = null
    }

    /** Keeps a default deck in the lobby until the host chooses a deck. */
    fun ensureDefaultDeck(participants: Int) {
        if (phase != WwPhase.LOBBY || deckChosen) return
        val count = participants.coerceIn(WW_MIN_PLAYERS, WW_MAX_PLAYERS)
        deckRoles.clear()
        deckRoles.addAll(defaultDeckFor(count))
        centerCount = WW_MAX_CENTER
    }

    /** Sets the host's deck for the next match. Always needs three center cards. */
    fun setDeck(roles: List<String>, center: Int): Boolean {
        if (phase != WwPhase.LOBBY) return false
        if (center != WW_MAX_CENTER) return false
        if (roles.size - center !in WW_MIN_PLAYERS..WW_MAX_PLAYERS) return false
        if (roles.isEmpty() || roles.any { it !in catalogById }) return false
        if (roles.count { it == WwRole.WEREWOLF } < 1) return false
        val counts = roles.groupingBy { it }.eachCount()
        if (counts.any { (role, count) -> count > (catalogById[role]?.maxCount ?: 0) }) return false
        deckRoles.clear()
        deckRoles.addAll(roles)
        centerCount = center
        deckChosen = true
        return true
    }

    fun clearDeckChoice() {
        if (phase != WwPhase.LOBBY) return
        deckChosen = false
        deckRoles.clear()
        centerCount = 0
    }

    /** Deals roles to the first [WW_MAX_PLAYERS] connected seats. Needs at least 3. */
    fun startMatch(connectedSeatIds: List<String>): Boolean {
        if (phase != WwPhase.LOBBY) return false
        val participants = connectedSeatIds.distinct().take(WW_MAX_PLAYERS)
        if (participants.size < WW_MIN_PLAYERS) return false
        ensureDefaultDeck(participants.size)
        if (centerCount != WW_MAX_CENTER) return false
        if (deckRoles.size != participants.size + centerCount) return false
        clearMatchState()
        activeOrder = participants
        roundNumber = 1
        val deck = shuffle(deckRoles.toList())
        participants.forEachIndexed { index, seatId ->
            val role = deck[index]
            dealtRoles[seatId] = role
            locations[seatId] = role
            knownRoles[seatId] = role
        }
        for (index in 0 until centerCount) {
            locations[centerId(index)] = deck[participants.size + index]
        }
        log(WwTimelineEvent(kind = WwEventKind.DEALT))
        val wolves = participants.filter { dealtRoles[it] == WwRole.WEREWOLF }
        if (wolves.isNotEmpty()) {
            log(
                WwTimelineEvent(
                    kind = WwEventKind.WEREWOLVES,
                    role = WwRole.WEREWOLF,
                    targets = wolves.map { WwTarget(it) },
                ),
            )
        }
        phase = WwPhase.NIGHT
        advanceNight()
        return true
    }

    /** Marks night actions of disconnected role holders as skipped, then moves on. */
    fun skipUnavailable(connectedSeatIds: Set<String>) {
        if (phase != WwPhase.NIGHT) return
        var changed = reviewing.keys.retainAll(connectedSeatIds)
        while (true) {
            val step = pendingStep() ?: break
            if (step.seatId in connectedSeatIds) break
            acted.add(step.seatId)
            changed = true
        }
        if (changed) advanceNight()
    }

    /** Runs the pending night action for [seatId]. [targets] are seat IDs or center IDs. */
    fun submitAction(seatId: String, targets: List<String>): String? {
        if (phase != WwPhase.NIGHT) return "It is not night."
        val step = pendingStep() ?: return "Wait for the night to move on."
        if (step.seatId != seatId) return "You cannot act now."
        val role = step.role
        if (targets.isEmpty() && role.allowSkip) {
            acted.add(seatId)
            log(WwTimelineEvent(kind = WwEventKind.SKIPPED, seatId = seatId, role = role.id))
            advanceNight()
            return null
        }
        if (targets.distinct().size != targets.size) return "Choose different targets."
        val modes = actionModes(seatId, role)
        val mode = modes.firstOrNull { candidate ->
            targets.size == candidate.choose &&
                targets.all { target -> candidate.targets.any { it.id == target } }
        }
        if (mode == null) {
            if (modes.size > 1) {
                return "Choose " + modes.joinToString(" or ") { it.label.lowercase() } + "."
            }
            return modes.firstOrNull()?.invalidMessage?.takeIf { it.isNotBlank() }
                ?: "Choose a valid target."
        }
        val result = applyAction(seatId, mode.kind, targets)
        acted.add(seatId)
        if (result.isNotEmpty()) reviewing[seatId] = result
        advanceNight()
        return null
    }

    /** The player has read the result of their night action. Returns false if nothing was pending. */
    fun acknowledge(seatId: String): Boolean {
        if (phase != WwPhase.NIGHT) return false
        if (reviewing.remove(seatId) == null) return false
        advanceNight()
        return true
    }

    fun startVote(): Boolean {
        if (phase != WwPhase.DISCUSSION) return false
        votes.clear()
        phase = WwPhase.VOTE
        return true
    }

    /** [targetSeatId] null means a skip vote: vote out no one. */
    fun vote(seatId: String, targetSeatId: String?): String? {
        if (phase != WwPhase.VOTE) return "The vote is not open."
        if (seatId !in activeOrder) return "Only players in this match can vote."
        if (targetSeatId == null) {
            votes[seatId] = WW_VOTE_SKIP
        } else {
            if (targetSeatId == seatId) return "You cannot vote for yourself."
            if (targetSeatId !in activeOrder) return "Choose a player in this match."
            votes[seatId] = targetSeatId
        }
        if (activeOrder.all { it in votes }) resolveVote()
        return null
    }

    /** Ends the vote early. Players who did not vote count as abstaining. */
    fun finishVote(): Boolean {
        if (phase != WwPhase.VOTE) return false
        resolveVote()
        return true
    }

    fun removeSeat(seatId: String): Boolean {
        if (seatId !in activeOrder) return false
        val wasPhase = phase
        activeOrder = activeOrder.filter { it != seatId }
        dealtRoles.remove(seatId)
        locations.remove(seatId)
        knownRoles.remove(seatId)
        notes.remove(seatId)
        acted.remove(seatId)
        reviewing.remove(seatId)
        votes.remove(seatId)
        votes.entries.removeAll { it.value == seatId }
        if (activeOrder.size < WW_MIN_PLAYERS) {
            endMatch()
            return true
        }
        when (wasPhase) {
            WwPhase.NIGHT -> advanceNight()
            WwPhase.VOTE -> if (activeOrder.all { it in votes }) resolveVote()
            WwPhase.REVEALED -> {
                finalRoles = finalRoles.filter { it.seatId in activeOrder }
                winnerSeatIds = winnerSeatIds.filter { it in activeOrder }
                if (eliminatedSeatId == seatId) eliminatedSeatId = null
            }
        }
        return true
    }

    fun snapshot(): WerewolfSnapshot = WerewolfSnapshot(
        phase = phase,
        roundNumber = roundNumber,
        activeOrder = activeOrder,
        deckRoles = deckRoles.toList(),
        centerCount = centerCount,
        deckChosen = deckChosen,
        dealtRoles = dealtRoles.toMap(),
        locations = locations.toMap(),
        knownRoles = knownRoles.toMap(),
        notes = notes.mapValues { (_, value) -> value.toList() },
        acted = acted.toList(),
        reviewing = reviewing.toMap(),
        timeline = timeline.toList(),
        votes = votes.toMap(),
        finalRoles = finalRoles,
        finalCenterRoles = finalCenterRoles,
        winningSide = winningSide,
        winnerSeatIds = winnerSeatIds,
        eliminatedSeatId = eliminatedSeatId,
    )

    fun restore(snapshot: WerewolfSnapshot) {
        resetToLobby()
        if (snapshot.phase != WwPhase.LOBBY) {
            // Saved rounds from an older layout or with fewer than three center cards cannot be restored.
            if (snapshot.centerCount != WW_MAX_CENTER) return
            if (snapshot.activeOrder.isEmpty() || snapshot.activeOrder.any { it !in snapshot.locations }) return
        }
        phase = snapshot.phase
        roundNumber = snapshot.roundNumber
        activeOrder = snapshot.activeOrder
        deckRoles.addAll(snapshot.deckRoles)
        centerCount = snapshot.centerCount
        deckChosen = snapshot.deckChosen
        dealtRoles.putAll(snapshot.dealtRoles)
        locations.putAll(snapshot.locations)
        knownRoles.putAll(snapshot.knownRoles)
        snapshot.notes.forEach { (seatId, list) -> notes[seatId] = list.toMutableList() }
        acted.addAll(snapshot.acted)
        reviewing.putAll(snapshot.reviewing)
        timeline.addAll(snapshot.timeline)
        votes.putAll(snapshot.votes)
        finalRoles = snapshot.finalRoles
        finalCenterRoles = snapshot.finalCenterRoles
        winningSide = snapshot.winningSide
        winnerSeatIds = snapshot.winnerSeatIds
        eliminatedSeatId = snapshot.eliminatedSeatId
    }

    fun viewFor(viewerSeatId: String?): WerewolfView {
        val viewer = viewerSeatId?.takeIf { it in activeOrder }
        val revealed = phase == WwPhase.REVEALED
        val step = pendingStep()
        val privateNotes = if (viewer != null && phase != WwPhase.LOBBY && !revealed) {
            buildList {
                if (dealtRoles[viewer] == WwRole.WEREWOLF) {
                    // Only the dealt Werewolves learn this. A player who later holds the card does not.
                    val mates = activeOrder.filter { it != viewer && dealtRoles[it] == WwRole.WEREWOLF }
                    if (mates.isEmpty()) {
                        add(WwNoteView(kind = WwNoteKind.LONE_WEREWOLF))
                    } else {
                        mates.forEach { add(WwNoteView(kind = WwNoteKind.TEAMMATE, seatId = it)) }
                    }
                }
                notes[viewer]?.let { addAll(it) }
            }
        } else {
            emptyList()
        }
        val outcome = if (revealed) outcomeFor() else null
        return WerewolfView(
            phase = phase,
            roundNumber = roundNumber,
            activeSeatIds = activeOrder,
            roleCatalog = catalog.map { it.toInfo() },
            deckRoles = deckRoles.toList(),
            centerCount = centerCount,
            nightStep = if (phase == WwPhase.NIGHT) step?.role?.id else null,
            role = if (viewer != null) knownRoles[viewer] else null,
            notes = privateNotes,
            review = if (viewer != null && phase == WwPhase.NIGHT) reviewing[viewer].orEmpty() else emptyList(),
            waitingOn = if (phase == WwPhase.NIGHT) reviewing.keys.toList() else emptyList(),
            timeline = if (revealed) timeline.toList() else emptyList(),
            pendingAction = if (viewer != null && phase == WwPhase.NIGHT && step?.seatId == viewer) {
                actionView(viewer, step.role)
            } else {
                null
            },
            votedSeatIds = if (phase == WwPhase.VOTE) votes.keys.toList() else emptyList(),
            myVoteTargetId = if (phase == WwPhase.VOTE && viewer != null) votes[viewer] else null,
            votes = if (revealed) {
                activeOrder.map { voter -> WwVoteView(voter, votes[voter]) }
            } else {
                emptyList()
            },
            finalRoles = if (revealed) finalRoles else emptyList(),
            finalCenterRoles = if (revealed) finalCenterRoles else emptyList(),
            winningSide = if (revealed) winningSide else null,
            winnerSeatIds = if (revealed) winnerSeatIds else emptyList(),
            eliminatedSeatId = if (revealed) eliminatedSeatId else null,
            outcomeTitle = outcome?.first,
            outcomeDetail = outcome?.second,
        )
    }

    /** Title and reason for the revealed result. The web client shows this text as it is. */
    private fun outcomeFor(): Pair<String, String>? {
        val anyWerewolf = finalRoles.any { it.role == WwRole.WEREWOLF }
        return when (winningSide) {
            WwSide.VILLAGE -> "The village wins!" to if (eliminatedSeatId != null) {
                "A Werewolf was voted out, so every village player wins."
            } else {
                "No player holds a Werewolf card and no one was voted out, so every village player wins."
            }
            WwSide.TANNER -> "The Tanner wins!" to "The Tanner wins alone."
            WwSide.WEREWOLF -> if (anyWerewolf) {
                "The Werewolves win!" to "No single Werewolf was voted out, so every Werewolf wins."
            } else {
                "The village loses!" to
                    "No player holds a Werewolf card and someone was voted out, so the village loses and no one scores."
            }
            else -> null
        }
    }

    private fun pendingStep(): NightStep? {
        if (phase != WwPhase.NIGHT) return null
        // The next role waits until everyone has read their result.
        if (reviewing.isNotEmpty()) return null
        return activeOrder
            .mapNotNull { seatId ->
                if (seatId in acted) return@mapNotNull null
                val role = catalogById[dealtRoles[seatId]] ?: return@mapNotNull null
                if (actionModes(seatId, role).isEmpty()) null else NightStep(seatId, role)
            }
            .minWithOrNull(compareBy<NightStep> { it.role.nightOrder }.thenBy { activeOrder.indexOf(it.seatId) })
    }

    private fun actionModes(seatId: String, role: WerewolfRole): List<WwActionMode> {
        if (role.soloOnly && activeOrder.count { dealtRoles[it] == role.id } != 1) return emptyList()
        return role.actionKinds.mapNotNull { kind -> actionMode(seatId, kind) }
    }

    private fun actionMode(seatId: String, kind: String): WwActionMode? {
        val others = activeOrder.filter { it != seatId }.map { WwTarget(it) }
        val centers = (0 until centerCount).map { index ->
            WwTarget(centerId(index), centerLabel(index))
        }
        val mode = when (kind) {
            WwActionKind.INSPECT_ONE -> WwActionMode(
                kind = kind,
                label = "One player",
                prompt = "Look at one other player’s card",
                targets = others,
                submitLabel = "Look at card",
                invalidMessage = "Choose one other player.",
            )
            WwActionKind.INSPECT_CENTER -> WwActionMode(
                kind = kind,
                label = "Center card",
                prompt = "Look at one center card",
                targets = centers,
                submitLabel = "Look at card",
                invalidMessage = "Choose a center card.",
            )
            WwActionKind.INSPECT_TWO_CENTER -> WwActionMode(
                kind = kind,
                label = "Two center cards",
                prompt = "Look at two center cards",
                hint = "Choose two of the center cards.",
                targets = centers,
                choose = 2,
                submitLabel = "Look at cards",
                invalidMessage = "Choose two center cards.",
            )
            WwActionKind.SWAP_SELF_OTHER -> WwActionMode(
                kind = kind,
                label = "One player",
                prompt = "Swap your card with another player?",
                hint = "If you swap, you will see your new card. The other player is not told.",
                targets = others,
                submitLabel = "Swap cards",
                invalidMessage = "Choose another player.",
            )
            WwActionKind.SWAP_TWO_OTHERS -> WwActionMode(
                kind = kind,
                label = "Two players",
                prompt = "Swap the cards of two other players",
                hint = "Tap two players. You will not see their cards, and they are not told.",
                targets = others,
                choose = 2,
                submitLabel = "Swap them",
                invalidMessage = "Choose two other players.",
            )
            WwActionKind.SWAP_CENTER -> WwActionMode(
                kind = kind,
                label = "Center card",
                prompt = "Swap your card with a center card?",
                hint = "You must swap. You do not look at the card.",
                targets = centers,
                submitLabel = "Swap with card",
                invalidMessage = "Choose a center card.",
            )
            else -> null
        }
        return mode?.takeIf { it.targets.size >= it.choose }
    }

    private fun actionView(seatId: String, role: WerewolfRole): WwActionView? {
        val modes = actionModes(seatId, role)
        if (modes.isEmpty()) return null
        return WwActionView(
            modes = modes,
            allowSkip = role.allowSkip,
            skipLabel = role.skipLabel,
        )
    }

    /** Applies the action, logs it, and returns the notes the actor must read. */
    private fun applyAction(seatId: String, kind: String, targets: List<String>): List<WwNoteView> {
        val actorRole = dealtRoles[seatId]
        val result = mutableListOf<WwNoteView>()
        fun note(value: WwNoteView) {
            addNote(seatId, value)
            result.add(value)
        }
        when (kind) {
            WwActionKind.INSPECT_ONE -> {
                val target = targets.first()
                val role = locations[target] ?: return result
                note(WwNoteView(kind = WwNoteKind.SAW_ROLE, seatId = target, role = role))
                log(
                    WwTimelineEvent(WwEventKind.LOOKED, seatId, actorRole, listOf(WwTarget(target)), listOf(role)),
                )
            }
            WwActionKind.INSPECT_CENTER, WwActionKind.INSPECT_TWO_CENTER -> {
                val seen = mutableListOf<String>()
                val looked = mutableListOf<WwTarget>()
                targets.forEach { target ->
                    val role = locations[target] ?: return@forEach
                    val label = centerLabelForId(target)
                    note(WwNoteView(kind = WwNoteKind.SAW_ROLE, label = label, role = role))
                    seen.add(role)
                    looked.add(WwTarget(target, label.orEmpty()))
                }
                log(WwTimelineEvent(WwEventKind.LOOKED, seatId, actorRole, looked, seen))
            }
            WwActionKind.SWAP_SELF_OTHER -> {
                val target = targets.first()
                swapLocations(seatId, target)
                val role = locations[seatId] ?: return result
                knownRoles[seatId] = role
                note(WwNoteView(kind = WwNoteKind.ROBBED, seatId = target, role = role))
                log(
                    WwTimelineEvent(WwEventKind.ROBBED, seatId, actorRole, listOf(WwTarget(target)), listOf(role)),
                )
            }
            WwActionKind.SWAP_TWO_OTHERS -> {
                swapLocations(targets[0], targets[1])
                note(WwNoteView(kind = WwNoteKind.SWAPPED_TWO, seatId = targets[0], otherSeatId = targets[1]))
                log(
                    WwTimelineEvent(
                        WwEventKind.SWAPPED_TWO,
                        seatId,
                        actorRole,
                        targets.map { WwTarget(it) },
                    ),
                )
            }
            WwActionKind.SWAP_CENTER -> {
                val target = targets.first()
                swapLocations(seatId, target)
                val label = centerLabelForId(target)
                note(WwNoteView(kind = WwNoteKind.SWAPPED_CENTER, label = label))
                log(
                    WwTimelineEvent(
                        WwEventKind.SWAPPED_CENTER,
                        seatId,
                        actorRole,
                        listOf(WwTarget(target, label.orEmpty())),
                    ),
                )
            }
        }
        return result
    }

    private fun centerLabelForId(id: String): String? {
        if (!id.startsWith(CENTER_PREFIX)) return null
        val index = id.removePrefix(CENTER_PREFIX).toIntOrNull() ?: return null
        return centerLabel(index)
    }

    private fun swapLocations(first: String, second: String) {
        val firstCard = locations[first] ?: return
        val secondCard = locations[second] ?: return
        locations[first] = secondCard
        locations[second] = firstCard
    }

    /** Records a night step together with where every card is after it. */
    private fun log(event: WwTimelineEvent) {
        timeline.add(
            event.copy(
                cards = activeOrder.map { WwRoleCard(it, locations[it] ?: WwRole.VILLAGER) },
                center = (0 until centerCount).mapNotNull { locations[centerId(it)] },
            ),
        )
    }

    private fun addNote(seatId: String, note: WwNoteView) {
        notes.getOrPut(seatId) { mutableListOf() }.add(note)
    }

    private fun advanceNight() {
        if (phase != WwPhase.NIGHT) return
        if (reviewing.isEmpty() && pendingStep() == null) finishNight()
    }

    private fun finishNight() {
        phase = WwPhase.DISCUSSION
        // Roles with a late look, such as the Insomniac, learn their final card now.
        activeOrder.forEach { seatId ->
            val role = catalogById[dealtRoles[seatId]] ?: return@forEach
            if (role.looksAtSelfAfterNight) {
                val card = locations[seatId] ?: return@forEach
                knownRoles[seatId] = card
                addNote(seatId, WwNoteView(kind = WwNoteKind.YOUR_CARD, role = card))
                log(
                    WwTimelineEvent(
                        kind = WwEventKind.INSOMNIAC,
                        seatId = seatId,
                        role = role.id,
                        seen = listOf(card),
                    ),
                )
            }
        }
    }

    private fun resolveVote() {
        val tally = linkedMapOf<String, Int>()
        var skipCount = 0
        votes.values.forEach { target ->
            if (target == WW_VOTE_SKIP) {
                skipCount++
            } else {
                tally[target] = (tally[target] ?: 0) + 1
            }
        }
        val max = tally.values.maxOrNull() ?: 0
        val top = if (max == 0) emptyList() else tally.filter { it.value == max }.keys.toList()
        val skipMajority = skipCount * 2 > activeOrder.size
        val eliminated = if (skipMajority) null else top.singleOrNull()
        val anyWerewolf = activeOrder.any { locations[it] == WwRole.WEREWOLF }
        val eliminatedRole = eliminated?.let { locations[it] }
        eliminatedSeatId = eliminated
        winningSide = when {
            eliminated == null -> if (anyWerewolf) WwSide.WEREWOLF else WwSide.VILLAGE
            eliminatedRole == WwRole.TANNER -> WwSide.TANNER
            eliminatedRole == WwRole.WEREWOLF -> WwSide.VILLAGE
            else -> WwSide.WEREWOLF
        }
        winnerSeatIds = activeOrder.filter { seatId ->
            catalogById[locations[seatId]]?.side == winningSide
        }
        finalRoles = activeOrder.map { seatId -> WwRoleCard(seatId, locations[seatId] ?: WwRole.VILLAGER) }
        finalCenterRoles = (0 until centerCount).mapNotNull { index -> locations[centerId(index)] }
        phase = WwPhase.REVEALED
    }

    companion object {
        private const val CENTER_PREFIX = "center:"

        private fun centerId(index: Int): String = "$CENTER_PREFIX$index"

        private fun centerLabel(index: Int): String = when (index) {
            0 -> "Left card"
            1 -> "Middle card"
            2 -> "Right card"
            else -> "Center card ${index + 1}"
        }

        /** Every role the engine knows. Order here is the order shown in the UI. */
        val catalog: List<WerewolfRole> = listOf(
            WerewolfRole(
                id = WwRole.WEREWOLF,
                name = "Werewolf",
                text = "You are a Werewolf. You learn the other Werewolves. If you are the only Werewolf, at night you may look at one center card. During the day, try to avoid the vote. You win if no Werewolf is voted out.",
                side = WwSide.WEREWOLF,
                nightOrder = 0,
                actionKinds = listOf(WwActionKind.INSPECT_CENTER),
                allowSkip = true,
                skipLabel = "Do not look",
                soloOnly = true,
                maxCount = 10,
            ),
            WerewolfRole(
                id = WwRole.SEER,
                name = "Seer",
                text = "You are the Seer. At night you look at one other player’s card, or at two center cards.",
                side = WwSide.VILLAGE,
                nightOrder = 10,
                actionKinds = listOf(WwActionKind.INSPECT_ONE, WwActionKind.INSPECT_TWO_CENTER),
            ),
            WerewolfRole(
                id = WwRole.ROBBER,
                name = "Robber",
                text = "You are the Robber. At night you may swap your card with another player. You then know your new card.",
                side = WwSide.VILLAGE,
                nightOrder = 20,
                actionKinds = listOf(WwActionKind.SWAP_SELF_OTHER),
                allowSkip = true,
                skipLabel = "Do not swap",
            ),
            WerewolfRole(
                id = WwRole.TROUBLEMAKER,
                name = "Troublemaker",
                text = "You are the Troublemaker. At night you may swap the cards of two other players. You do not look at them.",
                side = WwSide.VILLAGE,
                nightOrder = 30,
                actionKinds = listOf(WwActionKind.SWAP_TWO_OTHERS),
                allowSkip = true,
                skipLabel = "Do not swap",
            ),
            WerewolfRole(
                id = WwRole.DRUNK,
                name = "Drunk",
                text = "You are the Drunk. At night you must swap your card with one of the center cards. You do not look at it.",
                side = WwSide.VILLAGE,
                nightOrder = 40,
                actionKinds = listOf(WwActionKind.SWAP_CENTER),
            ),
            WerewolfRole(
                id = WwRole.INSOMNIAC,
                name = "Insomniac",
                text = "You are the Insomniac. At the end of the night you look at your own card.",
                side = WwSide.VILLAGE,
                nightOrder = 50,
                looksAtSelfAfterNight = true,
            ),
            WerewolfRole(
                id = WwRole.TANNER,
                name = "Tanner",
                text = "You are the Tanner. You have no night action. You win only if the table votes you out. If you are not voted out, you lose.",
                side = WwSide.TANNER,
                nightOrder = 55,
                maxCount = 1,
            ),
            WerewolfRole(
                id = WwRole.VILLAGER,
                name = "Villager",
                text = "You are a Villager. You have no night action. Find a Werewolf during the day.",
                side = WwSide.VILLAGE,
                nightOrder = 60,
            ),
        )

        private val catalogById: Map<String, WerewolfRole> = catalog.associateBy { it.id }

        /** Default deck for a lobby with [count] players and three center cards. */
        fun defaultDeckFor(count: Int): List<String> {
            val players = count.coerceIn(WW_MIN_PLAYERS, WW_MAX_PLAYERS)
            val playerCards = buildList {
                repeat(werewolvesFor(players)) { add(WwRole.WEREWOLF) }
                add(WwRole.SEER)
                if (players >= 4) add(WwRole.ROBBER)
                if (players >= 5) add(WwRole.TROUBLEMAKER)
                if (players >= 7) add(WwRole.INSOMNIAC)
                while (size < players) add(WwRole.VILLAGER)
            }
            val unusedSpecial = listOf(WwRole.ROBBER, WwRole.TROUBLEMAKER, WwRole.INSOMNIAC)
                .filter { it !in playerCards }
            val centerCards = buildList {
                add(WwRole.TANNER)
                if (players >= 4) add(WwRole.DRUNK)
                for (role in unusedSpecial) {
                    if (size == WW_MAX_CENTER) break
                    add(role)
                }
                while (size < WW_MAX_CENTER) add(WwRole.VILLAGER)
            }
            return playerCards + centerCards
        }

        private fun werewolvesFor(players: Int): Int = when {
            players >= 10 -> 3
            players >= 6 -> 2
            else -> 1
        }
    }
}
