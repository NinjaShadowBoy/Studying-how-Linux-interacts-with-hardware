import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap

import kotlinx.serialization.*
import kotlinx.serialization.json.*
import kotlin.time.Duration
import kotlin.time.Duration.Companion.nanoseconds

/**
 * Advanced Network Device Management System
 *
 * This application demonstrates:
 * - Network intface discovery and monitoring
 * - Real-time traffic statistics tracking
 * - Wi-Fi scanning and analysis
 * - Connection state management
 * - D-Bus-like event simulation
 * - Reactive programming with Flows
 * - Performance optimization for network monitoring
 */
@Serializable
data class NetworkInterface(
    val name: String,
    val type: String,
    val state: String,
    val ipAddresses: List<String> = emptyList(),
    val macAddress: String? = null,
    val mtu: Int = 0,
    val isUp: Boolean = false,
    val isRunning: Boolean = false
)

@Serializable
data class InterfaceStats(
    val interfaceName: String,
    val rxBytes: Long,
    val rxPackets: Long,
    val rxErrors: Long,
    val txBytes: Long,
    val txPackets: Long,
    val txErrors: Long,
    val timestamp: String = LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)
)

@Serializable
data class WiFiNetwork(
    val ssid: String,
    val bssid: String,
    val frequency: Int,
    val signalStrength: Int,
    val security: String,
    val channel: Int,
    val quality: String,
    val lastSeen: String = LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)
)

@Serializable
data class NetworkEvent(
    val type: String,
    val interfaceName: String,
    val description: String,
    val timestamp: String = LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)
)

class NetworkDeviceManager {
    val interfaceCache = ConcurrentHashMap<String, NetworkInterface>()
    private val statsHistory = ConcurrentHashMap<String, MutableList<InterfaceStats>>()
    private val wifiNetworks = ConcurrentHashMap<String, WiFiNetwork>()
    private val eventLog = mutableListOf<NetworkEvent>()
    private val maxHistorySize = 100

    companion object {
        private const val PROC_NET_DEV = "/proc/net/dev"
        private const val PROC_NET_WIRELESS = "/proc/net/wireless"
        private const val SYS_CLASS_NET = "/sys/class/net"
    }

    /**
     * Execute system commands safely with error handling
     */
    private suspend fun executeCommand(command: String): String = withContext(Dispatchers.IO) {
        try {
            val process = ProcessBuilder(*command.split(" ").toTypedArray()).redirectErrorStream(true).start()

            val result = process.inputStream.bufferedReader().readText()
            process.waitFor()
            result.trim()
        } catch (e: Exception) {
            logEvent("ERROR", "system", "Command failed: $command - ${e.message}")
            ""
        }
    }

    /**
     * Discover all network interfaces using multiple sources
     */
    suspend fun discoverInterfaces(): List<NetworkInterface> = withContext(Dispatchers.IO) {
        val interfaces = mutableListOf<NetworkInterface>()

        // Method 1: Parse /sys/class/net
        try {
            File(SYS_CLASS_NET).listFiles()?.forEach { interfaceDir ->
                if (interfaceDir.isDirectory) {
                    val name = interfaceDir.name
                    val intface = buildNetworkInterface(name)
                    interfaces.add(intface)
                    interfaceCache[name] = intface
                }
            }
        } catch (e: Exception) {
            logEvent("ERROR", "discovery", "Failed to read $SYS_CLASS_NET: ${e.message}")
        }

        // Method 2: Parse 'ip link show' output as backup
        if (interfaces.isEmpty()) {
            val ipOutput = executeCommand("ip link show")
            interfaces.addAll(parseIpLinkOutput(ipOutput))
        }

        interfaces
    }

