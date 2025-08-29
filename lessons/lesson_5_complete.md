# 📘 Lesson 5 – Network Device Management

## 🎯 Learning Objectives

By the end of this lesson, you will:

- **Master** *network interface management* on Linux, understanding how Wi-Fi, Ethernet, and virtual interfaces are orchestrated by the kernel and userspace tools, like a conductor directing a digital orchestra.
- **Harness** *system tools* like `ip`, `nmcli`, and `/proc/net/*` to query, configure, and monitor network devices programmatically, turning command-line wizardry into Kotlin code.
- **Build** sophisticated *network monitoring applications* using Kotlin Coroutines and Flows to track interface statistics, connection states, and traffic patterns in real-time, like a network traffic control tower.
- **Implement** a *CLI Wi-Fi scanner* that discovers access points, analyzes signal strengths, and tracks network topology changes, transforming your computer into a digital radar station.
- **Explore** *D-Bus introspection* for real-time network events, tapping into the system's message bus to catch interface state changes as they happen, like listening to the kernel's radio chatter.
- **Apply* advanced *reactive programming patterns* to handle network events, connection state changes, and interface hotplugging with robust error handling and performance optimization.

## 🔗 Building on Previous Lessons

- **Lesson 1**: You explored the *system-hardware interface*, learning how devices appear in `/dev`, `/proc`, and `/sys`, using tools like `lsusb` and `dmesg` to inspect hardware.
- **Lesson 2**: You mastered *file descriptors* and the Unix philosophy of "everything is a file," understanding how programs communicate with hardware through standard interfaces.
- **Lesson 3**: You wielded *Kotlin Coroutines* and *Flows* to build reactive system monitors, handling asynchronous I/O operations with elegant concurrency patterns.
- **Lesson 4**: You created *reactive file system watchers* using `inotify`, monitoring directory changes and turning file system events into live data streams.

**Lesson 5** extends these foundations into the networking realm, where interfaces aren't just files but complex state machines with protocols, drivers, and dynamic configurations. You'll discover how network devices bridge the gap between your application and the wider digital world, using the same reactive patterns but adapted for the unique challenges of network management.

## 🧠 Core Concepts

### 1. Network Interface Architecture: The Digital Highway System

**Definition**: A *network interface* is a software and/or hardware component that connects your system to a network, acting as a bridge between your applications and the physical or virtual network medium. Think of it as a highway on-ramp that allows your data packets to join the traffic flow of the internet.

**Analogy**: Network interfaces are like ports in a bustling harbor. Each port (interface) has its own dock number (`eth0`, `wlan0`, `lo`), handles specific types of ships (protocols), and connects to different sea routes (networks). The harbor master (NetworkManager) coordinates which ships use which ports, while customs officers (firewalls) inspect the cargo (packets).

**Interface Types**:

- **Physical Ethernet** (`eth0`, `enp3s0`): Like a stable, high-speed highway with dedicated lanes
- **Wi-Fi** (`wlan0`, `wlp2s0`): Like a wireless bridge that can connect to different destinations
- **Loopback** (`lo`): A circular highway for local traffic that never leaves the city
- **Virtual** (`docker0`, `br0`, `tun0`): Software-defined roads built for specific purposes
- **USB Ethernet** (`usb0`): Temporary highways that appear when you plug in adapters

**Interface States**:

```kotlin
enum class InterfaceState {
    UP,          // Active and ready for traffic
    DOWN,        // Inactive, like a closed highway
    UNKNOWN,     // State unclear or transitioning
    LOWERLAYERDOWN, // Physical layer issues (cable unplugged)
    TESTING,     // Interface in test mode
    DORMANT,     // Waiting for external event
    NOTPRESENT   // Hardware not detected
}
```

### 2. The Network Stack: From Application to Wire

**Layer Architecture**: Network communication follows a layered approach, each layer handling specific responsibilities:

```
Application Layer (HTTP, SSH, DNS)
    ↓ (Sockets API)
Transport Layer (TCP, UDP)
    ↓ (System calls)
Network Layer (IP, Routing)
    ↓ (Netfilter hooks)
Link Layer (Ethernet, Wi-Fi)
    ↓ (Device drivers)
Physical Layer (Cables, Radio waves)
```

**Kernel Network Subsystem**:

- **Socket Buffer (sk_buff)**: The kernel's packet container, like a shipping envelope
- **Network Device Structure**: Kernel representation of each interface
- **Protocol Handlers**: Code that processes different packet types
- **Traffic Control (TC)**: Quality of service and bandwidth management
- **Netfilter**: Packet filtering and modification framework

