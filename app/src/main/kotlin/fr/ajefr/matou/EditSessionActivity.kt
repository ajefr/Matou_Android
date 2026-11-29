package fr.ajefr.matou

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import com.jcraft.jsch.JSch
import com.jcraft.jsch.KeyPair
import fr.ajefr.matou.core.SerialConfig
import java.io.ByteArrayOutputStream
import java.io.File

/** Formulaire de création / modification d'une session sauvegardée. */
class EditSessionActivity : Activity() {
    private lateinit var profile: Profile
    private val store by lazy { ProfileStore(this) }
    private var keyPath = ""
    /** Choix de la liste des adaptateurs : (clé vid:pid, port, nom) ; clé vide = automatique. */
    private data class DeviceChoice(val key: String, val port: Int, val name: String, val label: String)
    private var deviceChoices = listOf<DeviceChoice>()

    private fun <T : View> v(id: Int): T = findViewById(id)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_edit_session)
        JschSetup.init()
        val id = intent.getStringExtra(EXTRA_ID)
        profile = id?.let { store.get(it) } ?: Profile()
        title = getString(if (id == null) R.string.edit_new else R.string.edit_edit)
        keyPath = profile.keyPath

        val protocol = v<Spinner>(R.id.protocol)
        protocol.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, Protocol.entries.map { it.label(this) })
        protocol.setSelection(profile.protocol.ordinal)
        protocol.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            private var first = true
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, rowId: Long) {
                val p = Protocol.entries[pos]
                val portField = v<EditText>(R.id.port)
                if (!first || portField.text.isEmpty()) {
                    val current = portField.text.toString().toIntOrNull()
                    if (current == null || Protocol.entries.any { it.defaultPort == current }) portField.setText(p.defaultPort.toString())
                }
                first = false
                updateVisibility(p)
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        val theme = v<Spinner>(R.id.theme)
        theme.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, Themes.all.map { it.label(this) })
        theme.setSelection(Themes.all.indexOfFirst { it.name == profile.theme }.coerceAtLeast(0))

        v<EditText>(R.id.name).setText(profile.name)
        v<EditText>(R.id.host).setText(profile.host)
        v<EditText>(R.id.port).setText(profile.port.toString())
        v<EditText>(R.id.username).setText(profile.username)
        v<EditText>(R.id.password).setText(SecretBox.decrypt(profile.passwordEnc))
        v<EditText>(R.id.passphrase).setText(SecretBox.decrypt(profile.keyPassphraseEnc))
        v<EditText>(R.id.startup).setText(profile.startupCommands)
        v<EditText>(R.id.loginPrompt).setText(profile.loginPrompt)
        v<EditText>(R.id.passwordPrompt).setText(profile.passwordPrompt)
        v<EditText>(R.id.forwards).setText(profile.forwards)
        v<EditText>(R.id.termType).setText(profile.termType)
        v<EditText>(R.id.fontSize).setText(profile.fontSize.toString())
        v<EditText>(R.id.keepAlive).setText(profile.keepAliveSec.toString())
        v<CheckBox>(R.id.backspace).isChecked = profile.backspaceCtrlH
        v<CheckBox>(R.id.swipeArrows).isChecked = profile.swipeSendsArrows
        v<CheckBox>(R.id.legacy).isChecked = profile.legacyAlgorithms
        val logMode = v<Spinner>(R.id.logMode)
        logMode.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            listOf(getString(R.string.log_mode_off), getString(R.string.log_mode_text), getString(R.string.log_mode_raw)))
        logMode.setSelection(profile.logMode)
        updateLogFolder()
        v<Button>(R.id.pickLogFolder).setOnClickListener { startActivityForResult(LogFolder.pickIntent(), REQ_LOG_FOLDER) }
        setupSerial()
        updateKeyStatus()
        PasswordToggle.attach(v(R.id.password))
        PasswordToggle.attach(v(R.id.passphrase))

        v<Button>(R.id.pickKey).setOnClickListener {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }, REQ_KEY)
        }
        v<Button>(R.id.genKey).setOnClickListener { generateKey() }
        v<Button>(R.id.removeKey).setOnClickListener { keyPath = ""; updateKeyStatus() }
        v<Button>(R.id.save).setOnClickListener { if (save()) finish() }
        v<Button>(R.id.saveConnect).setOnClickListener {
            if (save()) {
                startActivity(Intent(this, TerminalActivity::class.java).putExtra(TerminalActivity.EXTRA_PROFILE_ID, profile.id))
                finish()
            }
        }
    }

    private fun updateVisibility(p: Protocol) {
        val ssh = p == Protocol.SSH
        val serial = p == Protocol.SERIAL
        for (id in intArrayOf(R.id.pickKey, R.id.genKey, R.id.removeKey, R.id.passphrase, R.id.keyStatus, R.id.keySection,
            R.id.forwards, R.id.forwardsTitle, R.id.legacy)) {
            v<View>(id).visibility = if (ssh) View.VISIBLE else View.GONE
        }
        // Les consoles série demandent souvent login / mot de passe : même auto-login qu'en Telnet.
        v<View>(R.id.telnetBox).visibility = if (p == Protocol.TELNET || serial) View.VISIBLE else View.GONE
        v<View>(R.id.serialBox).visibility = if (serial) View.VISIBLE else View.GONE
        v<View>(R.id.hostRow).visibility = if (serial) View.GONE else View.VISIBLE
        v<View>(R.id.keepAlive).visibility = if (serial) View.GONE else View.VISIBLE
    }

    private fun setupSerial() {
        fun spinner(id: Int, items: List<String>, selected: Int) = v<Spinner>(id).apply {
            adapter = ArrayAdapter(this@EditSessionActivity, android.R.layout.simple_spinner_dropdown_item, items)
            setSelection(selected.coerceIn(0, items.size - 1))
        }
        val baud = v<AutoCompleteTextView>(R.id.baudRate)
        baud.setAdapter(ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, SerialConfig.COMMON_BAUD_RATES.map { it.toString() }))
        baud.setText(profile.baudRate.toString())
        baud.setOnClickListener { baud.showDropDown() }
        spinner(R.id.dataBits, DATA_BITS.map { getString(R.string.serial_data_bits, it) }, DATA_BITS.indexOf(profile.dataBits))
        spinner(R.id.parity, listOf(R.string.parity_none, R.string.parity_odd, R.string.parity_even, R.string.parity_mark, R.string.parity_space)
            .map { getString(it) }, profile.parity)
        spinner(R.id.stopBits, STOP_BITS.map { getString(R.string.serial_stop_bits, if (it == SerialConfig.STOP_1_5) "1.5" else it.toString()) },
            STOP_BITS.indexOf(profile.stopBits))
        spinner(R.id.flowControl, SerialConfig.Flow.entries.map {
            if (it == SerialConfig.Flow.NONE) getString(R.string.flow_none) else getString(R.string.flow_named, it.short)
        }, profile.flowControl.ordinal)
        v<CheckBox>(R.id.localEcho).isChecked = profile.localEcho
        v<Button>(R.id.serialRefresh).setOnClickListener { refreshDevices(keepSelection = true) }
        refreshDevices(keepSelection = false)
    }

    /** Remplit la liste des adaptateurs branchés (plus celui de la session s'il est débranché). */
    private fun refreshDevices(keepSelection: Boolean) {
        val spinner = v<Spinner>(R.id.serialDevice)
        val previous = if (keepSelection) deviceChoices.getOrNull(spinner.selectedItemPosition) else null
        val wantedKey = previous?.key ?: profile.serialDevice
        val wantedPort = previous?.port ?: profile.serialPort
        val found = runCatching { SerialDevices.list(this) }.getOrDefault(emptyList())
        val choices = mutableListOf(DeviceChoice("", 0, "", getString(R.string.serial_auto)))
        found.forEach { choices += DeviceChoice(it.key, it.portIndex, SerialDevices.name(it.driver) +
            (if (it.portCount > 1) " #${it.portIndex + 1}" else ""), it.label()) }
        if (wantedKey.isNotEmpty() && choices.none { it.key.equals(wantedKey, true) && it.port == wantedPort }) {
            val name = profile.serialDeviceName.ifBlank { wantedKey }
            choices += DeviceChoice(wantedKey, wantedPort, name, getString(R.string.serial_unplugged, "$name ($wantedKey)"))
        }
        deviceChoices = choices
        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, choices.map { it.label })
        spinner.setSelection(choices.indexOfFirst { it.key.equals(wantedKey, true) && it.port == wantedPort }.coerceAtLeast(0))
        v<TextView>(R.id.serialHelp).text = if (found.isEmpty()) getString(R.string.serial_help)
            else resources.getQuantityString(R.plurals.serial_found, found.size, found.size)
    }

    private fun updateLogFolder() {
        v<TextView>(R.id.logFolder).text = getString(R.string.log_folder_is, LogFolder.describe(this))
    }

    private fun keyDir() = File(filesDir, "keys").apply { mkdirs() }

    private fun updateKeyStatus() {
        v<TextView>(R.id.keyStatus).text = if (keyPath.isNotEmpty() && File(keyPath).exists()) {
            val pub = File("$keyPath.pub")
            getString(if (pub.exists()) R.string.key_set_with_pub else R.string.key_set, File(keyPath).name)
        } else getString(R.string.key_none)
        v<TextView>(R.id.keyStatus).setOnLongClickListener {
            val pub = File("$keyPath.pub")
            if (pub.exists()) Clipboard.copy(this, pub.readText().trim())
            true
        }
    }

    @Deprecated("API Activity simple, suffisante ici")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_LOG_FOLDER) {
            if (resultCode == RESULT_OK) data?.data?.let { runCatching { LogFolder.set(this, it) } }
            updateLogFolder()
            return
        }
        if (requestCode != REQ_KEY || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        runCatching {
            val bytes = contentResolver.openInputStream(uri)!!.use { it.readBytes() }
            if (bytes.size > 64 * 1024) throw Exception(getString(R.string.key_too_big))
            // Vérifie que JSch sait lire la clé avant de l'enregistrer.
            KeyPair.load(JSch(), bytes, null).dispose()
            val f = File(keyDir(), "${profile.id}.key")
            f.writeBytes(bytes)
            File(f.path + ".pub").delete()
            keyPath = f.absolutePath
            updateKeyStatus()
        }.onFailure { Toast.makeText(this, getString(R.string.key_unreadable, it.message), Toast.LENGTH_LONG).show() }
    }

    private fun generateKey() {
        runCatching {
            val kp = KeyPair.genKeyPair(JSch(), KeyPair.ED25519)
            val priv = ByteArrayOutputStream().also { kp.writeOpenSSHv1PrivateKey(it, null) }.toByteArray()
            val pub = ByteArrayOutputStream().also { kp.writePublicKey(it, "matou@android") }.toByteArray()
            kp.dispose()
            val f = File(keyDir(), "${profile.id}.key")
            f.writeBytes(priv)
            File(f.path + ".pub").writeBytes(pub)
            keyPath = f.absolutePath
            updateKeyStatus()
            val pubText = String(pub).trim()
            AlertDialog.Builder(this)
                .setTitle(R.string.key_generated_title)
                .setMessage(getString(R.string.key_generated_message, pubText))
                .setPositiveButton(R.string.copy) { _, _ -> Clipboard.copy(this, pubText) }
                .setNegativeButton(R.string.close, null)
                .show()
        }.onFailure { Toast.makeText(this, getString(R.string.key_generate_failed, it.message), Toast.LENGTH_LONG).show() }
    }

    private fun save(): Boolean {
        val host = v<EditText>(R.id.host).text.toString().trim()
        val proto = Protocol.entries[v<Spinner>(R.id.protocol).selectedItemPosition]
        if (host.isEmpty() && proto != Protocol.SERIAL) { v<EditText>(R.id.host).error = getString(R.string.error_host_required); return false }
        val baud = v<AutoCompleteTextView>(R.id.baudRate).text.toString().trim().toIntOrNull()
        if (proto == Protocol.SERIAL && (baud == null || baud !in 50..12_000_000)) {
            v<AutoCompleteTextView>(R.id.baudRate).error = getString(R.string.error_bad_baud)
            return false
        }
        val badForward = v<EditText>(R.id.forwards).text.lines()
            .firstOrNull { it.isNotBlank() && !it.trim().startsWith("#") && Forward.parse(it) == null }
        if (proto == Protocol.SSH && badForward != null) {
            v<EditText>(R.id.forwards).error = getString(R.string.error_bad_forward, badForward)
            return false
        }
        profile.apply {
            name = v<EditText>(R.id.name).text.toString().trim()
            protocol = proto
            this.host = host
            port = v<EditText>(R.id.port).text.toString().toIntOrNull() ?: proto.defaultPort
            username = v<EditText>(R.id.username).text.toString().trim()
            passwordEnc = SecretBox.encrypt(v<EditText>(R.id.password).text.toString())
            keyPath = this@EditSessionActivity.keyPath
            keyPassphraseEnc = SecretBox.encrypt(v<EditText>(R.id.passphrase).text.toString())
            startupCommands = v<EditText>(R.id.startup).text.toString()
            loginPrompt = v<EditText>(R.id.loginPrompt).text.toString()
            passwordPrompt = v<EditText>(R.id.passwordPrompt).text.toString()
            forwards = v<EditText>(R.id.forwards).text.toString()
            termType = v<EditText>(R.id.termType).text.toString().trim().ifEmpty { "xterm-256color" }
            fontSize = v<EditText>(R.id.fontSize).text.toString().toFloatOrNull()?.coerceIn(6f, 40f) ?: 13f
            keepAliveSec = v<EditText>(R.id.keepAlive).text.toString().toIntOrNull() ?: 30
            backspaceCtrlH = v<CheckBox>(R.id.backspace).isChecked
            swipeSendsArrows = v<CheckBox>(R.id.swipeArrows).isChecked
            legacyAlgorithms = v<CheckBox>(R.id.legacy).isChecked
            logMode = v<Spinner>(R.id.logMode).selectedItemPosition.coerceIn(0, 2)
            theme = Themes.all[v<Spinner>(R.id.theme).selectedItemPosition].name
            if (proto == Protocol.SERIAL) {
                val dev = deviceChoices.getOrNull(v<Spinner>(R.id.serialDevice).selectedItemPosition)
                serialDevice = dev?.key ?: ""
                serialPort = dev?.port ?: 0
                serialDeviceName = dev?.name ?: ""
                baudRate = baud ?: 115200
                dataBits = DATA_BITS[v<Spinner>(R.id.dataBits).selectedItemPosition]
                parity = v<Spinner>(R.id.parity).selectedItemPosition
                stopBits = STOP_BITS[v<Spinner>(R.id.stopBits).selectedItemPosition]
                flowControl = SerialConfig.Flow.entries[v<Spinner>(R.id.flowControl).selectedItemPosition]
                localEcho = v<CheckBox>(R.id.localEcho).isChecked
                port = 0
            }
        }
        store.upsert(profile)
        return true
    }

    companion object {
        const val EXTRA_ID = "id"
        private const val REQ_KEY = 1
        private const val REQ_LOG_FOLDER = 2
        private val DATA_BITS = listOf(8, 7, 6, 5)
        private val STOP_BITS = listOf(SerialConfig.STOP_1, SerialConfig.STOP_1_5, SerialConfig.STOP_2)
    }
}
