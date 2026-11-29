package fr.ajefr.matou.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SerialConfigTest {
    @Test fun describeDefault() {
        assertEquals("115200 8N1", SerialConfig().describe())
    }

    @Test fun describeOtherFrames() {
        assertEquals("9600 7E2 RTS/CTS", SerialConfig(9600, 7, SerialConfig.PARITY_EVEN, SerialConfig.STOP_2, SerialConfig.Flow.RTS_CTS).describe())
        assertEquals("4800 5O1.5", SerialConfig(4800, 5, SerialConfig.PARITY_ODD, SerialConfig.STOP_1_5).describe())
    }

    @Test fun parseShortForms() {
        assertEquals(SerialConfig(9600), SerialConfig.parse("9600"))
        assertEquals(SerialConfig(115200), SerialConfig.parse("115200 8N1"))
        assertEquals(SerialConfig(9600, 7, SerialConfig.PARITY_EVEN, SerialConfig.STOP_1), SerialConfig.parse("9600,7,E,1"))
        assertEquals(SerialConfig(57600, 8, SerialConfig.PARITY_NONE, SerialConfig.STOP_2, SerialConfig.Flow.RTS_CTS),
            SerialConfig.parse("57600 8n2 rts/cts"))
        assertEquals(SerialConfig(1200, 8, SerialConfig.PARITY_SPACE, SerialConfig.STOP_1_5), SerialConfig.parse("1200 8S1.5"))
    }

    @Test fun parseRejectsGarbage() {
        assertNull(SerialConfig.parse(""))
        assertNull(SerialConfig.parse("fast"))
        assertNull(SerialConfig.parse("0 8N1"))
    }

    @Test fun parseRoundTripsDescribe() {
        val c = SerialConfig(230400, 6, SerialConfig.PARITY_MARK, SerialConfig.STOP_2, SerialConfig.Flow.XON_XOFF)
        assertEquals(c, SerialConfig.parse(c.describe()))
    }

    @Test fun sanitizedFixesBadValues() {
        assertEquals(SerialConfig(), SerialConfig(-5, 12, 9, 7).sanitized())
    }
}