### 3. Network Configuration Tools: The Command Center

**Traditional Tools vs Modern Alternatives**:

| Old Tool | New Tool | Purpose | Analogy |
|----------|----------|---------|---------|
| `ifconfig` | `ip` | Interface configuration | Old vs new control panel |
| `route` | `ip route` | Routing table | Road map management |
| `arp` | `ip neigh` | ARP table | Address book lookup |
| `netstat` | `ss` | Connection listing | Phone call directory |

**The `ip` Command**: Swiss Army knife of network management

```bash
ip link show                    # List all interfaces
ip addr show eth0              # Show IP addresses on eth0
ip route show                  # Display routing table
ip link set eth0 up            # Bring interface up
ip addr add 192.168.1.100/24 dev eth0  # Add IP address
```

**NetworkManager and `nmcli`**: High-level network orchestration

```bash
nmcli device status            # Show device status
nmcli connection show          # List connections
nmcli device wifi list         # Scan for Wi-Fi networks
nmcli connection up "WiFi-Name" # Connect to Wi-Fi
```

### 4. Proc Filesystem: Network Intelligence Gathering

**Key Network Files in `/proc/net/`**:

| File | Content | Use Case |
|------|---------|----------|
| `/proc/net/dev` | Interface statistics | Traffic monitoring |
| `/proc/net/route` | IPv4 routing table | Route analysis |
| `/proc/net/wireless` | Wi-Fi interface details | Signal strength |
| `/proc/net/tcp` | Active TCP connections | Connection tracking |
| `/proc/net/udp` | Active UDP sockets | Service monitoring |
| `/proc/net/arp` | ARP table | MAC address mapping |

**Example**: Reading interface statistics

```bash
cat /proc/net/dev
# Inter-|   Receive                                                |  Transmit
#  face |bytes    packets errs drop fifo frame compressed multicast|bytes    packets errs drop fifo colls carrier compressed
#     lo:    2340      24    0    0    0     0          0         0     2340      24    0    0    0     0       0          0
#   eth0: 145236421  154234    0    0    0     0          0      8534  18745632   98765    0    0    0     0       0          0
```

### 5. Wi-Fi Management: Wireless Wizardry

**Wi-Fi Stack Components**:

- **nl80211**: Kernel netlink interface for 802.11 management
- **cfg80211**: Kernel configuration API for wireless devices
- **mac80211**: Generic 802.11 implementation in the kernel
- **Device Drivers**: Hardware-specific code (e.g., iwlwifi for Intel)
- **WPA Supplicant**: Userspace daemon for Wi-Fi authentication

**Scanning Process**:

1. **Trigger Scan**: Request kernel to scan for access points
2. **Passive/Active**: Listen for beacons or send probe requests
3. **Results Collection**: Gather SSID, BSSID, signal strength, security
4. **BSS Database**: Maintain a database of discovered networks

**Signal Strength Interpretation**:

```kotlin
fun interpretSignalStrength(rssi: Int): String = when {
    rssi >= -30 -> "Excellent (${rssi} dBm)"
    rssi >= -50 -> "Very Good (${rssi} dBm)"
    rssi >= -60 -> "Good (${rssi} dBm)"
    rssi >= -70 -> "Fair (${rssi} dBm)"
    else -> "Poor (${rssi} dBm)"
}
```

### 6. D-Bus: The System Message Highway

**Definition**: *D-Bus* is a message bus system that enables different processes to communicate with each other, particularly useful for receiving real-time notifications about network changes. It's like a postal service for system components, delivering messages between the kernel, system services, and applications.

**Analogy**: Think of D-Bus as a sophisticated office intercom system. Different departments (NetworkManager, udev, systemd) can broadcast announcements or send targeted messages. Your application is like a receptionist with a radio, listening for specific announcements about network changes.

**D-Bus Network Events**:

- Interface state changes (up/down)
- New network connections
- Wi-Fi access point discoveries
- IP address assignments
- Route table modifications

## 🛠️ Complete Network Management CLI Application

Here's a comprehensive network device management application that demonstrates all these concepts:

