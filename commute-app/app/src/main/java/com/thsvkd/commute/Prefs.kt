package com.thsvkd.commute

import android.content.Context

data class Config(
    val lat: Double,
    val lng: Double,
    val radiusM: Int,
    val deadlineMinutes: Int,
    val token: String,
    val chatId: String,
)

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("commute", Context.MODE_PRIVATE)

    /** 하나라도 비었거나 형식이 틀리면 null. 그때는 지오펜스를 걸지 않는다. */
    fun config(): Config? {
        val lat = sp.getString("lat", null)?.toDoubleOrNull()?.takeIf { it in -90.0..90.0 } ?: return null
        val lng = sp.getString("lng", null)?.toDoubleOrNull()?.takeIf { it in -180.0..180.0 } ?: return null
        val token = sp.getString("token", "").orEmpty().ifBlank { return null }
        val chatId = sp.getString("chatId", "").orEmpty().ifBlank { return null }
        return Config(lat, lng, sp.getInt("radiusM", 150), sp.getInt("deadline", 8 * 60 + 45), token, chatId)
    }

    fun raw(key: String): String? = sp.getString(key, null)
    fun rawInt(key: String, default: Int): Int = sp.getInt(key, default)

    fun save(lat: String, lng: String, radiusM: Int, deadlineMinutes: Int, token: String, chatId: String) {
        sp.edit()
            .putString("lat", lat.trim())
            .putString("lng", lng.trim())
            .putInt("radiusM", radiusM)
            .putInt("deadline", deadlineMinutes)
            .putString("token", token.trim())
            .putString("chatId", chatId.trim())
            .apply()
    }

    /** 마지막 지오펜스 등록이 거절된 이유. 성공하면 비운다. */
    var geofenceError: String
        get() = sp.getString("geofenceError", "").orEmpty()
        set(value) = sp.edit().putString("geofenceError", value).apply()

    /** 오늘 이미 보낼 메시지를 걸어 두었는지. 지오펜스를 여러 번 드나들어도 하루 한 번만 보낸다. */
    var lastQueuedDate: String
        get() = sp.getString("lastQueuedDate", "").orEmpty()
        set(value) = sp.edit().putString("lastQueuedDate", value).apply()
}
