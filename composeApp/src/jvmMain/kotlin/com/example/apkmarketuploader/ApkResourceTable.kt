package com.example.apkmarketuploader

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Simple ARSC entries, resource aliases and sparse/offset16 tables. */
internal class ApkResourceTable(private val bytes: ByteArray) {
    private val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    private fun u16(at: Int) = buffer.getShort(at).toInt() and 65535
    private fun i32(at: Int) = buffer.getInt(at)
    data class Candidate(val path: String, val density: Int)
    private data class Value(val type: Int, val data: Int, val density: Int)
    private val values = mutableMapOf<Int, MutableList<Value>>()
    private var strings = emptyList<String>()

    init {
        require(u16(0) == 2)
        chunks(u16(2), bytes.size) { at, type, size ->
            when (type) {
                1 -> strings = readStrings(at, size)
                0x200 -> {
                    val packageId = i32(at + 8) and 255
                    val offset = if (u16(at + 2) >= 288) i32(at + 284) else 0
                    chunks(at + u16(at + 2), at + size) { chunk, kind, chunkSize ->
                        if (kind == 0x201) readType(chunk, chunkSize, packageId, offset)
                    }
                }
            }
        }
    }
    private fun chunks(start: Int, end: Int, visit: (Int, Int, Int) -> Unit) {
        var at = start
        while (at + 8 <= end) {
            val size = i32(at + 4)
            require(size >= 8 && size <= end - at)
            visit(at, u16(at), size)
            at += size
        }
    }
    private fun readStrings(at: Int, size: Int): List<String> {
        val count = i32(at + 8); require(count in 0..(size / 4))
        val start = at + i32(at + 20)
        val utf8 = i32(at + 16) and 256 != 0
        return List(count) { index ->
            var cursor = start + i32(at + u16(at + 2) + index * 4)
            fun length8(): Int {
                val first = bytes[cursor++].toInt() and 255
                return if (first and 128 == 0) first else ((first and 127) shl 8) or (bytes[cursor++].toInt() and 255)
            }
            if (utf8) {
                length8(); val length = length8()
                require(length <= at + size - cursor)
                String(bytes, cursor, length, Charsets.UTF_8)
            } else {
                val first = u16(cursor); cursor += 2
                val length = if (first and 32768 == 0) first else {
                    val second = u16(cursor); cursor += 2; ((first and 32767) shl 16) or second
                }
                require(length in 0..((at + size - cursor) / 2))
                String(bytes, cursor, length * 2, Charsets.UTF_16LE)
            }
        }
    }
    private fun readType(at: Int, size: Int, packageId: Int, typeOffset: Int) {
        val count = i32(at + 12); require(count in 0..65536)
        val header = u16(at + 2)
        val base = at + i32(at + 16)
        val typeId = (bytes[at + 8].toInt() and 255) + typeOffset
        val flags = bytes[at + 9].toInt() and 255
        val density = if (header >= 36) u16(at + 34) else 0
        repeat(count) { index ->
            val pair = at + header + index * if (flags and 2 != 0) 2 else 4
            require(pair + (if (flags and 2 != 0) 2 else 4) <= base)
            val entryIndex: Int
            val offset: Int
            when {
                flags and 1 != 0 -> { entryIndex = u16(pair); offset = u16(pair + 2) * 4 }
                flags and 2 != 0 -> { entryIndex = index; val value = u16(pair); if (value == 65535) return@repeat; offset = value * 4 }
                else -> { entryIndex = index; offset = i32(pair); if (offset == -1) return@repeat }
            }
            val entry = base + offset
            require(entry >= base && entry + 8 <= at + size)
            if (u16(entry + 2) and 1 != 0) return@repeat
            val value = entry + u16(entry)
            require(value >= entry + 8 && value + 8 <= at + size)
            val id = (packageId shl 24) or (typeId shl 16) or entryIndex
            values.getOrPut(id) { mutableListOf() }.add(Value(bytes[value + 3].toInt() and 255, i32(value + 4), density))
        }
    }
    fun color(id: Int, seen: Set<Int> = emptySet()): Int? {
        if (id in seen || seen.size >= 8) return null
        return values[id].orEmpty().firstNotNullOfOrNull { value -> when (value.type) {
            1 -> color(value.data, seen + id)
            0x1c, 0x10, 0x11 -> value.data
            0x1d -> value.data or 0xff000000.toInt()
            0x1e, 0x1f -> {
                val a = if (value.type == 0x1f) 255 else ((value.data ushr 12) and 15) * 17
                (a shl 24) or (((value.data ushr 8) and 15) * 17 shl 16) or
                    (((value.data ushr 4) and 15) * 17 shl 8) or ((value.data and 15) * 17)
            }
            else -> null
        } }
    }

    fun paths(id: Int, seen: Set<Int> = emptySet()): List<Candidate> {
        if (id in seen || seen.size >= 8) return emptyList()
        return values[id].orEmpty().flatMap { value -> when (value.type) {
            3 -> listOfNotNull(strings.getOrNull(value.data)?.let { Candidate(it, value.density) })
            1 -> paths(value.data, seen + id)
            else -> emptyList()
        } }.sortedByDescending { it.density }
    }
}
