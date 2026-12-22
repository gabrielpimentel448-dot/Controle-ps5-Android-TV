package com.gamepad.universal.network

import android.content.Context
import android.net.Uri
import android.net.wifi.WifiManager
import com.gamepad.universal.model.GamepadState
import okhttp3.*
import org.json.JSONObject
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

data class PairTarget(
    val hostPort: String,
    val tvNumber: String,
    val code: String
)

class TvPairingClient(
    private val deviceName: String = "GameUniverse Controle V9 (Celular)",
    private val onStatus: (connected: Boolean, paired: Boolean, message: String) -> Unit
) {
    private val client = OkHttpClient.Builder()
        .pingInterval(10, TimeUnit.SECONDS)
        .connectTimeout(5, TimeUnit.SECONDS)
        .build()

    private var ws: WebSocket? = null
    @Volatile var isPaired: Boolean = false
        private set

    var currentTv: String = "TV-40"
        private set
    var currentCode: String = ""
        private set
    var currentAddr: String = ""
        private set

    private var lastButtons: Map<String, Boolean> = emptyMap()
    private var lastAx: Float = 0f
    private var lastAy: Float = 0f
    private var lastL2: Float = 0f
    private var lastR2: Float = 0f

    /** Lê o link copiado da TV: ps5pair://192.168.1.100:5000?tv=TV-40&code=482-915&proto=16B&crc=XX */
    fun parsePairUri(rawUri: String): PairTarget? {
        val uri = Uri.parse(rawUri.trim())
        if (uri.scheme != "ps5pair") return null
        val host = uri.host ?: return null
        val port = if (uri.port != -1) uri.port else 5000
        val tv = uri.getQueryParameter("tv") ?: "TV-40"
        val code = uri.getQueryParameter("code") ?: return null
        return PairTarget("$host:$port", tv, code)
    }

    /** Retorna o IP Wi-Fi local do celular (mesma rede IP da TV) */
    fun getLocalWifiIp(context: Context): String {
        runCatching {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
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
        }
        runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces()
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172.")) {
                            return ip
                        }
                    }
                }
            }
        }
        return "0.0.0.0"
    }

    /** Procura o aplicativo da TV Games na mesma sub-rede IP Wi-Fi */
    fun scanSameWifiForTv(
        context: Context,
        port: Int = 5000,
        onFound: (ip: String, port: Int, label: String) -> Unit,
        onDone: (count: Int) -> Unit
    ) {
        val localIp = getLocalWifiIp(context)
        val parts = localIp.split(".")
        if (parts.size != 4 || localIp == "0.0.0.0") {
            onDone(0)
            return
        }
        val prefix = "${parts[0]}.${parts[1]}.${parts[2]}."
        val pool = Executors.newFixedThreadPool(24)
        val foundCount = AtomicInteger(0)
        val completed = AtomicInteger(0)

        for (host in 1..254) {
            val candidateIp = "$prefix$host"
            if (candidateIp == localIp) {
                if (completed.incrementAndGet() == 254) {
                    pool.shutdown()
                    onDone(foundCount.get())
                }
                continue
            }
            pool.execute {
                try {
                    Socket().use { sock ->
                        sock.connect(InetSocketAddress(candidateIp, port), 180)
                        foundCount.incrementAndGet()
                        onFound(candidateIp, port, "Philco TV Games ($candidateIp:$port)")
                    }
                } catch (_: Exception) {
                } finally {
                    if (completed.incrementAndGet() == 254) {
                        pool.shutdown()
                        onDone(foundCount.get())
                    }
                }
            }
        }
    }

    /** Conecta no mesmo Wi-Fi e envia o código de 6 dígitos para parear */
    fun pairWithTv(serverIpPort: String, tvNumber: String, rawCode: String) {
        val cleanCode = rawCode.filter { it.isDigit() }
        if (cleanCode.length != 6) {
            onStatus(false, false, "Digite os 6 dígitos do código exibido na TV.")
            return
        }
        val formattedCode = "${cleanCode.substring(0, 3)}-${cleanCode.substring(3, 6)}"
        currentTv = tvNumber.ifBlank { "TV-40" }
        currentCode = formattedCode
        isPaired = false
        lastButtons = emptyMap()

        val cleanAddr = serverIpPort.trim()
        currentAddr = cleanAddr
        val wsUrl = when {
            cleanAddr.startsWith("ws://") || cleanAddr.startsWith("wss://") -> cleanAddr
            else -> "ws://$cleanAddr/ws/pair"
        }

        ws?.close(1000, "Novo pareamento")
        val request = Request.Builder().url(wsUrl).build()

        ws = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val payload = JSONObject().apply {
                    put("type", "pair_request")
                    put("tv", currentTv)
                    put("code", cleanCode)
                    put("device", deviceName)
                    put("crc", computePairCrc8("$currentTv|$formattedCode|$cleanAddr"))
                }
                webSocket.send(payload.toString())
                onStatus(true, false, "Conectado! Validando código $formattedCode na $currentTv...")
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                runCatching {
                    val json = JSONObject(text)
                    if (json.optString("type") == "pair_ack") {
                        val ok = json.optBoolean("ok", false)
                        if (ok) {
                            isPaired = true
                            onStatus(true, true, "Pareado com sucesso na $currentTv ($cleanAddr)!")
                        } else {
                            isPaired = false
                            val err = json.optString("error", "Código inválido ou expirado.")
                            onStatus(true, false, err)
                        }
                    }
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                isPaired = false
                onStatus(false, false, "Falha no Wi-Fi: ${t.message ?: "verifique se está na mesma rede IP"}")
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                isPaired = false
                onStatus(false, false, "Conexão encerrada com a TV.")
            }
        })
    }

    /** Envia botão do controle virtual (up, down, left, right, action, dash, attack, back, pause, etc.) */
    fun sendButton(btn: String, pressed: Boolean) {
        if (!isPaired) return
        val payload = JSONObject().apply {
            put("type", "input")
            put("tv", currentTv)
            put("code", currentCode.filter { it.isDigit() })
            put("btn", btn)
            put("pressed", pressed)
        }
        ws?.send(payload.toString())
    }

    /** Envia analógicos e gatilhos (-1.0..1.0 e 0.0..1.0) */
    fun sendAxes(ax: Float, ay: Float, l2: Float = 0f, r2: Float = 0f) {
        if (!isPaired) return
        val payload = JSONObject().apply {
            put("type", "input")
            put("tv", currentTv)
            put("code", currentCode.filter { it.isDigit() })
            put("ax", ax.coerceIn(-1f, 1f))
            put("ay", ay.coerceIn(-1f, 1f))
            put("l2", l2.coerceIn(0f, 1f))
            put("r2", r2.coerceIn(0f, 1f))
        }
        ws?.send(payload.toString())
    }

    /** Conecta todo o DualSense virtual ao protocolo da TV Games */
    fun sendGamepadStateDiff(state: GamepadState) {
        if (!isPaired) return
        val currentMap = mapOf(
            "up" to state.dpadUp,
            "down" to state.dpadDown,
            "left" to state.dpadLeft,
            "right" to state.dpadRight,
            "action" to state.btnBottom,   // Cross (X)
            "back" to state.btnRight,      // Circle (O)
            "attack" to state.btnLeft,     // Square
            "dash" to state.btnTop,        // Triangle
            "pause" to state.options,      // OPTIONS
            "l1" to state.l1,
            "r1" to state.r1,
            "l2" to state.l2,
            "r2" to state.r2,
            "l3" to state.l3,
            "r3" to state.r3,
            "share" to state.share,
            "home" to state.home,
            "touchpad" to state.touchpad
        )
        for ((key, pressed) in currentMap) {
            if (lastButtons[key] != pressed) {
                sendButton(key, pressed)
            }
        }
        lastButtons = currentMap

        val ax = (state.lx / 100f).coerceIn(-1f, 1f)
        val ay = (state.ly / 100f).coerceIn(-1f, 1f)
        val l2 = (state.l2Value / 255f).coerceIn(0f, 1f)
        val r2 = (state.r2Value / 255f).coerceIn(0f, 1f)
        if (abs(ax - lastAx) > 0.02f || abs(ay - lastAy) > 0.02f || abs(l2 - lastL2) > 0.02f || abs(r2 - lastR2) > 0.02f) {
            lastAx = ax; lastAy = ay; lastL2 = l2; lastR2 = r2
            sendAxes(ax, ay, l2, r2)
        }
    }

    fun disconnect() {
        isPaired = false
        lastButtons = emptyMap()
        ws?.close(1000, "Desconectado pelo usuário")
        ws = null
    }

    /** Mesma assinatura CRC-8 (polinômio 0x07) usada pela TV */
    private fun computePairCrc8(data: String): String {
        var crc = 0
        for (b in data.toByteArray(Charsets.UTF_8)) {
            crc = crc xor (b.toInt() and 0xFF)
            repeat(8) {
                crc = if ((crc and 0x80) != 0) ((crc shl 1) xor 0x07) and 0xFF else (crc shl 1) and 0xFF
            }
        }
        return crc.toString(16).padStart(2, '0').uppercase()
    }
}
