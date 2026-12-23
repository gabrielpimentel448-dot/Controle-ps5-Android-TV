package com.gamepad.universal

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.net.Inet4Address
import java.net.NetworkInterface

class TvReceiverActivity : AppCompatActivity() {
    private var rec: BroadcastReceiver? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_tv_receiver)

        val txt = findViewById<TextView>(R.id.txtReceived)
        val txtIp = findViewById<TextView>(R.id.txtTvLocalIp)
        val ip = getLocalWifiIp()
        txtIp.text = "IP desta TV Philco na rede Wi-Fi: $ip"

        findViewById<Button>(R.id.btnEnableAccessibility).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            Toast.makeText(this, "Ative Game Universe Controle em Acessibilidade", Toast.LENGTH_LONG).show()
        }

        findViewById<Button>(R.id.btnStartReceiver).setOnClickListener {
            val intent = Intent(this, WifiReceiverService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent)
            else startService(intent)
            txt.text = "Receptor Wi-Fi V9 Pro ativo! IP: $ip • Porta 5000 (UDP) / 5002 (TCP)"
        }

        rec = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) {
                txt.text = "Sinal recebido: " + (i?.getStringExtra("json") ?: "")
            }
        }
        registerReceiver(rec, IntentFilter("GAMEPAD_STATE"))

        findViewById<TextView>(R.id.txtHowTo).text =
            "MODO RECEPTOR TV PHILCO 40\" (ANDROID 11):\n" +
            "1. Ative a Acessibilidade para 'Game Universe Controle'.\n" +
            "2. Toque em LIGAR RECEPTOR WI-FI.\n" +
            "3. No celular, toque em ACHAR TV ou informe o IP acima."
    }

    @Suppress("DEPRECATION")
    private fun getLocalWifiIp(): String {
        try {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val ipInt = wm?.connectionInfo?.ipAddress ?: 0
            if (ipInt != 0) {
                return String.format(
                    "%d.%d.%d.%d",
                    ipInt and 0xff,
                    ipInt shr 8 and 0xff,
                    ipInt shr 16 and 0xff,
                    ipInt shr 24 and 0xff
                )
            }
        } catch (_: Exception) {}

        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (!addr.isLoopbackAddress && addr is Inet4Address) {
                        return addr.hostAddress ?: continue
                    }
                }
            }
        } catch (_: Exception) {}

        return "127.0.0.1"
    }

    override fun onDestroy() {
        super.onDestroy()
        try { rec?.let { unregisterReceiver(it) } } catch (_: Exception) {}
    }
}
