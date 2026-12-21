package com.shitdroid.roundtable.server

import com.shitdroid.roundtable.protocol.AvatarPayload
import com.shitdroid.roundtable.protocol.ClientMessage
import com.shitdroid.roundtable.protocol.ErrorPayload
import com.shitdroid.roundtable.protocol.GameCatalog
import com.shitdroid.roundtable.protocol.GameInfo
import com.shitdroid.roundtable.protocol.GuessPayload
import com.shitdroid.roundtable.protocol.GuessView
import com.shitdroid.roundtable.protocol.HostAction
import com.shitdroid.roundtable.protocol.HostActionPayload
import com.shitdroid.roundtable.protocol.JoinPayload
import com.shitdroid.roundtable.protocol.JoinedPayload
import com.shitdroid.roundtable.protocol.KickPayload
import com.shitdroid.roundtable.protocol.LlCardInfo
import com.shitdroid.roundtable.protocol.LlDiscardView
import com.shitdroid.roundtable.protocol.LlLastPlayView
import com.shitdroid.roundtable.protocol.LlPeekView
import com.shitdroid.roundtable.protocol.LlPlayPayload
import com.shitdroid.roundtable.protocol.LlRevealedCard
import com.shitdroid.roundtable.protocol.LoveLetterView
import com.shitdroid.roundtable.protocol.MAX_SEATS
import com.shitdroid.roundtable.protocol.LL_MAX_PLAYERS
import com.shitdroid.roundtable.protocol.MessageType
import com.shitdroid.roundtable.protocol.PROTOCOL_VERSION
import com.shitdroid.roundtable.protocol.PlayerView
import com.shitdroid.roundtable.protocol.RenamePayload
import com.shitdroid.roundtable.protocol.ScoreboardEntry
import com.shitdroid.roundtable.protocol.ScoreboardView
import com.shitdroid.roundtable.protocol.ServerMessage
import com.shitdroid.roundtable.protocol.ViewPayload
import com.shitdroid.roundtable.protocol.WW_MAX_CENTER
import com.shitdroid.roundtable.protocol.WW_MAX_PLAYERS
import com.shitdroid.roundtable.protocol.WW_MIN_PLAYERS
import com.shitdroid.roundtable.protocol.WW_VOTE_SKIP
import com.shitdroid.roundtable.protocol.WerewolfView
import com.shitdroid.roundtable.protocol.WwActionKind
import com.shitdroid.roundtable.protocol.WwActionMode
import com.shitdroid.roundtable.protocol.WwActionPayload
import com.shitdroid.roundtable.protocol.WwActionView
import com.shitdroid.roundtable.protocol.WwDeckPayload
import com.shitdroid.roundtable.protocol.WwNoteKind
import com.shitdroid.roundtable.protocol.WwNoteView
import com.shitdroid.roundtable.protocol.WwTimelineEvent
import com.shitdroid.roundtable.protocol.WwPhase
import com.shitdroid.roundtable.protocol.WwRole
import com.shitdroid.roundtable.protocol.WwRoleCard
import com.shitdroid.roundtable.protocol.WwRoleInfo
import com.shitdroid.roundtable.protocol.WwSide
import com.shitdroid.roundtable.protocol.WwTarget
import com.shitdroid.roundtable.protocol.WwVotePayload
import com.shitdroid.roundtable.protocol.WwVoteView
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.KSerializer

/**
 * Keeps the Kotlin protocol and the hand-written TypeScript protocol in sync.
 * When this test fails, update web-client/src/protocol.ts to match Kotlin.
 */
