package com.midegg.app.midi

data class MidiEvent(
    val type: Type,
    val channel: Int,
    val note: Int = 0,
    val velocity: Int = 0,
    val raw: ByteArray = ByteArray(0)
) {
    enum class Type { NOTE_ON, NOTE_OFF, CC, UNKNOWN }
}

class MidiParser {
    private var runningStatus = -1
    private val pending = ArrayList<Int>()

    fun feed(data: ByteArray): List<MidiEvent> {
        val out = ArrayList<MidiEvent>()
        for (b in data) {
            val v = b.toInt() and 0xFF
            if (v and 0x80 != 0) {
                pending.clear()
                pending.add(v)
                runningStatus = v
            } else {
                if (pending.isEmpty()) {
                    if (runningStatus >= 0) pending.add(runningStatus) else continue
                }
                pending.add(v)
            }
            val ev = tryAssemble()
            if (ev != null) out.add(ev)
        }
        return out
    }

    private fun tryAssemble(): MidiEvent? {
        if (pending.size < 1) return null
        val status = pending[0]
        val type = status and 0xF0
        return when {
            type in intArrayOf(0x80, 0x90, 0xA0, 0xB0, 0xE0) && pending.size >= 3 -> {
                val channel = status and 0x0F
                val d1 = pending[1]
                val d2 = pending[2]
                pending.clear()
                when (type) {
                    0x90 -> if (d2 == 0) {
                        MidiEvent(MidiEvent.Type.NOTE_OFF, channel, d1, 0, byteArrayOf(status.toByte(), d1.toByte(), d2.toByte()))
                    } else {
                        MidiEvent(MidiEvent.Type.NOTE_ON, channel, d1, d2, byteArrayOf(status.toByte(), d1.toByte(), d2.toByte()))
                    }
                    0x80 -> MidiEvent(MidiEvent.Type.NOTE_OFF, channel, d1, d2, byteArrayOf(status.toByte(), d1.toByte(), d2.toByte()))
                    0xB0 -> MidiEvent(MidiEvent.Type.CC, channel, d1, d2, byteArrayOf(status.toByte(), d1.toByte(), d2.toByte()))
                    else -> MidiEvent(MidiEvent.Type.UNKNOWN, channel, d1, d2, byteArrayOf(status.toByte(), d1.toByte(), d2.toByte()))
                }
            }
            else -> null
        }
    }

    fun reset() {
        runningStatus = -1
        pending.clear()
    }
}
