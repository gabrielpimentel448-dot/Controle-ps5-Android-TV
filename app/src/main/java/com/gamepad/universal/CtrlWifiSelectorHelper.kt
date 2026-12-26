package com.gamepad.universal

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSuggestion
import android.os.Build
import android.provider.Settings
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast

object CtrlWifiSelectorHelper {

    fun showWifiDialog(activity: Activity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
            activity.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
        ) {
            activity.requestPermissions(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ),
                9043
            )
            Toast.makeText(
                activity,
                "Permita a Localização para listar redes Wi-Fi ou abra o Painel Wi-Fi.",
                Toast.LENGTH_LONG
            ).show()
        }

        val wm = activity.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        try { @Suppress("DEPRECATION") wm.startScan() } catch (_: Exception) {}

        val nets = try {
            wm.scanResults
                ?.filter { !it.SSID.isNullOrBlank() }
                ?.groupBy { it.SSID }
                ?.mapValues { e -> e.value.maxByOrNull { it.level }!! }
                ?.values
                ?.sortedByDescending { it.level }
                ?: emptyList()
        } catch (_: SecurityException) {
            emptyList()
        }

        if (nets.isEmpty()) {
            AlertDialog.Builder(activity)
                .setTitle("Wi-Fi — Controle V9 Pro")
                .setMessage("Nenhuma rede listada ainda. Use o Painel Wi-Fi do Android para conectar na mesma rede da TV.")
                .setPositiveButton("Painel Wi-Fi do Android") { _, _ -> openPanel(activity) }
                .setNeutralButton("Atualizar") { _, _ -> showWifiDialog(activity) }
                .setNegativeButton("Fechar", null)
                .show()
            return
        }

        val labels = nets.map { sr ->
            val pct = WifiManager.calculateSignalLevel(sr.level, 100)
            val lock = if (sr.capabilities.contains("WPA") || sr.capabilities.contains("WEP")) "🔒" else "🔓"
            "📶 ${sr.SSID} ($pct%) $lock"
        }.toTypedArray()

        AlertDialog.Builder(activity)
            .setTitle("Selecionar Rede Wi-Fi")
            .setItems(labels) { _, i ->
                val chosen = nets[i]
                val sec = chosen.capabilities.contains("WPA") || chosen.capabilities.contains("WEP")
                promptPass(activity, wm, chosen.SSID, sec)
            }
            .setPositiveButton("Painel Wi-Fi do Android") { _, _ -> openPanel(activity) }
            .setNeutralButton("Atualizar") { _, _ -> showWifiDialog(activity) }
            .setNegativeButton("Fechar", null)
            .show()
    }

    private fun promptPass(activity: Activity, wm: WifiManager, ssid: String, secured: Boolean) {
        if (!secured) {
            connect(activity, wm, ssid, "")
            return
        }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 8)
        }
        val input = EditText(activity).apply {
            hint = "Digite a senha do Wi-Fi"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        box.addView(input)

        AlertDialog.Builder(activity)
            .setTitle("Conectar em $ssid")
            .setView(box)
            .setPositiveButton("Conectar") { _, _ -> connect(activity, wm, ssid, input.text.toString()) }
            .setNeutralButton("Painel Wi-Fi") { _, _ -> openPanel(activity) }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun connect(activity: Activity, wm: WifiManager, ssid: String, pass: String) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val b = WifiNetworkSuggestion.Builder().setSsid(ssid)
                if (pass.isNotEmpty()) b.setWpa2Passphrase(pass)
                wm.addNetworkSuggestions(listOf(b.build()))
                Toast.makeText(activity, "Rede '$ssid' enviada ao Android! Confirme no Painel Wi-Fi.", Toast.LENGTH_LONG).show()
                openPanel(activity)
            } else {
                @Suppress("DEPRECATION")
                val cfg = WifiConfiguration().apply {
                    SSID = "\"$ssid\""
                    if (pass.isNotEmpty()) preSharedKey = "\"$pass\""
                    else allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE)
                }
                @Suppress("DEPRECATION")
                val id = wm.addNetwork(cfg)
                @Suppress("DEPRECATION")
                if (id != -1) {
                    wm.disconnect(); wm.enableNetwork(id, true); wm.reconnect()
                    Toast.makeText(activity, "Conectando em $ssid...", Toast.LENGTH_SHORT).show()
                }
            }
        } catch (_: Exception) {
            openPanel(activity)
        }
    }

    fun openPanel(activity: Activity) {
        try {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
            } else {
                Intent(Settings.ACTION_WIFI_SETTINGS)
            }
            activity.startActivity(intent)
        } catch (_: Exception) {
            activity.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
        }
    }
}