class ProtocolContractTest {
    private val ts: String by lazy {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null && !File(dir, "web-client/src/protocol.ts").isFile) {
            dir = dir.parentFile
        }
        val file = File(requireNotNull(dir) { "Could not find web-client/src/protocol.ts" }, "web-client/src/protocol.ts")
        file.readText()
    }

    @Test
    fun versionAndSharedConstantsMatch() {
        assertEquals(PROTOCOL_VERSION.toString(), tsConst("PROTOCOL_VERSION"))
        assertEquals(MAX_SEATS.toString(), tsConst("MAX_SEATS"))
        assertEquals(LL_MAX_PLAYERS.toString(), tsConst("LL_MAX_PLAYERS"))
        assertEquals(WW_MIN_PLAYERS.toString(), tsConst("WW_MIN_PLAYERS"))
        assertEquals(WW_MAX_PLAYERS.toString(), tsConst("WW_MAX_PLAYERS"))
        assertEquals(WW_MAX_CENTER.toString(), tsConst("WW_MAX_CENTER"))
        assertEquals(WW_VOTE_SKIP, tsConst("WW_VOTE_SKIP"))
    }

    @Test
    fun sharedEnumsAndActionsMatch() {
        assertEquals(GameCatalog.ids, tsUnion("GameId"))
        assertEquals(stringConstants(WwRole).values.toSet(), tsUnion("WwRoleId"))
        assertEquals(stringConstants(WwSide).values.toSet(), tsUnion("WwSideId"))
        assertEquals(stringConstants(WwPhase).values.toSet(), tsUnion("WwPhaseId"))
        assertEquals(stringConstants(WwActionKind).values.toSet(), tsUnion("WwActionKindId"))
        assertEquals(stringConstants(WwNoteKind).values.toSet(), tsUnion("WwNoteKindId"))
        assertEquals(stringConstants(HostAction), tsHostActions())
        assertEquals(MessageType.clientToServer, tsUnion("ClientMessageType"))
        assertEquals(MessageType.serverToClient, tsUnion("ServerMessageType"))
    }

    @Test
    fun viewAndMessageFieldsMatch() {
        val kotlinFields = mapOf(
            "ClientMessage" to fields(ClientMessage.serializer()),
            "HostActionPayload" to fields(HostActionPayload.serializer()),
            "WwDeckPayload" to fields(WwDeckPayload.serializer()),
            "KickPayload" to fields(KickPayload.serializer()),
            "RenamePayload" to fields(RenamePayload.serializer()),
            "AvatarPayload" to fields(AvatarPayload.serializer()),
            "WwActionPayload" to fields(WwActionPayload.serializer()),
            "WwVotePayload" to fields(WwVotePayload.serializer()),
            "JoinPayload" to fields(JoinPayload.serializer()),
            "GuessPayload" to fields(GuessPayload.serializer()),
            "LlPlayPayload" to fields(LlPlayPayload.serializer()),
            "JoinedPayload" to fields(JoinedPayload.serializer()),
            "PlayerView" to fields(PlayerView.serializer()),
            "GuessView" to fields(GuessView.serializer()),
            "ScoreboardEntry" to fields(ScoreboardEntry.serializer()),
            "ScoreboardView" to fields(ScoreboardView.serializer()),
            "WwRoleCard" to fields(WwRoleCard.serializer()),
            "WwVoteView" to fields(WwVoteView.serializer()),
            "WwRoleInfo" to fields(WwRoleInfo.serializer()),
            "WwTarget" to fields(WwTarget.serializer()),
            "WwActionModeView" to fields(WwActionMode.serializer()),
            "WwActionView" to fields(WwActionView.serializer()),
            "WwNoteView" to fields(WwNoteView.serializer()),
            "WwTimelineEvent" to fields(WwTimelineEvent.serializer()),
            "WerewolfView" to fields(WerewolfView.serializer()),
            "ViewPayload" to fields(ViewPayload.serializer()),
            "LlDiscardView" to fields(LlDiscardView.serializer()),
            "LlRevealedCard" to fields(LlRevealedCard.serializer()),
            "LlPeekView" to fields(LlPeekView.serializer()),
            "LlCardInfo" to fields(LlCardInfo.serializer()),
            "LlLastPlayView" to fields(LlLastPlayView.serializer()),
            "LoveLetterView" to fields(LoveLetterView.serializer()),
            "ErrorPayload" to fields(ErrorPayload.serializer()),
            "ServerMessage" to fields(ServerMessage.serializer()),
            "GameInfo" to fields(GameInfo.serializer()),
        )
        for ((name, kotlin) in kotlinFields) {
            assertEquals(kotlin, tsInterfaceFields(name), "$name differs between Kotlin and web-client/src/protocol.ts")
        }
    }

    private fun tsConst(name: String): String {
        val match = Regex("""(?m)^export const $name = (.+)$""").find(ts)
            ?: error("Missing $name in protocol.ts")
        return match.groupValues[1].trim().removeSurrounding("'")
    }

    private fun tsUnion(name: String): Set<String> {
        val match = Regex("""(?m)^export type $name\s*=([\s\S]*?)(?=\n(?:export|interface|type)\b|\z)""")
            .find(ts)
            ?: error("Missing type $name in protocol.ts")
        return Regex("'([^']+)'").findAll(match.groupValues[1]).map { it.groupValues[1] }.toSet()
    }

    private fun tsHostActions(): Map<String, String> {
        val block = Regex("""export const HOST_ACTIONS = \{([\s\S]*?)\} as const""").find(ts)
            ?: error("Missing HOST_ACTIONS in protocol.ts")
        return Regex("""(\w+): '([^']+)'""").findAll(block.groupValues[1])
            .associate { it.groupValues[1] to it.groupValues[2] }
    }

    private fun tsInterfaceFields(name: String): Set<String> {
        val start = ts.indexOf("export interface $name {")
        check(start >= 0) { "Missing interface $name in protocol.ts" }
        val open = ts.indexOf('{', start)
        var depth = 0
        var end = -1
        for (index in open until ts.length) {
            if (ts[index] == '{') depth++
            if (ts[index] == '}') {
                depth--
                if (depth == 0) {
                    end = index
                    break
                }
            }
        }
        check(end > open) { "Interface $name in protocol.ts is not closed" }
        val body = ts.substring(open + 1, end)
        return Regex("""(?m)^ {2}(\w+)\??:""").findAll(body)
            .map { it.groupValues[1] }
            .toSet()
    }

    private fun fields(serializer: KSerializer<*>): Set<String> {
        val descriptor = serializer.descriptor
        return (0 until descriptor.elementsCount).map { descriptor.getElementName(it) }.toSet()
    }

    private fun stringConstants(target: Any): Map<String, String> =
        target::class.java.declaredFields
            .filter { it.type == String::class.java }
            .associate { field ->
                field.isAccessible = true
                field.name to (field.get(target) as String)
            }
}