    /**
     * Build detailed intface information from sys filesystem
     */
    private suspend fun buildNetworkInterface(name: String): NetworkInterface = withContext(Dispatchers.IO) {
        val sysPath = "$SYS_CLASS_NET/$name"

        val type = readSysFile("$sysPath/type")?.let { type ->
            when (type.toIntOrNull()) {
                1 -> "Ethernet"
                772 -> "Loopback"
                801 -> "Wi-Fi"
                else -> "Unknown($type)"
            }
        } ?: "Unknown"

        val state = readSysFile("$sysPath/operstate") ?: "unknown"
        val macAddress = readSysFile("$sysPath/address")
        val mtu = readSysFile("$sysPath/mtu")?.toIntOrNull() ?: 0
        val flags = readSysFile("$sysPath/flags")?.toIntOrNull(16) ?: 0

        // Parse IP addresses using 'ip addr show'
        val ipAddresses = parseIpAddresses(name)

        NetworkInterface(
            name = name,
            type = type,
            state = state,
            ipAddresses = ipAddresses,
            macAddress = macAddress,
            mtu = mtu,
            isUp = (flags and 0x1) != 0,      // IFF_UP
            isRunning = (flags and 0x40) != 0  // IFF_RUNNING
        )
    }

    /**
     * Read a single line from a sys filesystem file
     */
    private fun readSysFile(path: String): String? {
        return try {
            File(path).readText().trim()
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Parse IP addresses for a specific intface
     */
    private suspend fun parseIpAddresses(interfaceName: String): List<String> {
        val output = executeCommand("ip addr show $interfaceName")
        val addresses = mutableListOf<String>()

        // Parse inet and inet6 lines
        output.lines().forEach { line ->
            val trimmed = line.trim()
            when {
                trimmed.startsWith("inet ") -> {
                    val parts = trimmed.split(" ")
                    if (parts.size >= 2) {
                        addresses.add("IPv4: ${parts[1]}")
                    }
                }

                trimmed.startsWith("inet6 ") -> {
                    val parts = trimmed.split(" ")
                    if (parts.size >= 2) {
                        addresses.add("IPv6: ${parts[1]}")
                    }
                }
            }
        }

        return addresses
    }

    /**
     * Parse 'ip link show' output as fallback method
     */
    private fun parseIpLinkOutput(output: String): List<NetworkInterface> {
        val interfaces = mutableListOf<NetworkInterface>()
        val lines = output.lines()

        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (line.matches("^\\d+:.*".toRegex())) {
                // Parse intface line: "2: eth0: <BROADCAST,MULTICAST,UP,LOWER_UP> mtu 1500..."
                val parts = line.split(" ")
                if (parts.size >= 2) {
                    val name = parts[1].removeSuffix(":")
                    val flags = if (line.contains("<")) {
                        line.substringAfter("<").substringBefore(">")
                    } else ""

                    val isUp = flags.contains("UP")
                    val isRunning = flags.contains("LOWER_UP")
                    val state = when {
                        isRunning -> "up"
                        isUp -> "down"
                        else -> "unknown"
                    }

                    interfaces.add(
                        NetworkInterface(
                            name = name, type = "Unknown", state = state, isUp = isUp, isRunning = isRunning
                        )
                    )
                }
            }
            i++
        }

        return interfaces
    }

    /**
     * Create a Flow that monitors intface statistics
     */
    fun interfaceStatsFlow(): Flow<InterfaceStats> = flow {
        while (true) {
            try {
                val stats = parseInterfaceStats()
                stats.forEach { stat ->
                    // Update history of interface
                    val history = statsHistory.computeIfAbsent(stat.interfaceName) { mutableListOf() }
                    history.add(stat)
                    if (history.size > maxHistorySize) {
                        history.removeAt(0)
                    }

                    emit(stat)
                }
            } catch (e: Exception) {
                logEvent("ERROR", "stats", "Failed to parse interface stats: ${e.message}")
            }
            delay(1000) // Update every second
        }
    }.flowOn(Dispatchers.IO)

    /**
     * Parse /proc/net/dev for intface statistics
     */
    private suspend fun parseInterfaceStats(): List<InterfaceStats> = withContext(Dispatchers.IO) {
        val stats = mutableListOf<InterfaceStats>()

        try {
            File(PROC_NET_DEV).readLines().drop(2).forEach { line -> // Skip header lines
                val parts = line.trim().split("\\s+".toRegex())
                if (parts.size >= 17) {
                    val interfaceName = parts[0].removeSuffix(":")
                    stats.add(
                        InterfaceStats(
                            interfaceName = interfaceName,
                            rxBytes = parts[1].toLongOrNull() ?: 0,
                            rxPackets = parts[2].toLongOrNull() ?: 0,
                            rxErrors = parts[3].toLongOrNull() ?: 0,
                            txBytes = parts[9].toLongOrNull() ?: 0,
                            txPackets = parts[10].toLongOrNull() ?: 0,
                            txErrors = parts[11].toLongOrNull() ?: 0
                        )
                    )
                }
            }
        } catch (e: Exception) {
            logEvent("ERROR", "stats", "Failed to read $PROC_NET_DEV: ${e.message}")
        }

        stats
    }

    /**
     * Scan for Wi-Fi networks using nmcli
     */
    suspend fun scanWiFiNetworks(): List<WiFiNetwork> = withContext(Dispatchers.IO) {
        val networks = mutableListOf<WiFiNetwork>()

        try {
            // Trigger a fresh scan
            executeCommand("nmcli device wifi rescan")
            delay(2000) // Wait for scan to complete

            // Get scan results
            val output = executeCommand("nmcli -f SSID,BSSID,CHAN,FREQ,SIGNAL,SECURITY device wifi list")

            output.lines().drop(1).forEach { line -> // Skip header
                val parts = line.trim().split("\\s+".toRegex(), 6)
                if (parts.size >= 5) {
                    val ssid = parts[0].ifEmpty { "Hidden Network" }
                    val bssid = parts[1]
                    val channel = parts[2].toIntOrNull() ?: 0
                    val frequency = parts[3].toIntOrNull() ?: 0
                    val signal = parts[4].toIntOrNull() ?: -100
                    val security = if (parts.size >= 6) parts[5] else "Open"

                    val quality = interpretSignalStrength(signal)

                    val network = WiFiNetwork(
                        ssid = ssid,
                        bssid = bssid,
                        frequency = frequency,
                        signalStrength = signal,
                        security = security,
                        channel = channel,
                        quality = quality
                    )

                    networks.add(network)
                    wifiNetworks[bssid] = network
                }
            }
        } catch (e: Exception) {
            logEvent("ERROR", "wifi", "Failed to scan Wi-Fi networks: ${e.message}")
        }

        return@withContext networks.sortedByDescending { it.signalStrength }
    }

    /**
     * Interpret Wi-Fi signal strength
     */
    private fun interpretSignalStrength(rssi: Int): String = when {
        rssi >= -30 -> "Excellent"
        rssi >= -50 -> "Very Good"
        rssi >= -60 -> "Good"
        rssi >= -70 -> "Fair"
        rssi >= -80 -> "Poor"
        else -> "Very Poor"
    }

    /**
     * Monitor intface state changes
     */
    fun interfaceStateFlow(): Flow<NetworkEvent> = flow {
        val previousStates = mutableMapOf<String, String>()

        while (true) {
            try {
                val interfaces = discoverInterfaces()
                interfaces.forEach { intface ->
                    val currentState = "${intface.state}:${intface.isUp}:${intface.isRunning}"
                    val previousState = previousStates[intface.name]

                    if (previousState != null && previousState != currentState) {
                        val event = NetworkEvent(
                            type = "STATE_CHANGE",
                            interfaceName = intface.name,
                            description = "Interface ${intface.name} changed from $previousState to $currentState"
                        )
                        logEvent(event.type, event.interfaceName, event.description)
                        emit(event)
                    }

                    previousStates[intface.name] = currentState
                }
            } catch (e: Exception) {
                logEvent("ERROR", "monitor", "Interface monitoring error: ${e.message}")
            }
            delay(2000) // Check every 2 seconds
        }
    }.flowOn(Dispatchers.IO)

    /**
     * Calculate traffic rates from statistics history
     */
    fun calculateTrafficRates(interfaceName: String): Pair<Double, Double>? {
        val history = statsHistory[interfaceName] ?: return null
        if (history.size < 2) return null

        val latest = history.last()
        val previous = history[history.size - 2]

        val timeDiff = 1.0 // Assuming 1 second interval
        val rxRate = (latest.rxBytes - previous.rxBytes) / timeDiff
        val txRate = (latest.txBytes - previous.txBytes) / timeDiff

        return Pair(rxRate, txRate)
    }

    /**
     * Get intface utilization percentage
     */
    fun getInterfaceUtilization(interfaceName: String): Double {
        // This is a simplified calculation
        // Real implementation would need to know intface speed
        val rates = calculateTrafficRates(interfaceName) ?: return 0.0
        val totalRate = rates.first + rates.second

        // Assume 1 Gbps intface for calculation
        val maxRate = 1_000_000_000.0 / 8 // Convert to bytes per second
        return (totalRate / maxRate) * 100
    }

    /**
     * Log network events
     */
    private fun logEvent(type: String, intface: String, description: String) {
        val event = NetworkEvent(type, intface, description)
        eventLog.add(event)

        // Keep only last 1000 events
        if (eventLog.size > 1000) {
            eventLog.removeAt(0)
        }
    }

    /**
     * Export current state to JSON
     */
    suspend fun exportToJson(filename: String) = withContext(Dispatchers.IO) {
        try {
            val data = mapOf(
                "interfaces" to interfaceCache.values.toList(),
                "wifiNetworks" to wifiNetworks.values.toList(),
                "recentEvents" to eventLog.takeLast(50),
                "timestamp" to LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)
            )

            File(filename).writeText(Json.encodeToString(data))
            println("Network data exported to $filename")
        } catch (e: Exception) {
            println("Failed to export data: ${e.message}")
        }
    }

