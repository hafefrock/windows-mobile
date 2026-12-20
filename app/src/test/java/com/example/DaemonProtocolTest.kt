package com.example

import com.example.data.DaemonMessage
import com.example.data.DaemonProtocol
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DaemonProtocolTest {

    @Test
    fun `request memuat id, cmd, dan melewati nilai null`() {
        val o = JSONObject(DaemonProtocol.request(7, "download", "url" to "http://x", "sha256" to null))
        assertEquals(7L, o.getLong("id"))
        assertEquals("download", o.getString("cmd"))
        assertEquals("http://x", o.getString("url"))
        assertTrue(!o.has("sha256"))
    }

    @Test
    fun `list dan map menjadi array dan objek JSON asli`() {
        val o = JSONObject(
            DaemonProtocol.request(
                1, "session_start",
                "argv" to listOf("python3", "-m", "http.server"),
                "env" to mapOf("A" to "1")
            )
        )
        assertEquals(3, o.getJSONArray("argv").length())
        assertEquals("http.server", o.getJSONArray("argv").getString(2))
        assertEquals("1", o.getJSONObject("env").getString("A"))
    }

    @Test
    fun `boolean dan angka tetap bertipe asli`() {
        val o = JSONObject(DaemonProtocol.request(1, "kill", "pid" to 123, "tree" to true))
        assertEquals(123, o.getInt("pid"))
        assertEquals(true, o.getBoolean("tree"))
    }

    @Test
    fun `parse progress`() {
        val m = DaemonProtocol.parseLine("""{"id":5,"type":"progress","stage":"extract","done":10,"total":100}""")
        assertNotNull(m)
        m as DaemonMessage.Progress
        assertEquals(5L, m.id)
        assertEquals("extract", m.stage)
        assertEquals(10L, m.done)
        assertEquals(100L, m.total)
    }

    @Test
    fun `parse hasil sukses dan gagal`() {
        val ok = DaemonProtocol.parseLine("""{"id":1,"type":"result","ok":true,"data":{"a":1}}""") as DaemonMessage.Result
        assertTrue(ok.ok)
        assertEquals(1, ok.data!!.getInt("a"))
        assertNull(ok.error)

        val bad = DaemonProtocol.parseLine("""{"id":2,"type":"result","ok":false,"error":"gagal"}""") as DaemonMessage.Result
        assertTrue(!bad.ok)
        assertEquals("gagal", bad.error)
        assertNull(bad.data)
    }

    @Test
    fun `baris sampah dan tipe tak dikenal menghasilkan null`() {
        assertNull(DaemonProtocol.parseLine("bukan json"))
        assertNull(DaemonProtocol.parseLine("""{"id":1,"type":"aneh"}"""))
    }
}