```kotlin
#!/usr/bin/env kotlin

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.*
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap
import java.util.regex.Pattern
import kotlinx.serialization.*
import kotlinx.serialization.json.*

/**
 * Advanced Network Device Management System
 * 
 * This application demonstrates:
 * - Network interface discovery and monitoring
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
    private val interfaceCache = ConcurrentHashMap<String, NetworkInterface>()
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
            val process = ProcessBuilder(*command.split(" ").toTypedArray())
                .redirectErrorStream(true)
                .start()
            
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
                    val interface = buildNetworkInterface(name)
                    interfaces.add(interface)
                    interfaceCache[name] = interface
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
     * Build detailed interface information from sys filesystem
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
     * Parse IP addresses for a specific interface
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
                // Parse interface line: "2: eth0: <BROADCAST,MULTICAST,UP,LOWER_UP> mtu 1500..."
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
                    
                    interfaces.add(NetworkInterface(
                        name = name,
                        type = "Unknown",
                        state = state,
                        isUp = isUp,
                        isRunning = isRunning
                    ))
                }
            }
            i++
        }
        
        return interfaces
    }
    
    /**
     * Create a Flow that monitors interface statistics
     */
    fun interfaceStatsFlow(): Flow<InterfaceStats> = flow {
        while (true) {
            try {
                val stats = parseInterfaceStats()
                stats.forEach { stat ->
                    // Update history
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
     * Parse /proc/net/dev for interface statistics
     */
    private suspend fun parseInterfaceStats(): List<InterfaceStats> = withContext(Dispatchers.IO) {
        val stats = mutableListOf<InterfaceStats>()
        
        try {
            File(PROC_NET_DEV).readLines().drop(2).forEach { line -> // Skip header lines
                val parts = line.trim().split("\\s+".toRegex())
                if (parts.size >= 17) {
                    val interfaceName = parts[0].removeSuffix(":")
                    stats.add(InterfaceStats(
                        interfaceName = interfaceName,
                        rxBytes = parts[1].toLongOrNull() ?: 0,
                        rxPackets = parts[2].toLongOrNull() ?: 0,
                        rxErrors = parts[3].toLongOrNull() ?: 0,
                        txBytes = parts[9].toLongOrNull() ?: 0,
                        txPackets = parts[10].toLongOrNull() ?: 0,
                        txErrors = parts[11].toLongOrNull() ?: 0
                    ))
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
     * Monitor interface state changes
     */
    fun interfaceStateFlow(): Flow<NetworkEvent> = flow {
        val previousStates = mutableMapOf<String, String>()
        
        while (true) {
            try {
                val interfaces = discoverInterfaces()
                interfaces.forEach { interface ->
                    val currentState = "${interface.state}:${interface.isUp}:${interface.isRunning}"
                    val previousState = previousStates[interface.name]
                    
                    if (previousState != null && previousState != currentState) {
                        val event = NetworkEvent(
                            type = "STATE_CHANGE",
                            interfaceName = interface.name,
                            description = "Interface ${interface.name} changed from $previousState to $currentState"
                        )
                        logEvent(event.type, event.interfaceName, event.description)
                        emit(event)
                    }
                    
                    previousStates[interface.name] = currentState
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
     * Get interface utilization percentage
     */
    fun getInterfaceUtilization(interfaceName: String): Double {
        // This is a simplified calculation
        // Real implementation would need to know interface speed
        val rates = calculateTrafficRates(interfaceName) ?: return 0.0
        val totalRate = rates.first + rates.second
        
        // Assume 1 Gbps interface for calculation
        val maxRate = 1_000_000_000.0 / 8 // Convert to bytes per second
        return (totalRate / maxRate) * 100
    }
    
    /**
     * Log network events
     */
    private fun logEvent(type: String, interface: String, description: String) {
        val event = NetworkEvent(type, interface, description)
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
            print("\u001b[2J\u001b[H") // Clear screen and move cursor to top
            println("╔════════════════════════════════════════════════════════════════════════════════╗")
            println("║                          Network Device Management Dashboard                    ║")
            println("╚════════════════════════════════════════════════════════════════════════════════╝")
            println()
            
            // Interface Overview
            println("📡 Network Interfaces:")
            println("┌─────────────┬──────────┬──────────┬────────────────┬─────────────┬─────────────┐")
            println("│ Interface   │ Type     │ State    │ IP Address     │ RX Rate     │ TX Rate     │")
            println("├─────────────┼──────────┼──────────┼────────────────┼─────────────┼─────────────┤")
            
            interfaceCache.values.forEach { interface ->
                val ipAddr = interface.ipAddresses.firstOrNull()?.take(14) ?: "None"
                val rates = calculateTrafficRates(interface.name)
                val rxRate = rates?.first?.let { formatBytes(it) } ?: "0 B/s"
                val txRate = rates?.second?.let { formatBytes(it) } ?: "0 B/s"
                
                printf("│ %-11s │ %-8s │ %-8s │ %-14s │ %-11s │ %-11s │\n",
                    interface.name.take(11),
                    interface.type.take(8),
                    interface.state.take(8),
                    ipAddr,
                    rxRate.take(11),
                    txRate.take(11)
                )
            }
            println("└─────────────┴──────────┴──────────┴────────────────┴─────────────┴─────────────┘")
            println()
            
            // Wi-Fi Networks (if any)
            if (wifiNetworks.isNotEmpty()) {
                println("📶 Nearby Wi-Fi Networks:")
                println("┌─────────────────────┬──────────────────┬────────┬──────────┬─────────────┐")
                println("│ SSID                │ BSSID            │ CH     │ Signal   │ Security    │")
                println("├─────────────────────┼──────────────────┼────────┼──────────┼─────────────┤")
                
                wifiNetworks.values.sortedByDescending { it.signalStrength }.take(5).forEach { network ->
                    printf("│ %-19s │ %-16s │ %-6s │ %-8s │ %-11s │\n",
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
                println("  ${event.timestamp.substringAfter("T").substringBefore(".")} [${event.type}] ${event.interfaceName}: ${event.description}")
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
            deviceManager.interfaceStatsFlow()
                .catch { e -> println("Stats flow error: ${e.message}") }
                .collect { /* Stats are automatically cached */ }
        }
        
        scope.launch {
            deviceManager.interfaceStateFlow()
                .catch { e -> println("State flow error: ${e.message}") }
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

/**
 * Entry point
 */
fun main() = runBlocking {
    val app = NetworkMonitorApp()
    
    // Handle graceful shutdown
    Runtime.getRuntime().addShutdownHook(Thread {
        app.stop()
    })
    
    try {
        app.start()
    } catch (e: CancellationException) {
        println("Application cancelled")
    } catch (e: Exception) {
        println("Application error: ${e.message}")
        e.printStackTrace()
    }
}
```