    /**
     * Display comprehensive network dashboard
     */
    suspend fun displayDashboard() {
        while (true) {
            executeCommand("clear")
            print("\u001b[2J\u001b[H") // Clear screen and move cursor to top
            println("╔════════════════════════════════════════════════════════════════════════════════════════════════╗")
            println("║                               Network Device Management Dashboard                              ║")
            println("╚════════════════════════════════════════════════════════════════════════════════════════════════╝")
            println()

            // Interface Overview
            println("📡 Network Interfaces:")
            println("┌─────────────┬──────────┬──────────┬────────────────────────────────┬─────────────┬─────────────┐")
            println("│ Interface   │ Type     │ State    │ IP Address                     │ RX Rate     │ TX Rate     │")
            println("├─────────────┼──────────┼──────────┼────────────────────────────────┼─────────────┼─────────────┤")


            interfaceCache.values.forEach { intface ->
                val ipAddr = intface.ipAddresses.firstOrNull()?.take(30) ?: "None"
                val rates = calculateTrafficRates(intface.name)
                val rxRate = rates?.first?.let { formatBytes(it) } ?: "0 B/s"
                val txRate = rates?.second?.let { formatBytes(it) } ?: "0 B/s"

                printf(
                    "│ %-11s │ %-8s │ %-8s │ %-30s │ %-11s │ %-11s │\n",
                    intface.name.take(11),
                    intface.type.take(8),
                    intface.state.take(8),
                    ipAddr,
                    rxRate.take(11),
                    txRate.take(11)
                )
            }
            println("└─────────────┴──────────┴──────────┴────────────────────────────────┴─────────────┴─────────────┘")
            println()

            // Wi-Fi Networks (if any)
            if (wifiNetworks.isNotEmpty()) {
                println("📶 Nearby Wi-Fi Networks:")
                println("┌─────────────────────┬──────────────────┬────────┬──────────┬─────────────┐")
                println("│ SSID                │ BSSID            │ CH     │ Signal   │ Security    │")
                println("├─────────────────────┼──────────────────┼────────┼──────────┼─────────────┤")

                wifiNetworks.values.sortedByDescending { it.signalStrength }.take(5).forEach { network ->
                    printf(
                        "│ %-19s │ %-16s │ %-6s │ %-8s │ %-11s │\n",
                        network.ssid.take(19),
                        network.bssid.take(16),
                        network.channel.toString(),
                        "${network.signalStrength} dBm",
                        network.security.take(11)
                    )
                }
                println("└─────────────────────┴──────────────────┴────────┴──────────┴─────────────┘")
                println()
            }

            // Recent Events
            println("📋 Recent Network Events:")
            eventLog.takeLast(5).forEach { event ->
                println(
                    "  ${
                        event.timestamp.substringAfter("T").substringBefore(".")
                    } [${event.type}] ${event.interfaceName}: ${event.description}"
                )
            }

            println("\nPress Ctrl+C to exit...")
            delay(3000) // Update every 3 seconds
        }
    }

    private fun printf(format: String, vararg args: Any) {
        print(String.format(format, *args))
    }

    private fun formatBytes(bytes: Double): String = when {
        bytes >= 1_000_000_000 -> "%.1f GB/s".format(bytes / 1_000_000_000)
        bytes >= 1_000_000 -> "%.1f MB/s".format(bytes / 1_000_000)
        bytes >= 1_000 -> "%.1f KB/s".format(bytes / 1_000)
        else -> "%.0f B/s".format(bytes)
    }
}

