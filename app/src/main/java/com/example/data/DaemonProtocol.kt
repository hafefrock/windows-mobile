package com.example.data

import org.json.JSONArray
import org.json.JSONObject

/** Pesan dari `winmobile-daemon` (satu objek JSON per baris). */
sealed class DaemonMessage {
    data class Progress(val id: Long, val stage: String, val done: Long, val total: Long) : DaemonMessage()

    data class Result(
        val id: Long,
        val ok: Boolean,
        val data: JSONObject?,
        val error: String?
    ) : DaemonMessage()
}

/**
 * Pembentuk permintaan dan pengurai balasan protokol IPC daemon (lihat
 * `winmobile-daemon/src/protocol.rs`). Murni data, tanpa I/O, supaya mudah diuji.
 */
object DaemonProtocol {

    /** Satu baris permintaan (tanpa `\n`). Nilai `null` dilewati; List/Map diubah ke JSON. */
    fun request(id: Long, cmd: String, vararg fields: Pair<String, Any?>): String {
        val o = JSONObject()
        o.put("id", id)
        o.put("cmd", cmd)
        for ((key, value) in fields) {
            if (value != null) o.put(key, wrap(value))
        }
        return o.toString()
    }

    private fun wrap(value: Any): Any = when (value) {
        is Map<*, *> -> JSONObject().also { obj ->
            for ((k, v) in value) if (k != null && v != null) obj.put(k.toString(), wrap(v))
        }
        is Iterable<*> -> JSONArray().also { arr ->
            for (v in value) if (v != null) arr.put(wrap(v))
        }
        is java.io.File -> value.path
        else -> value
    }

    /** Parse satu baris balasan; `null` bila bukan JSON atau bukan pesan yang dikenal. */
    fun parseLine(line: String): DaemonMessage? {
        val o = try {
            JSONObject(line)
        } catch (_: Exception) {
            return null
        }
        val id = o.optLong("id", 0L)
        return when (o.optString("type")) {
            "progress" -> DaemonMessage.Progress(
                id = id,
                stage = o.optString("stage"),
                done = o.optLong("done", 0L),
                total = o.optLong("total", 0L)
            )
            "result" -> DaemonMessage.Result(
                id = id,
                ok = o.optBoolean("ok", false),
                data = o.optJSONObject("data"),
                error = if (o.has("error")) o.optString("error") else null
            )
            else -> null
        }
    }
}
