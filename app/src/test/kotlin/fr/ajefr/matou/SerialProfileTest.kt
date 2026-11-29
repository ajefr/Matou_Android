package fr.ajefr.matou

import fr.ajefr.matou.core.SerialConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class SerialProfileTest {
    private val app get() = RuntimeEnvironment.getApplication()

    @Test fun serialSettingsSurviveSaving() {
        val p = Profile(name = "Router console", protocol = Protocol.SERIAL, serialDevice = "1a86:7523", serialDeviceName = "CH340",
            serialPort = 1, baudRate = 9600, dataBits = 7, parity = SerialConfig.PARITY_EVEN, stopBits = SerialConfig.STOP_2,
            flowControl = SerialConfig.Flow.RTS_CTS, localEcho = true)
        val back = Profile.fromJson(p.toJson())
        assertEquals(p, back)
        assertEquals("serial  CH340  9600 7E2 RTS/CTS", back.summary)
    }

    @Test fun oldProfilesGetSerialDefaults() {
        val old = Profile.fromJson(org.json.JSONObject("""{"id":"x","protocol":"SSH","host":"h","port":22}"""))
        assertEquals("115200 8N1", old.serialConfig().describe())
        assertEquals(false, old.localEcho)
    }

    @Test fun quickConnectSerial() {
        val p = Profile.parseQuick("serial://9600 8N1")!!
        assertEquals(Protocol.SERIAL, p.protocol)
        assertEquals(9600, p.baudRate)
        assertEquals(115200, Profile.parseQuick("serial")!!.baudRate)
        assertNull(Profile.parseQuick("serial://fast"))
        assertEquals("USB 9600", p.displayName())
    }

    @Test fun noAdapterGivesClearMessage() {
        val p = Profile(protocol = Protocol.SERIAL)
        val e = runCatching { SerialTransport(app, p).connect(80, 24) }.exceptionOrNull()
        assertTrue(e?.message, e?.message?.contains("no USB serial adapter found") == true)
        val named = Profile(protocol = Protocol.SERIAL, serialDevice = "1a86:7523", serialDeviceName = "CH340")
        val e2 = runCatching { SerialTransport(app, named).connect(80, 24) }.exceptionOrNull()
        assertEquals("adapter CH340 is not plugged in", e2?.message)
    }
}
