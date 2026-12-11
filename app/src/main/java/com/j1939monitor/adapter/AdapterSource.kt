package com.j1939monitor.adapter

import android.content.Context
import com.j1939monitor.bus.Frame
import com.j1939monitor.bus.FrameSource
import com.j1939monitor.bus.TOOL_SA
import com.j1939monitor.bus.requestFrame
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.isActive
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue

/** What the adapter link is doing, for Health and the source banner. */
data class AdapterStatus(
    val state: State = State.IDLE,
    val detail: String = "",
    val versions: String? = null,
    val hw: HwStatus? = null,
    val messages: Long = 0,
    val readErrors: Long = 0,
) { enum class State { IDLE, CONNECTING, CONNECTED, FAILED } }

/**
 * A NEXIQ USB-Link 2 over Bluetooth. It reads without claiming an address. Diagnostic requests go out from SA 249
 * unclaimed. Frames from the Playground and module emulation go out only through [send], after the app's gates.
 */
class AdapterSource(private val context: Context, private val mac: String, private val deviceName: String) : FrameSource {
    override val label: String = "NEXIQ USB-Link 2 · $deviceName"

    private val _status = MutableStateFlow(AdapterStatus())
    val status: StateFlow<AdapterStatus> = _status.asStateFlow()
    private val requests = ConcurrentLinkedQueue<Pair<Int, Int>>()

    override fun request(pgn: Int, da: Int) { requests.add(pgn to da) }

    private val outgoing = ConcurrentLinkedQueue<Frame>()
    private val releases = ConcurrentLinkedQueue<Int>()

    /** Told about every send the driver refused or address claim it lost: (source address, why). */
    @Volatile var onTxProblem: ((Int, String) -> Unit)? = null

    /** Queues [f] for the real bus. The app's gates have already passed it; false only when no link is up. */
    override fun send(f: Frame): Boolean {
        if (_status.value.state != AdapterStatus.State.CONNECTED) return false
        outgoing.add(f); return true
    }

    /** Gives an address back that emulation claimed. */
    fun release(sa: Int) { releases.add(sa) }

    /** Hands queued frames to the driver; what went out comes back as local echo (the driver's echo is off). */
    private fun transmit(client: Int, nowUs: Long, out: MutableList<Frame>) {
        while (true) {
            val sa = releases.poll() ?: break
            Rp1210Native.command(Rp1210Native.CMD_RELEASE_ADDRESS, client, byteArrayOf(sa.toByte()))
        }
        while (true) {
            val f = outgoing.poll() ?: break
            when (val a = AdapterTx.plan(f)) {
                is TxAction.Refuse -> onTxProblem?.invoke(f.sa, a.why)
                is TxAction.Claim -> {
                    val r = Rp1210Native.command(Rp1210Native.CMD_PROTECT_ADDRESS, client, a.payload)
                    if (r == 0) out += Frame(nowUs, 60928, f.priority, f.sa, 255, f.data)
                    else onTxProblem?.invoke(f.sa, "Address ${f.sa} could not be claimed: ${Rp1210Native.errorText(r)} ($r)")
                }
                is TxAction.Send -> {
                    val r = Rp1210Native.send(client, a.message)
                    if (AdapterTx.ok(r)) out += Frame(nowUs, f.pgn, f.priority, f.sa, f.da, f.data)
                    else onTxProblem?.invoke(f.sa, "Send of PGN ${f.pgn} from SA ${f.sa} refused: ${Rp1210Native.errorText(r)} ($r)")
                }
            }
        }
    }

    private fun set(s: AdapterStatus.State, detail: String) { _status.value = _status.value.copy(state = s, detail = detail) }

    private fun loadDriver(): String? = try {
        System.loadLibrary("nexiqbridge")
        System.loadLibrary("nuln2r32")
        when (val r = Rp1210Native.load("libnuln2r32.so")) { 0 -> null; else -> "The NEXIQ driver didn't load ($r)" }
    } catch (e: UnsatisfiedLinkError) {
        "The NEXIQ driver can't run on this device (it needs an ARM phone): ${e.message}"
    }

