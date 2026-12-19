package com.shitdroid.roundtable.server

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Holds every open room served by one server. Rooms can be added and removed
 * while the server runs. Room ids are matched without regard to case.
 */
class RoomRegistry(initialRooms: List<RoomHub> = emptyList()) {
    private val rooms = ConcurrentHashMap<String, RoomHub>()
    private val order = CopyOnWriteArrayList<String>()

    init {
        initialRooms.forEach { add(it) }
    }

    fun add(hub: RoomHub): Boolean {
        val key = hub.roomId.uppercase()
        if (rooms.putIfAbsent(key, hub) != null) return false
        order.add(key)
        return true
    }

    fun remove(roomId: String): RoomHub? {
        val key = roomId.uppercase()
        order.remove(key)
        return rooms.remove(key)
    }

    fun find(roomId: String?): RoomHub? {
        if (roomId.isNullOrBlank()) return null
        return rooms[roomId.uppercase()]
    }

    fun all(): List<RoomHub> = order.mapNotNull { rooms[it] }

    fun first(): RoomHub? = all().firstOrNull()

    val size: Int get() = rooms.size
}
