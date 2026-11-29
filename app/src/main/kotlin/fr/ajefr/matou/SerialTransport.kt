package fr.ajefr.matou

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import com.hoho.android.usbserial.driver.UsbSerialDriver
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import com.hoho.android.usbserial.util.XonXoffFilter
import fr.ajefr.matou.core.SerialConfig
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Adaptateurs USB série branchés, reconnus par usb-serial-for-android. */
object SerialDevices {
    /** Un port utilisable : adaptateur + numéro de port. */
    data class Entry(val driver: UsbSerialDriver, val portIndex: Int) {
        val device: UsbDevice get() = driver.device
        val key: String get() = keyOf(device)
        val portCount: Int get() = driver.ports.size

        /** « CH340 (1a86:7523) », « FT2232H port 2 (0403:6010) ». */
        fun label(): String = buildString {
            append(name(driver))
            if (portCount > 1) append(" port ").append(portIndex + 1)
            append(" (").append(key).append(')')
        }
    }

    fun keyOf(d: UsbDevice) = "%04x:%04x".format(d.vendorId, d.productId)

    /** Nom du produit annoncé par l'adaptateur, ou à défaut celui de la puce. */
    fun name(driver: UsbSerialDriver): String {
        val product = runCatching { driver.device.productName }.getOrNull()?.trim()
        if (!product.isNullOrEmpty()) return product
        return when (driver.javaClass.simpleName) {
            "Ch34xSerialDriver" -> "CH34x"
            "Cp21xxSerialDriver" -> "CP210x"
            "FtdiSerialDriver" -> "FTDI"
            "ProlificSerialDriver" -> "PL2303"
            "CdcAcmSerialDriver" -> "CDC-ACM"
            else -> driver.javaClass.simpleName.removeSuffix("SerialDriver")
        }
    }

    fun list(context: Context): List<Entry> {
        val usb = context.getSystemService(UsbManager::class.java) ?: return emptyList()
        return UsbSerialProber.getDefaultProber().findAllDrivers(usb)
            .sortedBy { keyOf(it.device) }
            .flatMap { d -> d.ports.indices.map { Entry(d, it) } }
    }

    /** Port demandé par la session ; « auto » (clé vide) = premier adaptateur branché. */
    fun find(context: Context, key: String, portIndex: Int): Entry? {
        val all = list(context)
        if (key.isBlank()) return all.firstOrNull()
        val same = all.filter { it.key.equals(key, ignoreCase = true) }
        return same.firstOrNull { it.portIndex == portIndex } ?: same.firstOrNull()
    }
}

/**
 * Liaison série sur un adaptateur USB OTG (CH340/CH341, CP210x, FTDI, PL2303, CDC-ACM),
 * sans root, grâce aux pilotes en espace utilisateur de usb-serial-for-android.
 */
class SerialTransport(private val context: Context, private val profile: Profile) : Transport {
    private val usb = context.getSystemService(UsbManager::class.java)
    @Volatile private var port: UsbSerialPort? = null
    @Volatile private var closed = false
    @Volatile private var detached = false
    private var device: UsbDevice? = null
    private var xonFilter: XonXoffFilter? = null
    private var detachReceiver: BroadcastReceiver? = null
    override val banner = mutableListOf<String>()

    override fun connect(cols: Int, rows: Int) {
        if (usb == null) throw Exception(context.getString(R.string.serial_no_usb_host))
        val entry = SerialDevices.find(context, profile.serialDevice, profile.serialPort)
            ?: throw Exception(context.getString(
                if (profile.serialDevice.isBlank()) R.string.serial_no_adapter else R.string.serial_adapter_missing,
                profile.serialDeviceName.ifBlank { profile.serialDevice }))
        val dev = entry.device
        device = dev
        if (!usb.hasPermission(dev)) requestPermission(dev)
        if (closed) throw Exception(context.getString(R.string.prompt_cancelled))
        val connection = usb.openDevice(dev) ?: throw Exception(context.getString(R.string.serial_open_failed))
        val p = entry.driver.ports[entry.portIndex]
        val cfg = profile.serialConfig()
        try {
            p.open(connection)
            try {
                p.setParameters(cfg.baudRate, cfg.dataBits, cfg.stopBits, cfg.parity)
            } catch (e: UnsupportedOperationException) {
                throw Exception(context.getString(R.string.serial_unsupported, cfg.describe()))
            }
            // Comme PuTTY / screen : DTR et RTS actifs à l'ouverture (les cartes ESP32 restent ainsi en marche).
            runCatching { p.setDTR(true) }
            runCatching { p.setRTS(true) }
            applyFlowControl(p, cfg.flow)
        } catch (e: Throwable) {
            runCatching { p.close() }
            throw if (e is IOException) Exception(context.getString(R.string.serial_open_failed) + " (" + e.message + ")") else e
        }
        port = p
        registerDetach()
        banner += context.getString(R.string.serial_opened, entry.label(), cfg.describe())
    }