## 📝 CLI Wi-Fi Scanner Challenge

Build a dedicated Wi-Fi scanner tool with advanced features:

```kotlin
#!/usr/bin/env kotlin

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.*
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Advanced Wi-Fi Scanner and Analyzer
 * Features:
 * - Real-time network discovery
 * - Signal strength analysis
 * - Channel utilization mapping
 * - Security assessment
 * - Historical tracking
 */

data class WiFiScanResult(
    val ssid: String,
    val bssid: String,
    val frequency: Int,
    val channel: Int,
    val signalStrength: Int,
    val quality: String,
    val security: String,
    val vendor: String?,
    val lastSeen: LocalDateTime = LocalDateTime.now()
)

class WiFiScanner {
    private val discoveredNetworks = mutableMapOf<String, WiFiScanResult>()
    private val signalHistory = mutableMapOf<String, MutableList<Pair<LocalDateTime, Int>>>()
    
    fun scanFlow(): Flow<List<WiFiScanResult>> = flow {
        while (true) {
            val networks = performScan()
            updateHistory(networks)
            emit(networks)
            delay(5000) // Scan every 5 seconds
        }
    }.flowOn(Dispatchers.IO)
    
    private suspend fun performScan(): List<WiFiScanResult> = withContext(Dispatchers.IO) {
        // Implementation would use platform-specific Wi-Fi APIs
        // This is a simulation for demonstration
        val results = mutableListOf<WiFiScanResult>()
        
        try {
            val output = executeCommand("nmcli -f ALL device wifi list")
            // Parse and create WiFiScanResult objects
            // ... parsing logic ...
        } catch (e: Exception) {
            println("Scan failed: ${e.message}")
        }
        
        results
    }
    
    private fun updateHistory(networks: List<WiFiScanResult>) {
        networks.forEach { network ->
            val history = signalHistory.computeIfAbsent(network.bssid) { mutableListOf() }
            history.add(Pair(LocalDateTime.now(), network.signalStrength))
            
            // Keep only last 100 readings
            if (history.size > 100) {
                history.removeAt(0)
            }
        }
    }
    
    fun analyzeChannelUtilization(): Map<Int, List<WiFiScanResult>> {
        return discoveredNetworks.values.groupBy { it.channel }
    }
    
    fun getSignalTrend(bssid: String): String {
        val history = signalHistory[bssid] ?: return "No data"
        if (history.size < 2) return "Insufficient data"
        
        val recent = history.takeLast(10)
        val trend = recent.last().second - recent.first().second
        
        return when {
            trend > 5 -> "Improving"
            trend < -5 -> "Degrading"
            else -> "Stable"
        }
    }
    
    // Additional methods for security analysis, vendor lookup, etc.
    private suspend fun executeCommand(command: String): String {
        // Command execution implementation
        return ""
    }
}
```

