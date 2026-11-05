package com.dronepeak.app

import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.os.Build
import android.os.Process
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Result of one abstract/filesystem socket probe. */
internal data class FourGProbe(
    val channel: FourGChannel,
    val reachable: Boolean,
    val detail: String
)

/** Full diagnostics snapshot shared by the UI and the adb-triggered receiver. */
internal data class FourGDiagnosticsReport(
    val text: String,
    val reachableChannels: List<FourGChannel>,
    val probes: List<FourGProbe>
)

/**
 * Read-only 4G transport diagnostics.
 *
 * Nothing here writes an activation frame. It only checks:
 *  - which `/duss/...` abstract/filesystem socket names accept a connection,
 *  - which socket types (DGRAM/STREAM/SEQPACKET) and namespaces work,
 *  - which loopback DUML ports are listening,
 *  - what firmware/SELinux context the app is running in,
 *  - what `/proc/net/unix` exposes (when Android allows reading it).
 *
 * The report is intentionally plain text so a tester can copy/paste it or
 * `adb pull` the file written by [FourGDiagnosticsReceiver].
 */
internal object FourGDiagnostics {
    private val KNOWN_CHANNELS = listOf(
        FourGChannel.DEFAULT,
        FourGChannel(FOUR_G_SOCKET, LocalSocket.SOCKET_STREAM, LocalSocketAddress.Namespace.ABSTRACT),
        FourGChannel(FOUR_G_SOCKET, LocalSocket.SOCKET_SEQPACKET, LocalSocketAddress.Namespace.ABSTRACT),
        FourGChannel(FOUR_G_SOCKET, LocalSocket.SOCKET_DGRAM, LocalSocketAddress.Namespace.FILESYSTEM),
        FourGChannel(FOUR_G_SOCKET, LocalSocket.SOCKET_STREAM, LocalSocketAddress.Namespace.FILESYSTEM),
        FourGChannel("/duss/usb/0x205", LocalSocket.SOCKET_DGRAM, LocalSocketAddress.Namespace.ABSTRACT),
        FourGChannel("/duss/4g/0x205", LocalSocket.SOCKET_DGRAM, LocalSocketAddress.Namespace.ABSTRACT)
    )

    private val SCAN_RANGE = 0x200..0x2FF
    private val TCP_PORTS = listOf(40009, 40007, 8901, 8902, 8903, 8904)
    private const val TCP_TIMEOUT_MS = 250

    /** Channels tried before the slower 0x200..0x2FF sweep. */
    fun knownChannels(): List<FourGChannel> = KNOWN_CHANNELS

    /**
     * All channels in send-priority order: the shipped name/types first, then
     * the 0x200..0x2FF sweep. Used only when the default endpoint is down.
     */
    fun candidateChannels(): List<FourGChannel> {
        val out = LinkedHashSet<FourGChannel>(KNOWN_CHANNELS)
        for (id in SCAN_RANGE) {
            out += FourGChannel(
                "/duss/mb/0x${id.toString(16)}",
                LocalSocket.SOCKET_DGRAM,
                LocalSocketAddress.Namespace.ABSTRACT
            )
        }
        return out.toList()
    }

    /** Connects once and closes immediately; no frame is written. */
    fun probe(channel: FourGChannel): FourGProbe {
        var socket: LocalSocket? = null
        return try {
            socket = LocalSocket(channel.socketType)
            socket.connect(LocalSocketAddress(channel.name, channel.namespace))
            FourGProbe(channel, reachable = true, detail = "connected")
        } catch (e: Exception) {
            FourGProbe(
                channel,
                reachable = false,
                detail = "${e.javaClass.simpleName}: ${e.message ?: "no message"}"
            )
        } finally {
            try { socket?.close() } catch (_: Exception) {}
        }
    }

    /**
     * Returns the first connectable channel, or null. The shipped
     * `/duss/mb/0x205` DGRAM abstract channel is first, so a healthy old
     * controller never pays for the sweep.
     */
    fun findFirstReachableChannel(): FourGProbe? =
        candidateChannels().firstNotNullOfOrNull { channel ->
            probe(channel).takeIf { it.reachable }
        }

