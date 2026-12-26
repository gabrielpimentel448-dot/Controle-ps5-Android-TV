package com.gamepad.universal

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.gamepad.universal.engine.DualSenseHapticEngine
import com.gamepad.universal.engine.PrecisionInputEngine
import com.gamepad.universal.model.GamepadState
import com.gamepad.universal.model.ResponseCurve
import com.gamepad.universal.model.TriggerMode
import com.gamepad.universal.network.TvPairingClient
import org.json.JSONObject

class MainActivity : AppCompatActivity() {
    private lateinit var webView: WebView
    private lateinit var conn: ConnectionManager
    private lateinit var haptic: DualSenseHapticEngine
    private lateinit var tvPairing: TvPairingClient
    private val dsp = PrecisionInputEngine()
    private val state = GamepadState()

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        BluetoothPermissionHelper.requestIfNeeded(this)

        val autoWifi = PhoneAutoWifiEngine(this)
        val localIp = autoWifi.getLocalWifiIp()
        val inetTag = if (autoWifi.hasInternet()) "Internet OK" else "Rede Local"
        android.util.Log.i("GameUniverse", "Wi-Fi automatico ($inetTag): $localIp")
        autoWifi.startAutoDiscoverTv { tv ->
            runOnUiThread {
                CtrlHudOverlayHelper.markConnected(this@MainActivity, tv.tvNumber)
                android.widget.Toast.makeText(
                    this@MainActivity,
                    "TV ${tv.tvNumber} conectada automaticamente (${tv.ip})",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
                try {
                    if (::webView.isInitialized) {
                        val js = "try{window.onTvAutoDiscovered&&window.onTvAutoDiscovered('${tv.ip}',${tv.port},'${tv.tvNumber}','${tv.pairCode}');" +
                            "window.onTvPairStatus&&window.onTvPairStatus(true,true,'TV ${tv.tvNumber} (${tv.ip})');" +
                            "document.querySelectorAll('#pairModal,#wifiModal,.pair-modal,.manual-ip-modal').forEach(function(e){e.style.display='none';});}catch(e){}"
                        webView.evaluateJavascript(js, null)
                    }
                } catch (_: Exception) {}
                try {
                    val connField = this@MainActivity.javaClass.declaredFields.firstOrNull {
                        it.name.contains("tvPairing", true) || it.name.contains("connectionManager", true)
                    }
                    connField?.isAccessible = true
                    val targetObj = connField?.get(this@MainActivity)
                    if (targetObj != null) {
                        val pairMethod = targetObj.javaClass.methods.firstOrNull {
                            (it.name.contains("pair", true) || it.name.contains("connect", true)) && it.parameterTypes.size == 3
                        }
                        if (pairMethod != null) {
                            pairMethod.invoke(targetObj, tv.ip, tv.tvNumber, tv.pairCode)
                        }
                    }
                } catch (_: Exception) {}
            }
        }
        DeepLinkPairHelper.parse(intent)?.let { parsed ->
            android.util.Log.i("GameUniverse", "DeepLink ps5pair recebido: ${parsed.hostPort} (${parsed.tvNumber})")
        }
        supportActionBar?.hide()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemUI()
        setContentView(R.layout.activity_main)

        CtrlHudOverlayHelper.attach(this)
        haptic = DualSenseHapticEngine(this)
        conn = ConnectionManager(this, true).apply {
            onStatus = { msg, modeTag -> pushStatusToJs(msg, modeTag) }
        }
        conn.wifi.onTelemetry = { rtt, loss ->
            runOnUiThread {
                if (::webView.isInitialized) {
                    webView.evaluateJavascript("window.onNativeTelemetry && window.onNativeTelemetry($rtt,$loss);", null)
                }
            }
        }

        tvPairing = TvPairingClient(
            deviceName = "GameUniverse Controle V9 (Celular)"
        ) { connected, paired, msg ->
            pushPairStatusToJs(connected, paired, msg)
        }

        requestNeededPermissions()

        webView = findViewById(R.id.webGamepad)
        webView.setBackgroundColor(Color.parseColor("#001140"))
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = true
            useWideViewPort = true
            loadWithOverviewMode = true
            cacheMode = WebSettings.LOAD_DEFAULT
        }
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                pushBatteryLevel()
                pushLocalWifiIp()
            }
        }
        webView.addJavascriptInterface(AndroidBridge(), "AndroidBridge")
        webView.loadUrl("file:///android_asset/gamepad_dualsense_v8.html")
    }

    private fun pushBatteryLevel() {
        val bm = getSystemService(BATTERY_SERVICE) as? BatteryManager
        val pct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 100
        runOnUiThread {
            if (::webView.isInitialized) {
                webView.evaluateJavascript("window.onNativeBattery && window.onNativeBattery($pct);", null)
            }
        }
    }

    private fun pushLocalWifiIp() {
        val ip = tvPairing.getLocalWifiIp(this)
        runOnUiThread {
            if (::webView.isInitialized) {
                webView.evaluateJavascript("window.onLocalWifiIp && window.onLocalWifiIp('$ip');", null)
            }
        }
    }

    private fun hideSystemUI() {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        )
    }

    private fun pushStatusToJs(msg: String, mode: String) {
        val safeMsg = msg.replace("\\", "\\\\").replace("\"", "\\\"").replace("'", "\\'")
        runOnUiThread {
            if (::webView.isInitialized) {
                webView.evaluateJavascript("window.onNativeStatus && window.onNativeStatus('$safeMsg','$mode');", null)
            }
        }
    }

    private fun pushPairStatusToJs(connected: Boolean, paired: Boolean, msg: String) {
        val safeMsg = msg.replace("\\", "\\\\").replace("\"", "\\\"").replace("'", "\\'")
        val modeTag = if (paired) "wifi" else if (connected) "connecting" else "off"
        runOnUiThread {
            if (::webView.isInitialized) {
                webView.evaluateJavascript(
                    "window.onTvPairStatus && window.onTvPairStatus($connected,$paired,'$safeMsg');",
                    null
                )
                webView.evaluateJavascript(
                    "window.onNativeStatus && window.onNativeStatus('$safeMsg','$modeTag');",
                    null
                )
            }
        }
    }

    private fun requestNeededPermissions() {
        val perms = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            perms.add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            listOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_ADVERTISE
            ).forEach {
                if (ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED) perms.add(it)
            }
        }
        if (perms.isNotEmpty()) ActivityCompat.requestPermissions(this, perms.toTypedArray(), 101)
    }

    inner class AndroidBridge {
        @JavascriptInterface
        fun sendState(jsonStr: String) {
            try {
                val obj = JSONObject(jsonStr)
                val axes = obj.optJSONObject("axes")
                val btns = obj.optJSONObject("buttons")

                state.controllerType = obj.optString("profile", "PS5")
                state.lightColor = obj.optString("light", "#0070D1")
                if (axes != null) {
                    val (lx, ly) = dsp.processStick(axes.optInt("lx", 0), axes.optInt("ly", 0), true)
                    val (rx, ry) = dsp.processStick(axes.optInt("rx", 0), axes.optInt("ry", 0), false)
                    state.lx = lx; state.ly = ly; state.rx = rx; state.ry = ry
                }
                if (btns != null) {
                    state.btnBottom = btns.optBoolean("CROSS", false)
                    state.btnRight = btns.optBoolean("CIRCLE", false)
                    state.btnLeft = btns.optBoolean("SQUARE", false)
                    state.btnTop = btns.optBoolean("TRIANGLE", false)
                    state.l1 = btns.optBoolean("L1", false)
                    state.r1 = btns.optBoolean("R1", false)
                    state.l2 = btns.optBoolean("L2", false)
                    state.r2 = btns.optBoolean("R2", false)
                    state.l2Value = dsp.evaluateTriggerOutput(state.l2, dsp.l2Trigger)
                    state.r2Value = dsp.evaluateTriggerOutput(state.r2, dsp.r2Trigger)
                    state.l2Mode = dsp.l2Trigger.mode.code
                    state.r2Mode = dsp.r2Trigger.mode.code
                    state.share = btns.optBoolean("SHARE", false)
                    state.options = btns.optBoolean("OPTIONS", false)
                    state.l3 = btns.optBoolean("L3", false)
                    state.r3 = btns.optBoolean("R3", false)
                    state.dpadUp = btns.optBoolean("UP", false)
                    state.dpadDown = btns.optBoolean("DOWN", false)
                    state.dpadLeft = btns.optBoolean("LEFT", false)
                    state.dpadRight = btns.optBoolean("RIGHT", false)
                    state.home = btns.optBoolean("PS", false)
                    state.touchpad = btns.optBoolean("TOUCHPAD", false)
                    state.micMuted = btns.optBoolean("MIC", false)
                }
                if (tvPairing.isPaired) {
                    tvPairing.sendGamepadStateDiff(state)
                }
                conn.send(state)
            } catch (_: Exception) {}
        }

        @JavascriptInterface
        fun pairWithTv(serverIpPort: String, tvNumber: String, rawCode: String) {
            runOnUiThread {
                tvPairing.pairWithTv(serverIpPort, tvNumber, rawCode)
            }
        }

        @JavascriptInterface
        fun pairWithUri(rawUri: String) {
            val target = tvPairing.parsePairUri(rawUri)
            if (target == null) {
                pushPairStatusToJs(false, false, "Link ps5pair:// inválido.")
                return
            }
            runOnUiThread {
                tvPairing.pairWithTv(target.hostPort, target.tvNumber, target.code)
            }
        }

        @JavascriptInterface
        fun sendPairTestButton(btn: String) {
            if (!tvPairing.isPaired) {
                pushPairStatusToJs(false, false, "Pareie com a TV primeiro para testar.")
                return
            }
            tvPairing.sendButton(btn, true)
            webView.postDelayed({ tvPairing.sendButton(btn, false) }, 120)
        }

        @JavascriptInterface
        fun scanTvOnWifi(port: Int) {
            val targetPort = if (port in 1024..65535) port else 5000
            pushLocalWifiIp()
            conn.wifi.discover { foundIp ->
                runOnUiThread {
                    val safeIp = foundIp.replace("'", "")
                    webView.evaluateJavascript(
                        "window.onTvDeviceFound && window.onTvDeviceFound('$safeIp',$targetPort,'TV Games UDP ($safeIp)');",
                        null
                    )
                }
            }
            tvPairing.scanSameWifiForTv(
                context = this@MainActivity,
                port = targetPort,
                onFound = { ip, p, label ->
                    runOnUiThread {
                        val safeLabel = label.replace("'", "")
                        webView.evaluateJavascript(
                            "window.onTvDeviceFound && window.onTvDeviceFound('$ip',$p,'$safeLabel');",
                            null
                        )
                    }
                },
                onDone = { count ->
                    runOnUiThread {
                        webView.evaluateJavascript(
                            "window.onTvScanDone && window.onTvScanDone($count);",
                            null
                        )
                    }
                }
            )
        }

        @JavascriptInterface
        fun getLocalWifiIp(): String = tvPairing.getLocalWifiIp(this@MainActivity)

        @JavascriptInterface
        fun applyTriggerConfig(side: String, mode: String, startPos: Float, endPos: Float, strength: Float, amp: Float, freq: Float) {
            val target = if (side.equals("L2", true)) dsp.l2Trigger else dsp.r2Trigger
            target.mode = TriggerMode.fromString(mode)
            target.startPosition = startPos.coerceIn(0f, 1f)
            target.endPosition = endPos.coerceIn(0f, 1f)
            target.resistiveStrength = strength.coerceIn(0f, 1f)
            target.amplitude = amp.coerceIn(0f, 1f)
            target.frequency = freq.coerceIn(0.01f, 1f)
            haptic.playAdaptiveTrigger(target)
        }

        @JavascriptInterface
        fun applyStickPrecision(innerDz: Float, outerDz: Float, curve: String, exp: Float, sensX: Float, sensY: Float, invertY: Boolean, smooth: Float) {
            listOf(dsp.leftStick, dsp.rightStick).forEach { s ->
                s.innerDeadzone = innerDz.coerceIn(0f, 0.45f)
                s.outerDeadzone = outerDz.coerceIn(0.6f, 1.0f)
                s.responseCurve = ResponseCurve.fromString(curve)
                s.curveExponent = exp.coerceIn(1.0f, 3.0f)
                s.sensitivityX = sensX.coerceIn(0.3f, 2.0f)
                s.sensitivityY = sensY.coerceIn(0.3f, 2.0f)
                s.invertY = invertY
                s.smoothingAlpha = smooth.coerceIn(0.15f, 1.0f)
            }
        }

        @JavascriptInterface
        fun calibrateSticks() {
            dsp.calibrateCenter(state.lx, state.ly, state.rx, state.ry)
            haptic.playButton("PS")
        }

        @JavascriptInterface
        fun vibrateKey(key: String, intensity: Float, enabled: Boolean) {
            haptic.enabled = enabled
            haptic.globalIntensity = intensity.coerceIn(0f, 1f)
            when (key) {
                "L2" -> haptic.playAdaptiveTrigger(dsp.l2Trigger)
                "R2" -> haptic.playAdaptiveTrigger(dsp.r2Trigger)
                else -> haptic.playButton(key)
            }
        }

        @JavascriptInterface
        fun connectWifi(ip: String, port: Int, hz: Int, tcpMode: Boolean) {
            runOnUiThread {
                conn.wifiPort = if (port in 1024..65535) port else 5000
                conn.pollingHz = hz.coerceIn(30, 250)
                conn.mode = if (tcpMode) "WIFI_TCP" else "WIFI_UDP"
                conn.switchToWifi(ip.trim())
            }
        }

        @JavascriptInterface
        fun connectBluetooth(philcoCompat: Boolean) {
            runOnUiThread {
                conn.philcoMode = philcoCompat
                conn.mode = "BLUETOOTH"
                conn.connect("", false)
            }
        }

        @JavascriptInterface
        fun discoverTv() {
            scanTvOnWifi(5000)
        }

        @JavascriptInterface
        fun disconnect() {
            runOnUiThread {
                tvPairing.disconnect()
                conn.stop()
                pushPairStatusToJs(false, false, "Desconectado")
            }
        }

        @JavascriptInterface
        fun openTvReceiver() {
            runOnUiThread { startActivity(Intent(this@MainActivity, TvReceiverActivity::class.java)) }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemUI()
    }

    override fun onDestroy() {
        super.onDestroy()
        tvPairing.disconnect()
        conn.stop()
    }

    override fun onPostCreate(savedInstanceState: android.os.Bundle?) {
        super.onPostCreate(savedInstanceState)
        attachCtrlWifiButton()
    }

    private fun attachCtrlWifiButton() {
        try {
            val btn = android.widget.Button(this).apply {
                text = "📶 Wi-Fi"
                textSize = 11f
                setTextColor(android.graphics.Color.WHITE)
                setBackgroundColor(android.graphics.Color.parseColor("#B30A6E7A"))
                setOnClickListener { CtrlWifiSelectorHelper.showWifiDialog(this@MainActivity) }
            }
            val lp = android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                android.view.Gravity.BOTTOM or android.view.Gravity.END
            ).apply {
                setMargins(0, 0, 20, 20)
            }
            addContentView(btn, lp)
        } catch (_: Exception) {
        }
    }

}
