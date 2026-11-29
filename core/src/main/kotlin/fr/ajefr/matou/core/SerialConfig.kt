package fr.ajefr.matou.core

/**
 * Réglages d'une liaison série (vitesse, format de trame, contrôle de flux),
 * indépendants d'Android. Les codes de parité et de bits d'arrêt sont ceux de
 * usb-serial-for-android (UsbSerialPort.PARITY_* et STOPBITS_*).
 */
data class SerialConfig(
    val baudRate: Int = 115200,
    val dataBits: Int = 8,
    val parity: Int = PARITY_NONE,
    val stopBits: Int = STOP_1,
    val flow: Flow = Flow.NONE,
) {
    enum class Flow(val short: String) { NONE(""), RTS_CTS("RTS/CTS"), DTR_DSR("DTR/DSR"), XON_XOFF("XON/XOFF") }

    /** Notation courte habituelle : « 115200 8N1 », « 9600 7E2 RTS/CTS ». */
    fun describe(): String = buildString {
        append(baudRate).append(' ').append(dataBits).append(PARITY_LETTERS[parity.coerceIn(0, 4)])
        append(if (stopBits == STOP_1_5) "1.5" else stopBits.toString())
        if (flow != Flow.NONE) append(' ').append(flow.short)
    }

    /** Ramène les valeurs hors limites (fichier modifié à la main) à des valeurs valides. */
    fun sanitized() = SerialConfig(
        baudRate = baudRate.takeIf { it in 50..12_000_000 } ?: 115200,
        dataBits = dataBits.takeIf { it in 5..8 } ?: 8,
        parity = parity.takeIf { it in 0..4 } ?: PARITY_NONE,
        stopBits = stopBits.takeIf { it == STOP_1 || it == STOP_2 || it == STOP_1_5 } ?: STOP_1,
        flow = flow,
    )

    companion object {
        const val PARITY_NONE = 0
        const val PARITY_ODD = 1
        const val PARITY_EVEN = 2
        const val PARITY_MARK = 3
        const val PARITY_SPACE = 4
        const val STOP_1 = 1
        const val STOP_2 = 2
        const val STOP_1_5 = 3

        private const val PARITY_LETTERS = "NOEMS"

        /** Vitesses proposées dans le formulaire (toute autre valeur peut être saisie). */
        val COMMON_BAUD_RATES = listOf(300, 1200, 2400, 4800, 9600, 19200, 38400, 57600, 74880, 115200,
            230400, 250000, 460800, 500000, 921600, 1000000, 1500000, 2000000, 3000000)

        /**
         * Lit une notation courte (« 9600 », « 115200 8N1 », « 9600,7,E,1 », « 57600 8n2 rts/cts »).
         * Renvoie null si la vitesse est absente ou illisible.
         */
        fun parse(text: String): SerialConfig? {
            val tokens = text.trim().split(Regex("[\\s,]+")).filter { it.isNotEmpty() }
            val baud = tokens.firstOrNull()?.toIntOrNull()?.takeIf { it in 50..12_000_000 } ?: return null
            var cfg = SerialConfig(baudRate = baud)
            val rest = tokens.drop(1).map { it.uppercase() }
            val frame = Regex("([5-8])([NOEMS])(1\\.5|1|2)")
            val joined = rest.takeWhile { it.toIntOrNull() != null || it.length == 1 || it == "1.5" }.joinToString("")
            val m = rest.firstNotNullOfOrNull { frame.matchEntire(it) } ?: frame.matchEntire(joined)
            if (m != null) {
                cfg = cfg.copy(
                    dataBits = m.groupValues[1].toInt(),
                    parity = PARITY_LETTERS.indexOf(m.groupValues[2][0]),
                    stopBits = when (m.groupValues[3]) { "2" -> STOP_2; "1.5" -> STOP_1_5; else -> STOP_1 },
                )
            }
            val flow = rest.firstNotNullOfOrNull { t -> Flow.entries.firstOrNull { it != Flow.NONE && it.short == t } }
            if (flow != null) cfg = cfg.copy(flow = flow)
            return cfg
        }
    }
}