    /** Builds the full plain-text report. Never throws for a single probe. */
    fun run(): FourGDiagnosticsReport {
        val knownProbes = knownChannels().map(::probe)
        val scanProbes = SCAN_RANGE.map { id ->
            probe(
                FourGChannel(
                    "/duss/mb/0x${id.toString(16)}",
                    LocalSocket.SOCKET_DGRAM,
                    LocalSocketAddress.Namespace.ABSTRACT
                )
            )
        }

        val reachable = (knownProbes + scanProbes)
            .filter { it.reachable }
            .map { it.channel }
            .distinctBy { "${it.name}|${it.socketType}|${it.namespace}" }

        val inventory = LocalSocketInventory.capture()
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())

        val report = buildString {
            appendLine("DronePeak 4G diagnostics")
            appendLine("Time: $time")
            appendLine("App: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("UID: ${Process.myUid()}")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
            appendLine("Product: ${Build.PRODUCT}")
            appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Build display: ${Build.DISPLAY}")
            appendLine("Build id: ${Build.ID}")
            appendLine("Build incremental: ${Build.VERSION.INCREMENTAL}")
            appendLine("Fingerprint: ${Build.FINGERPRINT}")
            appendLine("SELinux: ${selinuxStatus()}")
            appendLine()
            appendLine("Loopback DUML ports:")
            for (port in TCP_PORTS) {
                appendLine("  $port: ${tcpStatus(port)}")
            }
            appendLine()
            appendLine("Known 4G channels:")
            for (probe in knownProbes) {
                appendLine("  ${probe.channel.describe()}: ${probe.status()}")
            }
            appendLine()
            appendLine("Scan /duss/mb/0x200..0x2ff (DGRAM abstract):")
            val scanReachable = scanProbes.filter { it.reachable }
            appendLine("  ${scanProbes.size} probed, ${scanReachable.size} reachable")
            for (probe in scanReachable.take(32)) {
                appendLine("  ${probe.channel.describe()}")
            }
            if (scanReachable.size > 32) {
                appendLine("  ... ${scanReachable.size - 32} more")
            }
            appendLine()
            appendLine("/proc/net inventory:")
            appendLine("  complete: ${inventory.complete} (${inventory.durationMs} ms)")
            appendLine("  readable: ${inventory.readableProcSources.joinToString(", ").ifEmpty { "none" }}")
            if (inventory.errors.isNotEmpty()) {
                appendLine("  errors: ${inventory.errors.joinToString("; ")}")
            }
            val dussNames = inventory.unixSocketNames.filter { it.contains("duss", ignoreCase = true) }
            appendLine("  duss unix sockets: ${dussNames.joinToString(", ").ifEmpty { "none visible" }}")
            appendLine("  tcp listeners: ${inventory.tcpListenerPorts.joinToString(", ").ifEmpty { "none visible" }}")
            appendLine()
            appendLine("Reachable 4G channels (send priority):")
            if (reachable.isEmpty()) {
                appendLine("  none")
            } else {
                for (channel in reachable) {
                    appendLine("  ${channel.describe()}")
                }
            }
            appendLine()
            appendLine("Notes:")
            appendLine("  - A connectable DUSS socket proves the route exists, not that the dongle is paired or LTE is available.")
            appendLine("  - The targeted 0x51:0x1A request is the preferred activation path; the 128-frame sweep is legacy.")
        }

        return FourGDiagnosticsReport(report, reachable, knownProbes + scanProbes)
    }

    private fun selinuxStatus(): String = try {
        when (val value = File("/sys/fs/selinux/enforce").readText().trim()) {
            "1" -> "Enforcing (1)"
            "0" -> "Permissive (0)"
            else -> "unknown ($value)"
        }
    } catch (e: Exception) {
        "unknown (${e.javaClass.simpleName}: ${e.message})"
    }

    private fun tcpStatus(port: Int): String = try {
        Socket().use { socket ->
            socket.connect(InetSocketAddress("127.0.0.1", port), TCP_TIMEOUT_MS)
        }
        "open"
    } catch (e: Exception) {
        "${e.javaClass.simpleName}: ${e.message ?: "no message"}"
    }
}

private fun FourGChannel.describe(): String =
    "$name $typeLabel $namespaceLabel"

private fun FourGProbe.status(): String =
    if (reachable) "OK" else detail
