package com.lammy36.hotspotfaker

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

class MainActivity : android.app.Activity() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val wifiManager by lazy { applicationContext.getSystemService(WIFI_SERVICE) as WifiManager }
    private val preferences by lazy { getSharedPreferences("hotspot_presets", MODE_PRIVATE) }

    private var reservation: WifiManager.LocalOnlyHotspotReservation? = null
    private var isStarting = false
    private var cancelStartRequested = false
    private var networkName: String? = null
    private var networkPassword: String? = null

    private lateinit var statusView: TextView
    private lateinit var networkNameView: TextView
    private lateinit var networkPasswordView: TextView
    private lateinit var startButton: Button
    private lateinit var stopButton: Button
    private lateinit var copyButton: Button
    private lateinit var shareButton: Button
    private lateinit var saveButton: Button
    private lateinit var presetsContainer: LinearLayout

    private val hotspotCallback = object : WifiManager.LocalOnlyHotspotCallback() {
        override fun onStarted(startedReservation: WifiManager.LocalOnlyHotspotReservation) {
            if (isDestroyed || cancelStartRequested) {
                cancelStartRequested = false
                isStarting = false
                startedReservation.close()
                if (!isDestroyed) renderHotspotState("Hotspot stopped")
                return
            }
            reservation = startedReservation
            isStarting = false
            val configuration = startedReservation.wifiConfiguration
            networkName = configuration?.SSID?.trim('"')
            networkPassword = configuration?.preSharedKey?.trim('"')
            if (networkName.isNullOrBlank() || networkPassword.isNullOrBlank()) {
                startedReservation.close()
                reservation = null
                networkName = null
                networkPassword = null
                renderHotspotState("Android started the hotspot, but its credentials are unavailable.")
                return
            }
            renderHotspotState("Hotspot is running")
        }

        override fun onStopped() {
            reservation = null
            isStarting = false
            networkName = null
            networkPassword = null
            if (!isDestroyed) renderHotspotState("Hotspot stopped")
        }

        override fun onFailed(reason: Int) {
            reservation = null
            isStarting = false
            networkName = null
            networkPassword = null
            val message = if (cancelStartRequested) {
                "Hotspot stopped"
            } else when (reason) {
                WifiManager.LocalOnlyHotspotCallback.ERROR_NO_CHANNEL -> "No Wi-Fi channel is available. Try again later."
                WifiManager.LocalOnlyHotspotCallback.ERROR_INCOMPATIBLE_MODE -> "Turn off tethering or Wi-Fi Direct, then try again."
                WifiManager.LocalOnlyHotspotCallback.ERROR_TETHERING_DISALLOWED -> "Hotspot use is restricted on this device."
                WifiManager.LocalOnlyHotspotCallback.ERROR_GENERIC -> "Android could not start the hotspot."
                else -> "Android could not start the hotspot (error $reason)."
            }
            cancelStartRequested = false
            if (!isDestroyed) renderHotspotState(message)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(245, 247, 251)
        window.navigationBarColor = android.graphics.Color.rgb(245, 247, 251)
        createContent()
        renderHotspotState("Hotspot is off")
        renderPresets()
    }

    override fun onDestroy() {
        reservation?.close()
        reservation = null
        super.onDestroy()
    }

    private fun createContent() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(26), dp(24), dp(30))
            setBackgroundColor(0xFFF5F7FB.toInt())
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            page.setOnApplyWindowInsetsListener { view, insets ->
                val systemBars = insets.getInsets(WindowInsets.Type.systemBars())
                view.setPadding(dp(24), dp(26) + systemBars.top, dp(24), dp(30) + systemBars.bottom)
                insets
            }
        }
        val scrollView = ScrollView(this).apply {
            isFillViewport = true
            addView(page)
        }

        page.addView(text("Hotspot Faker", 30, 0xFF17243A.toInt(), bold = true))
        page.addView(text(
            "Create a real local-only hotspot for nearby devices. Android assigns its network name and password.",
            15,
            0xFF596579.toInt(),
            top = 8,
            bottom = 20
        ))

        statusView = text("Hotspot is off", 15, 0xFF356AE6.toInt(), bold = true).apply {
            setPadding(dp(14), dp(12), dp(14), dp(12))
            setBackgroundColor(0xFFE8EEFF.toInt())
        }
        page.addView(statusView, matchWidth())

        page.addView(text("Network credentials", 19, 0xFF17243A.toInt(), bold = true, top = 24, bottom = 10))
        networkNameView = credentialLine("Network name", "Not active")
        networkPasswordView = credentialLine("Password", "Not active")
        page.addView(networkNameView, matchWidth())
        page.addView(networkPasswordView, matchWidth().apply { topMargin = dp(8) })

        startButton = button("Start hotspot") { startHotspot() }
        stopButton = button("Stop hotspot") { stopHotspot() }
        page.addView(startButton, matchWidth().apply { topMargin = dp(18) })
        page.addView(stopButton, matchWidth().apply { topMargin = dp(8) })

        copyButton = button("Copy credentials") { copyCredentials() }
        shareButton = button("Share credentials") { shareCredentials() }
        saveButton = button("Save credentials as preset") { savePreset() }
        page.addView(copyButton, matchWidth().apply { topMargin = dp(8) })
        page.addView(shareButton, matchWidth().apply { topMargin = dp(8) })
        page.addView(saveButton, matchWidth().apply { topMargin = dp(8) })

        page.addView(text("Saved presets", 19, 0xFF17243A.toInt(), bold = true, top = 28, bottom = 4))
        page.addView(text(
            "Presets are saved credential snapshots. Android does not let this app apply custom hotspot credentials.",
            14,
            0xFF596579.toInt(),
            bottom = 8
        ))
        presetsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(presetsContainer, matchWidth())
        setContentView(scrollView)
    }

    private fun credentialLine(label: String, value: String): TextView =
        text("$label\n$value", 15, 0xFF26364E.toInt()).apply {
            setPadding(dp(14), dp(12), dp(14), dp(12))
            setBackgroundColor(0xFFFFFFFF.toInt())
        }

    private fun text(
        value: String,
        sizeSp: Int,
        color: Int,
        bold: Boolean = false,
        top: Int = 0,
        bottom: Int = 0
    ) = TextView(this).apply {
        text = value
        textSize = sizeSp.toFloat()
        setTextColor(color)
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        if (top != 0 || bottom != 0) {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(top)
                bottomMargin = dp(bottom)
            }
        }
    }

    private fun button(label: String, action: () -> Unit) =
        Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { action() }
        }

    private fun matchWidth() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    )

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun startHotspot() {
        if (reservation != null || isStarting) return
        val permission = requiredRuntimePermission()
        if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(permission), PERMISSION_REQUEST)
            return
        }

        isStarting = true
        cancelStartRequested = false
        renderHotspotState("Requesting hotspot from Android…")
        try {
            wifiManager.startLocalOnlyHotspot(hotspotCallback, mainHandler)
        } catch (error: SecurityException) {
            isStarting = false
            cancelStartRequested = false
            renderHotspotState("Permission was denied. Allow nearby Wi-Fi access and try again.")
        } catch (error: IllegalStateException) {
            isStarting = false
            cancelStartRequested = false
            renderHotspotState("Hotspot is unavailable in the current device state.")
        }
    }

    private fun requiredRuntimePermission(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.NEARBY_WIFI_DEVICES
        } else {
            Manifest.permission.ACCESS_FINE_LOCATION
        }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != PERMISSION_REQUEST) return
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            startHotspot()
        } else {
            renderHotspotState("Nearby Wi-Fi permission is needed to start a local hotspot.")
        }
    }

    private fun stopHotspot() {
        if (isStarting) {
            cancelStartRequested = true
            renderHotspotState("Cancelling hotspot request…")
            return
        }
        reservation?.close()
        reservation = null
        isStarting = false
        networkName = null
        networkPassword = null
        renderHotspotState("Hotspot stopped")
    }

    private fun renderHotspotState(message: String) {
        if (!::statusView.isInitialized || isDestroyed) return
        statusView.text = message
        networkNameView.text = "Network name\n${networkName ?: "Not active"}"
        networkPasswordView.text = "Password\n${networkPassword ?: "Not active"}"
        val active = !networkName.isNullOrBlank() && !networkPassword.isNullOrBlank()
        startButton.isEnabled = !active && !isStarting
        stopButton.isEnabled = active || isStarting
        copyButton.isEnabled = active
        shareButton.isEnabled = active
        saveButton.isEnabled = active
    }

    private fun copyCredentials() {
        val credentials = credentialsText() ?: return
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Hotspot credentials", credentials))
        Toast.makeText(this, "Credentials copied", Toast.LENGTH_SHORT).show()
    }

    private fun shareCredentials() {
        val credentials = credentialsText() ?: return
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, credentials)
        }, "Share hotspot credentials"))
    }

    private fun credentialsText(): String? {
        val name = networkName ?: return null
        val password = networkPassword ?: return null
        return "Wi-Fi network: $name\nPassword: $password\n(Local-only; no internet access)"
    }

    private fun savePreset() {
        val name = networkName ?: return
        val password = networkPassword ?: return
        val presets = readPresets() ?: run {
            renderPresets()
            return
        }
        if (presets.none { it.first == name && it.second == password }) {
            presets.add(name to password)
            val json = JSONArray()
            presets.forEach { (ssid, key) ->
                json.put(JSONObject().put("ssid", ssid).put("password", key))
            }
            preferences.edit().putString(PRESET_KEY, json.toString()).apply()
            renderPresets()
            Toast.makeText(this, "Preset saved on this device", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "This preset is already saved", Toast.LENGTH_SHORT).show()
        }
    }

    private fun readPresets(): MutableList<Pair<String, String>>? {
        val raw = preferences.getString(PRESET_KEY, null) ?: return mutableListOf()
        return try {
            val saved = JSONArray(raw)
            MutableList(saved.length()) { index ->
                val item = saved.getJSONObject(index)
                item.getString("ssid") to item.getString("password")
            }
        } catch (error: JSONException) {
            null
        }
    }

    private fun renderPresets() {
        if (!::presetsContainer.isInitialized) return
        presetsContainer.removeAllViews()
        val presets = readPresets()
        if (presets == null) {
            presetsContainer.addView(text(
                "Saved presets could not be read. Existing data was left unchanged.",
                14,
                0xFFB3261E.toInt()
            ))
            return
        }
        if (presets.isEmpty()) {
            presetsContainer.addView(text("No saved presets yet.", 14, 0xFF596579.toInt()))
            return
        }

        presets.forEachIndexed { index, preset ->
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(8), dp(12), dp(8))
                setBackgroundColor(0xFFFFFFFF.toInt())
            }
            item.addView(text(preset.first, 16, 0xFF26364E.toInt(), bold = true))
            item.addView(text("Password: ${preset.second}", 14, 0xFF596579.toInt(), top = 4))
            val actions = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
            }
            actions.addView(button("Copy") {
                copyPreset(preset.first, preset.second)
            })
            actions.addView(button("Remove") {
                val updated = readPresets()?.apply { removeAt(index) } ?: return@button
                persistPresets(updated)
                renderPresets()
            })
            item.addView(actions)
            presetsContainer.addView(item, matchWidth().apply { bottomMargin = dp(8) })
        }
    }

    private fun copyPreset(name: String, password: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Hotspot credentials", "$name\n$password"))
        Toast.makeText(this, "Preset credentials copied", Toast.LENGTH_SHORT).show()
    }

    private fun persistPresets(presets: List<Pair<String, String>>) {
        val json = JSONArray()
        presets.forEach { (ssid, key) ->
            json.put(JSONObject().put("ssid", ssid).put("password", key))
        }
        preferences.edit().putString(PRESET_KEY, json.toString()).apply()
    }

    companion object {
        private const val PERMISSION_REQUEST = 100
        private const val PRESET_KEY = "credentials"
    }
}