/**
 * Main application class that orchestrates all network monitoring
 */
class NetworkMonitorApp {
    private val deviceManager = NetworkDeviceManager()
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    suspend fun start() {
        println("🚀 Starting Network Device Management System...")

        // Initial discovery
        deviceManager.discoverInterfaces()
        println("✓ Discovered ${deviceManager.interfaceCache.size} network interfaces")

        // Start monitoring flows
        scope.launch {
            deviceManager.interfaceStatsFlow().catch { e -> println("Stats flow error: ${e.message}") }
                .collect { /* Stats are automatically cached */ }
        }

        scope.launch {
            deviceManager.interfaceStateFlow().catch { e -> println("State flow error: ${e.message}") }
                .collect { event ->
                    println("🔄 ${event.description}")
                }
        }

        // Periodic Wi-Fi scanning
        scope.launch {
            while (true) {
                try {
                    val networks = deviceManager.scanWiFiNetworks()
                    if (networks.isNotEmpty()) {
                        println("📶 Discovered ${networks.size} Wi-Fi networks")
                    }
                } catch (e: Exception) {
                    println("Wi-Fi scan error: ${e.message}")
                }
                delay(30_000) // Scan every 30 seconds
            }
        }

        // Auto-export data
        scope.launch {
            while (true) {
                delay(60_000) // Export every minute
                deviceManager.exportToJson("network_data.json")
            }
        }

        // Start dashboard
        deviceManager.displayDashboard()
    }