    private fun applyFlowControl(p: UsbSerialPort, flow: SerialConfig.Flow) {
        val supported = runCatching { p.supportedFlowControl }.getOrNull() ?: return
        val wanted = when (flow) {
            SerialConfig.Flow.NONE -> return
            SerialConfig.Flow.RTS_CTS -> UsbSerialPort.FlowControl.RTS_CTS
            SerialConfig.Flow.DTR_DSR -> UsbSerialPort.FlowControl.DTR_DSR
            SerialConfig.Flow.XON_XOFF -> UsbSerialPort.FlowControl.XON_XOFF
        }
        when {
            wanted in supported -> p.flowControl = wanted
            // Certaines puces (CDC-ACM, CH34x…) ne font XON/XOFF qu'« en ligne » : on filtre nous-mêmes.
            wanted == UsbSerialPort.FlowControl.XON_XOFF && UsbSerialPort.FlowControl.XON_XOFF_INLINE in supported -> {
                p.flowControl = UsbSerialPort.FlowControl.XON_XOFF_INLINE
                xonFilter = XonXoffFilter()
            }
            else -> banner += context.getString(R.string.serial_flow_unsupported, flow.short)
        }
    }

    private fun requestPermission(dev: UsbDevice) {
        val latch = CountDownLatch(1)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) { latch.countDown() }
        }
        register(receiver, IntentFilter(ACTION_USB_PERMISSION))
        try {
            // Android 12+ exige un PendingIntent mutable (le système y ajoute EXTRA_PERMISSION_GRANTED),
            // et Android 14+ un intent qui vise explicitement notre paquet.
            val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val pi = PendingIntent.getBroadcast(context, 0, Intent(ACTION_USB_PERMISSION).setPackage(context.packageName), flags)
            usb!!.requestPermission(dev, pi)
            latch.await(2, TimeUnit.MINUTES)
        } finally {
            runCatching { context.unregisterReceiver(receiver) }
        }
        if (!usb!!.hasPermission(dev)) throw Exception(context.getString(R.string.serial_permission_denied))
    }

    private fun registerDetach() {
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                val d: UsbDevice? = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                    else @Suppress("DEPRECATION") intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
                if (d != null && d.deviceName == device?.deviceName) {
                    detached = true
                    // Débloque read() : la session affiche « déconnecté » et Entrée relance l'ouverture.
                    runCatching { port?.close() }
                }
            }
        }
        detachReceiver = r
        register(r, IntentFilter(UsbManager.ACTION_USB_DEVICE_DETACHED))
    }

    // Avant Android 13 il n'y a pas de drapeau d'export ; les deux actions sont envoyées par le système ou par nous.
    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private fun register(r: BroadcastReceiver, f: IntentFilter) {
        if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(r, f, Context.RECEIVER_NOT_EXPORTED)
        else context.registerReceiver(r, f)
    }

    override fun read(buf: ByteArray): Int {
        while (!closed) {
            val p = port ?: return -1
            val n = try {
                // Délai 0 = lecture bloquante par UsbRequest, sans perte de données (contrairement à bulkTransfer).
                p.read(buf, 0)
            } catch (e: Exception) {
                // IOException, ou NullPointerException si le port est fermé par un autre thread pendant la lecture.
                if (detached) throw IOException(context.getString(R.string.serial_detached), e)
                if (closed) return -1
                throw IOException(context.getString(R.string.serial_lost), e)
            }
            if (detached) throw IOException(context.getString(R.string.serial_detached))
            if (n <= 0) continue
            val f = xonFilter ?: return n
            val out = f.filter(buf.copyOf(n))
            if (out.isEmpty()) continue
            out.copyInto(buf)
            return out.size
        }
        return -1
    }

    override fun write(data: ByteArray) {
        val p = port ?: throw IOException(context.getString(R.string.serial_lost))
        p.write(data, WRITE_TIMEOUT_MS)
    }

    /** Pas de taille de fenêtre sur une liaison série. */
    override fun resize(cols: Int, rows: Int, widthPx: Int, heightPx: Int) {}

    override fun close() {
        closed = true
        detachReceiver?.let { runCatching { context.unregisterReceiver(it) } }
        detachReceiver = null
        port?.let { p -> runCatching { p.close() } }
        port = null
    }

    companion object {
        const val ACTION_USB_PERMISSION = "fr.ajefr.matou.USB_PERMISSION"
        private const val WRITE_TIMEOUT_MS = 2000
    }
}
