package com.midegg.app.model

import org.json.JSONArray
import org.json.JSONObject

enum class TriggerType { TAP, HOLD }

data class KeyMapping(
    val note: Int = 60,
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    val isNormalized: Boolean = true,
    val type: TriggerType = TriggerType.TAP,
    val label: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("note", note)
        put("x", x.toDouble())
        put("y", y.toDouble())
        put("normalized", isNormalized)
        put("type", type.name)
        put("label", label)
    }

    companion object {
        fun fromJson(o: JSONObject): KeyMapping = KeyMapping(
            note = o.optInt("note", 60),
            x = o.optDouble("x", 0.5).toFloat(),
            y = o.optDouble("y", 0.5).toFloat(),
            isNormalized = o.optBoolean("normalized", true),
            type = runCatching { TriggerType.valueOf(o.optString("type", "TAP")) }.getOrDefault(TriggerType.TAP),
            label = o.optString("label", "")
        )
    }
}

data class AppSettings(
    val mappings: MutableList<KeyMapping> = mutableListOf(),
    val velocityThreshold: Int = 1,
    val minIntervalMs: Long = 80,
    val enabled: Boolean = true
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("velocityThreshold", velocityThreshold)
        put("minIntervalMs", minIntervalMs)
        put("enabled", enabled)
        val arr = JSONArray()
        mappings.forEach { arr.put(it.toJson()) }
        put("mappings", arr)
    }

    companion object {
        fun fromJson(o: JSONObject): AppSettings {
            val list = mutableListOf<KeyMapping>()
            val arr = o.optJSONArray("mappings")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    list.add(KeyMapping.fromJson(arr.optJSONObject(i)))
                }
            }
            return AppSettings(
                mappings = list,
                velocityThreshold = o.optInt("velocityThreshold", 1),
                minIntervalMs = o.optLong("minIntervalMs", 80),
                enabled = o.optBoolean("enabled", true)
            )
        }
    }
}