    /** The driver reads its ini files from a folder; copy them out of the APK. */
    private fun dataPath(): String {
        val dir = File(context.filesDir, "nexiq").apply { mkdirs() }
        context.assets.list("nexiq")?.forEach { name ->
            context.assets.open("nexiq/$name").use { i -> File(dir, name).outputStream().use { i.copyTo(it) } }
        }
        return dir.path
    }

    private fun connect(): Int {
        for (proto in listOf("J1939:Baud=Auto", "J1939:Baud=250", "J1939:Baud=500")) {
            set(AdapterStatus.State.CONNECTING, "Connecting to $deviceName ($proto)…")
            val c = Rp1210Native.connect(mac, proto)
            if (c in 0..127) return c
            set(AdapterStatus.State.FAILED, "Connect failed: ${Rp1210Native.errorText(c)} ($c)")
        }
        return -1
    }

    /** Sends one request from SA 249 without claiming it (listen-only: the adapter never claims an address). */
    private fun sendRequest(client: Int, pgn: Int, da: Int): Int =
        Rp1210Native.send(client, Rp1210Codec.encode(59904, 6, TOOL_SA, da, byteArrayOf(pgn.toByte(), (pgn shr 8).toByte(), (pgn shr 16).toByte())))

    override fun frames(): Flow<List<Frame>> = flow {
        loadDriver()?.let { set(AdapterStatus.State.FAILED, it); while (currentCoroutineContext().isActive) delay(1000) }
        Rp1210Native.setDataPath(dataPath())
        val buf = ByteArray(256 * 1024)
        var lastUs = 0L
        while (currentCoroutineContext().isActive) {
            val client = connect()
            if (client < 0) { delay(5000); continue }
            // A fresh unwrap per link: the adapter's counter may restart; time carries on from the last frame.
            val unwrap = TimestampUnwrap(lastUs)
            try {
                Rp1210Native.command(Rp1210Native.CMD_ALL_FILTERS_PASS, client, null)
                _status.value = _status.value.copy(state = AdapterStatus.State.CONNECTED, detail = "Connected to $deviceName",
                    versions = Rp1210Native.versions(client))
                var hwAt = 0L
                var failures = 0
                while (currentCoroutineContext().isActive) {
                    val out = ArrayList<Frame>()
                    while (true) {
                        val (pgn, da) = requests.poll() ?: break
                        val r = sendRequest(client, pgn, da)
                        if (AdapterTx.ok(r)) out += requestFrame(pgn, da, lastUs)
                        else _status.value = _status.value.copy(detail = "Request for PGN $pgn refused: ${Rp1210Native.errorText(r)}")
                    }
                    transmit(client, lastUs, out)
                    val n = Rp1210Native.readBatch(client, buf)
                    if (n < 0) {
                        failures++
                        _status.value = _status.value.copy(readErrors = _status.value.readErrors + 1, detail = "Read error: ${Rp1210Native.errorText(n)} ($n)")
                        if (failures >= 20) break   // about a second of errors: reconnect
                    } else {
                        failures = 0
                        for (m in Rp1210Codec.split(buf, n)) {
                            val raw = Rp1210Codec.parse(m) ?: continue
                            lastUs = maxOf(lastUs, unwrap.us(raw.tsUs))
                            out += Frame(lastUs, raw.pgn, raw.priority, raw.sa, raw.da, raw.data)
                        }
                        if (out.isNotEmpty()) _status.value = _status.value.copy(messages = _status.value.messages + out.size)
                    }
                    val now = System.currentTimeMillis()
                    if (now - hwAt >= 1000) {
                        hwAt = now
                        Rp1210Native.hardwareStatus(client)?.let { _status.value = _status.value.copy(hw = HwStatus.from(it)) }
                    }
                    if (out.isNotEmpty()) emit(out.sortedBy { it.tUs })
                    // A nearly full batch means more is waiting: read again at once.
                    if (n < buf.size - 4 * 2050) delay(50)
                }
            } finally {
                Rp1210Native.disconnect(client)
            }
            set(AdapterStatus.State.CONNECTING, "Link lost; reconnecting…")
            delay(2000)
        }
    }.flowOn(nativeThread).onCompletion { nativeThread.close() }

    /** The driver is called from this one thread only. */
    private val nativeThread = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "nexiq").apply { isDaemon = true } }
        .asCoroutineDispatcher()
}
