package com.midegg.app.engine

import com.midegg.app.midi.MidiEvent
import com.midegg.app.model.AppSettings
import com.midegg.app.model.KeyMapping
import com.midegg.app.model.TriggerType

class MappingEngine(
    private val tap: (KeyMapping) -> Unit,
    private val down: (KeyMapping) -> Unit = {},
    private val up: (KeyMapping) -> Unit = {}
) {
    private val lastFire = HashMap<Int, Long>()
    private val heldNotes = HashSet<Int>()
    private var settings: AppSettings = AppSettings()

    fun updateSettings(s: AppSettings) {
        settings = s
        heldNotes.clear()
    }

    fun onMidiEvent(ev: MidiEvent) {
        if (!settings.enabled) return
        when (ev.type) {
            MidiEvent.Type.NOTE_ON -> handleNoteOn(ev)
            MidiEvent.Type.NOTE_OFF -> handleNoteOff(ev)
            else -> {}
        }
    }

    private fun handleNoteOn(ev: MidiEvent) {
        if (ev.velocity < settings.velocityThreshold) return
        val mapping = settings.mappings.firstOrNull { it.note == ev.note } ?: return
        val now = System.currentTimeMillis()
        val last = lastFire[ev.note]
        if (last != null && now - last < settings.minIntervalMs) return
        lastFire[ev.note] = now

        when (mapping.type) {
            TriggerType.TAP -> tap(mapping)
            TriggerType.HOLD -> {
                if (heldNotes.add(ev.note)) down(mapping)
            }
        }
    }

    private fun handleNoteOff(ev: MidiEvent) {
        val mapping = settings.mappings.firstOrNull { it.note == ev.note } ?: return
        if (mapping.type == TriggerType.HOLD && heldNotes.remove(ev.note)) {
            up(mapping)
        }
    }

    fun reset() {
        lastFire.clear()
        heldNotes.clear()
    }
}