    fun stop() {
        scope.cancel()
        println("🛑 Network monitoring stopped")
    }
}

fun <T> profile(name: String = "Task", task: () -> T): T {
    val begin = System.nanoTime()
    val result = task()
    val end = System.nanoTime()

    val duration = (end - begin).nanoseconds
    println("$name took $duration")
    return result
}

/**
 * Entry point
 */
fun main() = runBlocking {
    val s = StringBuilder()
    println("Processing ...")

    profile("s.append(i) for i in 0 to 50M") {
        for (i in 0..50_000_000) s.append(i)
    }

    val s1 = StringBuilder()
    profile("Using ints") {
        (0..Char.MAX_VALUE.code).forEach { i ->
            s1.append("│  %-5s = %-4s  ".format(i, Char(i)))
            if (i%10 == 0) s1.append("│\n")
        }
    }

    profile("println(s)"){
        println(s)
    }

//    val app = NetworkMonitorApp()
//
//    // Handle graceful shutdown
//    Runtime.getRuntime().addShutdownHook(Thread {
//        app.stop()
//    })
//
//    try {
//        app.start()
//    } catch (e: CancellationException) {
//        println("Application cancelled")
//    } catch (e: Exception) {
//        println("Application error: ${e.message}")
//        e.printStackTrace()
//    }
}