## 🎓 Quizzes and Advanced Challenges

### Quiz 1: Network Interface Fundamentals

1. **What does the `operstate` file in `/sys/class/net/eth0/` represent?**
   - A) Interface configuration
   - B) Current operational state
   - C) Driver version
   - **Answer**: B

2. **Which command shows detailed routing table information?**
   - A) `ip route show`
   - B) `netstat -rn`
   - C) Both A and B
   - **Answer**: C

3. **What is the purpose of the loopback interface?**
   - A) Internet connectivity
   - B) Local inter-process communication
   - C) Wi-Fi management
   - **Answer**: B

### Challenge 1: Network Topology Mapper

Build a tool that:

- Discovers all local network interfaces
- Maps IP subnets and routes
- Identifies gateway devices
- Creates a visual network diagram (ASCII art)

### Quiz 2: Wi-Fi and Wireless

1. **What does RSSI measure?**
   - A) Network speed
   - B) Signal strength
   - C) Encryption level
   - **Answer**: B

2. **Which 802.11 standard operates on 5GHz?**
   - A) 802.11b
   - B) 802.11g
   - C) 802.11a
   - **Answer**: C

3. **What is a BSSID?**
   - A) Network name
   - B) Access point MAC address
   - C) Encryption key
   - **Answer**: B

### Challenge 2: Wi-Fi Security Analyzer

Create a tool that:

- Scans for Wi-Fi networks
- Identifies security vulnerabilities (WEP, open networks)
- Detects rogue access points
- Generates security reports

### Quiz 3: Advanced Networking

1. **What is D-Bus used for in network management?**
   - A) Data transmission
   - B) Inter-process communication
   - C) Packet routing
   - **Answer**: B

2. **Which file contains active network connections?**
   - A) `/proc/net/tcp`
   - B) `/proc/net/connections`
   - C) `/proc/net/sockets`
   - **Answer**: A

3. **What does `ip neigh` show?**
   - A) Network neighbors (ARP table)
   - B) Nearby routers
   - C) Interface neighbors
   - **Answer**: A

### Challenge 3: Real-time Network Monitor

Build a comprehensive monitor that:

- Tracks bandwidth usage per interface
- Monitors connection states
- Detects network anomalies
- Provides alerting capabilities
- Exports data for analysis

## 🔬 Advanced Topics

### 1. D-Bus Integration for Real-time Events

```kotlin
// Pseudo-code for D-Bus integration
class NetworkEventListener {
    fun listenToNetworkManager(): Flow<NetworkEvent> = flow {
        // Connect to D-Bus system bus
        // Subscribe to NetworkManager signals
        // Emit events as they occur
    }
}
```

### 2. Netlink Socket Programming

```kotlin
// Direct kernel communication via netlink
class NetlinkMonitor {
    fun routeUpdates(): Flow<RouteEvent> = flow {
        // Create netlink socket
        // Listen for RTNETLINK messages
        // Parse and emit route changes
    }
}
```

### 3. eBPF Integration for Packet Analysis

```kotlin
// eBPF-based packet monitoring
class PacketAnalyzer {
    fun attachToInterface(interface: String): Flow<PacketInfo> = flow {
        // Attach eBPF program to interface
        // Collect packet statistics
        // Emit analysis results
    }
}
```

## 🏁 Lesson Summary

You've built a comprehensive network device management system that bridges the gap between low-level kernel interfaces and high-level application logic. This lesson has equipped you with:

- **Deep understanding** of Linux network architecture and interface management
- **Practical skills** in using system tools programmatically
- **Reactive programming patterns** for real-time network monitoring
- **Performance optimization** techniques for high-frequency data
- **Error handling strategies** for robust network applications

**Next**: Lesson 6 will explore Audio I/O and Bluetooth management, building on these networking concepts to handle multimedia device interfaces and wireless audio protocols.
