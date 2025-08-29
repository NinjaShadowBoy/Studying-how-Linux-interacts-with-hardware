import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.*
import java.nio.file.*
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

/**
 * Advanced File System Management and Analysis System
 *
 * Features:
 * - File system discovery and analysis
 * - Disk usage calculation with parallel processing
 * - Mount point monitoring and management
 * - Real-time file system statistics
 * - Storage health monitoring
 * - Advanced du/df functionality
 * - File system performance analysis
 */

@Serializable
data class FileSystemInfo(
    val device: String,
    val mountPoint: String,
    val type: String,
    val options: List<String>,
    val totalSpace: Long,
    val freeSpace: Long,
    val usedSpace: Long,
    val availableSpace: Long,
    val usagePercentage: Double,
    val inodeTotal: Long = 0,
    val inodeFree: Long = 0,
    val inodeUsagePercentage: Double = 0.0,
    val isReadOnly: Boolean = false,
    val supportsJournal: Boolean = false
)

@Serializable
data class DirectoryStats(
    val path: String,
    val totalSize: Long,
    val fileCount: Long,
    val directoryCount: Long,
    val largestFile: String,
    val largestFileSize: Long,
    val averageFileSize: Double,
    val depth: Int,
    val lastModified: String,
    val permissions: String = ""
)

@Serializable
data class DiskUsageEntry(
    val path: String,
    val size: Long,
    val isDirectory: Boolean,
    val percentage: Double,
    val depth: Int
)

@Serializable
data class FileSystemStats(
    val timestamp: String,
    val device: String,
    val readOperations: Long,
    val writeOperations: Long,
    val readBytes: Long,
    val writeBytes: Long,
    val ioTime: Long,
    val weightedIoTime: Long,
    val readsPerSecond: Double = 0.0,
    val writesPerSecond: Double = 0.0,
    val throughputMBps: Double = 0.0
)

enum class FileSystemType(val typeName: String, val features: List<String>) {
    EXT4("ext4", listOf("journaling", "extents", "large_files", "resize")),
    EXT3("ext3", listOf("journaling", "backward_compatible")),
    EXT2("ext2", listOf("simple", "stable")),
    BTRFS("btrfs", listOf("cow", "snapshots", "compression", "raid")),
    XFS("xfs", listOf("high_performance", "large_files", "parallel_io")),
    ZFS("zfs", listOf("cow", "compression", "deduplication", "raid")),
    NTFS("ntfs", listOf("compression", "encryption", "large_files")),
    FAT32("fat32", listOf("universal_compatibility", "simple")),
    TMPFS("tmpfs", listOf("memory_based", "volatile")),
    ISO9660("iso9660", listOf("read_only", "cd_dvd")),
    UNKNOWN("unknown", emptyList());

    companion object {
        @OptIn(ExperimentalStdlibApi::class)
        fun fromString(type: String): FileSystemType {
            return entries.find { it.typeName.equals(type, ignoreCase = true) } ?: UNKNOWN
        }
    }
}

class FileSystemManager {
    private val mountedFileSystems = ConcurrentHashMap<String, FileSystemInfo>()
    private val diskStats = ConcurrentHashMap<String, FileSystemStats>()
    private val previousStats = ConcurrentHashMap<String, FileSystemStats>()

    /**
     * Execute system commands safely
     */
    suspend fun executeCommand(command: String): String = withContext(Dispatchers.IO) {
        try {
            val process = ProcessBuilder(*command.split(" ").toTypedArray())
                .redirectErrorStream(true)
                .start()

            val result = process.inputStream.bufferedReader().readText()
            process.waitFor()
            result.trim()
        } catch (e: Exception) {
            ""
        }
    }

    /**
     * Discover all mounted file systems
     */
    suspend fun discoverFileSystems(): List<FileSystemInfo> = withContext(Dispatchers.IO) {
        val fileSystems = mutableListOf<FileSystemInfo>()

        try {
            // Parse /proc/mounts for mounted file systems
            val mounts = File("/proc/mounts").readLines()

            mounts.forEach { line ->
                val parts = line.split(" ")
                if (parts.size >= 6) {
                    val device = parts[0]
                    val mountPoint = parts[1]
                    val type = parts[2]
                    val options = parts[3].split(",")

                    // Skip virtual file systems for main listing
                    if (!isVirtualFileSystem(device)) {
                        val fsInfo = buildFileSystemInfo(device, mountPoint, type, options)
                        fileSystems.add(fsInfo)
                        mountedFileSystems[mountPoint] = fsInfo
                    }
                }
            }

            // Add information from df command for space usage
            val dfOutput = executeCommand("df -B1")
            updateSpaceUsage(fileSystems, dfOutput)

        } catch (e: Exception) {
            println("Error discovering file systems: ${e.message}")
        }

        fileSystems.sortedBy { it.mountPoint }
    }

    /**
     * Build detailed file system information
     */
    private suspend fun buildFileSystemInfo(
        device: String,
        mountPoint: String,
        type: String,
        options: List<String>
    ): FileSystemInfo = withContext(Dispatchers.IO) {

        val path = Paths.get(mountPoint)
        var totalSpace = 0L
        var freeSpace = 0L
        var usedSpace = 0L
        var availableSpace = 0L

        try {
            val store = Files.getFileStore(path)
            totalSpace = store.totalSpace
            freeSpace = store.unallocatedSpace
            availableSpace = store.usableSpace
            usedSpace = totalSpace - freeSpace
        } catch (e: Exception) {
            // Handle inaccessible mount points
        }

        val usagePercentage = if (totalSpace > 0) {
            (usedSpace.toDouble() / totalSpace) * 100
        } else 0.0

        val isReadOnly = options.contains("ro")
        val supportsJournal = when (FileSystemType.fromString(type)) {
            FileSystemType.EXT4, FileSystemType.EXT3,
            FileSystemType.BTRFS, FileSystemType.XFS -> true
            else -> false
        }

        FileSystemInfo(
            device = device,
            mountPoint = mountPoint,
            type = type,
            options = options,
            totalSpace = totalSpace,
            freeSpace = freeSpace,
            usedSpace = usedSpace,
            availableSpace = availableSpace,
            usagePercentage = usagePercentage,
            isReadOnly = isReadOnly,
            supportsJournal = supportsJournal
        )
    }

    /**
     * Check if a device represents a virtual file system
     */
    private fun isVirtualFileSystem(device: String): Boolean {
        return device.startsWith("proc") ||
                device.startsWith("sysfs") ||
                device.startsWith("devtmpfs") ||
                device.startsWith("tmpfs") ||
                device.startsWith("devpts") ||
                device.startsWith("cgroup") ||
                device.startsWith("configfs") ||
                device.startsWith("securityfs") ||
                device.startsWith("debugfs")
    }

    /**
     * Update space usage information from df output
     */
    private fun updateSpaceUsage(fileSystems: MutableList<FileSystemInfo>, dfOutput: String) {
        val dfLines = dfOutput.lines().drop(1) // Skip header

        dfLines.forEach { line ->
            val parts = line.trim().split("\\s+".toRegex())
            if (parts.size >= 6) {
                val mountPoint = parts[5]
                val fsIndex = fileSystems.indexOfFirst { it.mountPoint == mountPoint }

                if (fsIndex != -1) {
                    val totalSpace = parts[1].toLongOrNull() ?: 0L
                    val usedSpace = parts[2].toLongOrNull() ?: 0L
                    val availableSpace = parts[3].toLongOrNull() ?: 0L
                    val usagePercentage = parts[4].removeSuffix("%").toDoubleOrNull() ?: 0.0

                    val updatedFS = fileSystems[fsIndex].copy(
                        totalSpace = totalSpace,
                        usedSpace = usedSpace,
                        availableSpace = availableSpace,
                        usagePercentage = usagePercentage
                    )
                    fileSystems[fsIndex] = updatedFS
                }
            }
        }
    }

    /**
     * Analyze directory usage with parallel processing
     */
    suspend fun analyzeDirectoryUsage(
        rootPath: String,
        maxDepth: Int = 3,
        minSizeBytes: Long = 1024 * 1024 // 1MB minimum
    ): List<DiskUsageEntry> = withContext(Dispatchers.IO) {

        val results = mutableListOf<DiskUsageEntry>()
        val totalSize = AtomicLong(0)

        // First pass: calculate total size for percentage calculations
        calculateTotalSize(rootPath, totalSize)
        val total = totalSize.get()

        if (total == 0L) return@withContext emptyList()

        // Second pass: collect directory sizes
        val entries = ConcurrentHashMap<String, DiskUsageEntry>()
        collectDirectorySizes(rootPath, 0, maxDepth, total, minSizeBytes, entries)

        entries.values
            .sortedByDescending { it.size }
            .take(100) // Limit results for performance
    }

    /**
     * Calculate total size of a directory tree
     */
    private suspend fun calculateTotalSize(path: String, totalSize: AtomicLong) = withContext(Dispatchers.IO) {
        try {
            Files.walk(Paths.get(path))
                .parallel()
                .filter { Files.isRegularFile(it) }
                .forEach { file ->
                    try {
                        totalSize.addAndGet(Files.size(file))
                    } catch (e: Exception) {
                        // Skip inaccessible files
                    }
                }
        } catch (e: Exception) {
            println("Error calculating total size for $path: ${e.message}")
        }
    }

    /**
     * Collect directory sizes recursively
     */
    private suspend fun collectDirectorySizes(
        path: String,
        currentDepth: Int,
        maxDepth: Int,
        totalSize: Long,
        minSizeBytes: Long,
        results: ConcurrentHashMap<String, DiskUsageEntry>
    ): Unit = withContext(Dispatchers.IO) {

        if (currentDepth > maxDepth) return@withContext

        try {
            val dirPath = Paths.get(path)
            if (!Files.isDirectory(dirPath) || !Files.isReadable(dirPath)) return@withContext

            val dirSize = calculateDirectorySize(path)

            if (dirSize >= minSizeBytes) {
                val percentage = (dirSize.toDouble() / totalSize) * 100

                results[path] = DiskUsageEntry(
                    path = path,
                    size = dirSize,
                    isDirectory = true,
                    percentage = percentage,
                    depth = currentDepth
                )

                // Process subdirectories
                if (currentDepth < maxDepth) {
                    Files.list(dirPath).use { stream ->
                        stream.filter { Files.isDirectory(it) }
                            .forEach { subDir ->
                                launch {
                                    collectDirectorySizes(
                                        subDir.toString(),
                                        currentDepth + 1,
                                        maxDepth,
                                        totalSize,
                                        minSizeBytes,
                                        results
                                    )
                                }
                            }
                    }
                }
            }
        } catch (e: Exception) {
            // Skip directories we can't access
        }
    }

    /**
     * Calculate size of a single directory (non-recursive for immediate children)
     */
    private fun calculateDirectorySize(path: String): Long {
        var size = 0L
        try {
            Files.walk(Paths.get(path))
                .filter { Files.isRegularFile(it) }
                .forEach { file ->
                    try {
                        size += Files.size(file)
                    } catch (e: Exception) {
                        // Skip inaccessible files
                    }
                }
        } catch (e: Exception) {
            // Return 0 for inaccessible directories
        }
        return size
    }

    /**
     * Get detailed directory statistics
     */
    suspend fun getDirectoryStats(path: String): DirectoryStats? = withContext(Dispatchers.IO) {
        try {
            val dirPath = Paths.get(path)
            if (!Files.exists(dirPath) || !Files.isDirectory(dirPath)) return@withContext null

            var totalSize = 0L
            var fileCount = 0L
            var directoryCount = 0L
            var largestFile = ""
            var largestFileSize = 0L
            var maxDepth = 0
            var lastModified = 0L

            Files.walk(dirPath).use { stream ->
                stream.forEach { file ->
                    try {
                        val depth = dirPath.relativize(file).nameCount
                        maxDepth = maxOf(maxDepth, depth)

                        if (Files.isRegularFile(file)) {
                            val size = Files.size(file)
                            totalSize += size
                            fileCount++

                            if (size > largestFileSize) {
                                largestFileSize = size
                                largestFile = file.toString()
                            }

                            val modified = Files.getLastModifiedTime(file).toMillis()
                            lastModified = maxOf(lastModified, modified)
                        } else if (Files.isDirectory(file)) {
                            directoryCount++
                        }
                    } catch (e: Exception) {
                        // Skip inaccessible files
                    }
                }
            }

            val averageFileSize = if (fileCount > 0) totalSize.toDouble() / fileCount else 0.0

            DirectoryStats(
                path = path,
                totalSize = totalSize,
                fileCount = fileCount,
                directoryCount = directoryCount - 1, // Exclude the directory itself
                largestFile = largestFile,
                largestFileSize = largestFileSize,
                averageFileSize = averageFileSize,
                depth = maxDepth,
                lastModified = LocalDateTime.ofEpochSecond(lastModified / 1000, 0, java.time.ZoneOffset.UTC)
                    .format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)
            )
        } catch (e: Exception) {
            println("Error analyzing directory $path: ${e.message}")
            null
        }
    }

    /**
     * Monitor file system I/O statistics
     */
    fun fileSystemStatsFlow(): Flow<FileSystemStats> = flow {
        while (true) {
            try {
                val currentStats = parseFileSystemStats()
                currentStats.forEach { (device, stats) ->
                    val previous = previousStats[device]
                    if (previous != null) {
                        val enhanced = calculateRates(stats, previous)
                        diskStats[device] = enhanced
                        emit(enhanced)
                    }
                    previousStats[device] = stats
                }
            } catch (e: Exception) {
                println("Error monitoring file system stats: ${e.message}")
            }
            delay(1000)
        }
    }.flowOn(Dispatchers.IO)

    /**
     * Parse /proc/diskstats for I/O statistics
     */
    private suspend fun parseFileSystemStats(): Map<String, FileSystemStats> = withContext(Dispatchers.IO) {
        val stats = mutableMapOf<String, FileSystemStats>()

        try {
            File("/proc/diskstats").readLines().forEach { line ->
                val parts = line.trim().split("\\s+".toRegex())
                if (parts.size >= 14) {
                    val device = "/dev/${parts[2]}"

                    stats[device] = FileSystemStats(
                        timestamp = LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME),
                        device = device,
                        readOperations = parts[3].toLongOrNull() ?: 0,
                        writeOperations = parts[7].toLongOrNull() ?: 0,
                        readBytes = (parts[5].toLongOrNull() ?: 0) * 512, // Convert sectors to bytes
                        writeBytes = (parts[9].toLongOrNull() ?: 0) * 512,
                        ioTime = parts[12].toLongOrNull() ?: 0,
                        weightedIoTime = parts[13].toLongOrNull() ?: 0
                    )
                }
            }
        } catch (e: Exception) {
            println("Error parsing disk stats: ${e.message}")
        }

        stats
    }

    /**
     * Calculate I/O rates from current and previous statistics
     */
    private fun calculateRates(current: FileSystemStats, previous: FileSystemStats): FileSystemStats {
        val timeDiff = 1.0 // 1 second interval

        val readOpsPerSec = (current.readOperations - previous.readOperations) / timeDiff
        val writeOpsPerSec = (current.writeOperations - previous.writeOperations) / timeDiff
        val readBytesPerSec = (current.readBytes - previous.readBytes) / timeDiff
        val writeBytesPerSec = (current.writeBytes - previous.writeBytes) / timeDiff
        val throughputMBps = (readBytesPerSec + writeBytesPerSec) / (1024 * 1024)

        return current.copy(
            readsPerSecond = readOpsPerSec,
            writesPerSecond = writeOpsPerSec,
            throughputMBps = throughputMBps
        )
    }

    /**
     * Mount a file system
     */
    suspend fun mountFileSystem(
        device: String,
        mountPoint: String,
        fsType: String = "auto",
        options: List<String> = listOf("defaults")
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            // Ensure mount point exists
            val mountDir = File(mountPoint)
            if (!mountDir.exists()) {
                mountDir.mkdirs()
            }

            val optionsStr = options.joinToString(",")
            val command = "mount -t $fsType -o $optionsStr $device $mountPoint"
            val result = executeCommand("sudo $command")

            if (result.isEmpty() || !result.contains("error", ignoreCase = true)) {
                println("✓ Mounted $device at $mountPoint")

                // Refresh file system list
                discoverFileSystems()
                true
            } else {
                println("✗ Failed to mount $device: $result")
                false
            }
        } catch (e: Exception) {
            println("Error mounting $device: ${e.message}")
            false
        }
    }

    /**
     * Unmount a file system
     */
    suspend fun unmountFileSystem(mountPoint: String, force: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        try {
            val command = if (force) "umount -f $mountPoint" else "umount $mountPoint"
            val result = executeCommand("sudo $command")

            if (result.isEmpty() || !result.contains("error", ignoreCase = true)) {
                println("✓ Unmounted $mountPoint")
                mountedFileSystems.remove(mountPoint)
                true
            } else {
                println("✗ Failed to unmount $mountPoint: $result")
                false
            }
        } catch (e: Exception) {
            println("Error unmounting $mountPoint: ${e.message}")
            false
        }
    }

    /**
     * Format bytes to human readable format
     */
    private fun formatBytes(bytes: Long): String = when {
        bytes >= 1_000_000_000_000 -> "%.1f TB".format(bytes / 1_000_000_000_000.0)
        bytes >= 1_000_000_000 -> "%.1f GB".format(bytes / 1_000_000_000.0)
        bytes >= 1_000_000 -> "%.1f MB".format(bytes / 1_000_000.0)
        bytes >= 1_000 -> "%.1f KB".format(bytes / 1_000.0)
        else -> "$bytes B"
    }

    /**
     * Export file system information to JSON
     */
    suspend fun exportToJson(filename: String) = withContext(Dispatchers.IO) {
        try {
            val data = mapOf(
                "fileSystems" to mountedFileSystems.values.toList(),
                "diskStats" to diskStats.values.toList(),
                "timestamp" to LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)
            )

            File(filename).writeText(Json.encodeToString(data))
            println("File system data exported to $filename")
        } catch (e: Exception) {
            println("Failed to export data: ${e.message}")
        }
    }

    /**
     * Get file system by mount point
     */
    fun getFileSystem(mountPoint: String): FileSystemInfo? = mountedFileSystems[mountPoint]

    /**
     * Get all mounted file systems
     */
    fun getAllFileSystems(): List<FileSystemInfo> = mountedFileSystems.values.toList()

    /**
     * Get disk statistics for a device
     */
    fun getDiskStats(device: String): FileSystemStats? = diskStats[device]
}

/**
 * Advanced disk usage analyzer (enhanced du command)
 */
class DiskUsageAnalyzer(private val fileSystemManager: FileSystemManager) {

    suspend fun analyzeUsage(
        path: String,
        sortBy: SortBy = SortBy.SIZE,
        showHidden: Boolean = false,
        maxResults: Int = 20
    ): List<DiskUsageEntry> = withContext(Dispatchers.IO) {

        println("🔍 Analyzing disk usage for: $path")

        val entries = fileSystemManager.analyzeDirectoryUsage(path, maxDepth = 2)

        val filtered = if (showHidden) entries else entries.filter { !it.path.contains("/.") }

        when (sortBy) {
            SortBy.SIZE -> filtered.sortedByDescending { it.size }
            SortBy.NAME -> filtered.sortedBy { it.path }
            SortBy.PERCENTAGE -> filtered.sortedByDescending { it.percentage }
        }.take(maxResults)
    }

    enum class SortBy { SIZE, NAME, PERCENTAGE }
}

/**
 * File system dashboard application
 */
class FileSystemDashboard {
    private val fileSystemManager = FileSystemManager()
    private val analyzer = DiskUsageAnalyzer(fileSystemManager)
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    suspend fun start() {
        println("💾 File System Management Dashboard")
        println("═══════════════════════════════════")

        // Initial discovery
        fileSystemManager.discoverFileSystems()

        // Start monitoring
        scope.launch {
            fileSystemManager.fileSystemStatsFlow()
                .catch { e -> println("Stats monitoring error: ${e.message}") }
                .collect { /* Stats automatically cached */ }
        }

        // Start dashboard
        runDashboard()
    }

    private suspend fun runDashboard() {
        while (true) {
            displayDashboard()
            delay(3000) // Update every 3 seconds
        }
    }

    private suspend fun displayDashboard() {
        fileSystemManager.executeCommand("clear")
        print("\u001b[2J\u001b[H") // Clear screen


        println("╔════════════════════════════════════════════════════════════════════════════════╗")
        println("║                           File System Dashboard                                ║")
        println("╚════════════════════════════════════════════════════════════════════════════════╝")
        println()

        // File Systems Overview
        println("💾 Mounted File Systems:")
        println("┌─────────────────┬──────────────┬───────────┬─────────────┬─────────────┬────────────┐")
        println("│ Mount Point     │ Device       │ Type      │ Size        │ Used        │ Use%       │")
        println("├─────────────────┼──────────────┼───────────┼─────────────┼─────────────┼────────────┤")

        fileSystemManager.getAllFileSystems().forEach { fs ->
            printf("│ %-15s │ %-12s │ %-9s │ %-11s │ %-11s │ %7.1f%%   │\n",
                fs.mountPoint.take(15),
                fs.device.removePrefix("/dev/").take(12),
                fs.type.take(9),
                formatBytes(fs.totalSpace).take(11),
                formatBytes(fs.usedSpace).take(11),
                fs.usagePercentage
            )
        }
        println("└─────────────────┴──────────────┴───────────┴─────────────┴─────────────┴────────────┘")
        println()

        // Disk I/O Statistics
        println("📊 Disk I/O Performance:")
        println("┌─────────────────┬─────────────┬─────────────┬─────────────┬──────────────┐")
        println("│ Device          │ Reads/sec   │ Writes/sec  │ Throughput  │ I/O Time     │")
        println("├─────────────────┼─────────────┼─────────────┼─────────────┼──────────────┤")

        fileSystemManager.getAllFileSystems().take(5).forEach { fs ->
            val stats = fileSystemManager.getDiskStats(fs.device)
            if (stats != null) {
                printf("│ %-15s │ %9.1f   │ %9.1f   │ %8.1f MB │ %9d ms │\n",
                    fs.device.removePrefix("/dev/").take(15),
                    stats.readsPerSecond,
                    stats.writesPerSecond,
                    stats.throughputMBps,
                    stats.ioTime
                )
            }
        }
        println("└─────────────────┴─────────────┴─────────────┴─────────────┴──────────────┘")
        println()

        // Storage Alerts
        val alerts = generateStorageAlerts()
        if (alerts.isNotEmpty()) {
            println("⚠️  Storage Alerts:")
            alerts.forEach { alert ->
                println("  $alert")
            }
            println()
        }

        println("🎛️  Controls: [M] Mount | [U] Unmount | [A] Analyze Directory | [Q] Quit")
    }

    private fun generateStorageAlerts(): List<String> {
        val alerts = mutableListOf<String>()

        fileSystemManager.getAllFileSystems().forEach { fs ->
            when {
                fs.usagePercentage > 95 -> alerts.add("🔴 ${fs.mountPoint} is ${fs.usagePercentage.toInt()}% full (Critical)")
                fs.usagePercentage > 85 -> alerts.add("🟡 ${fs.mountPoint} is ${fs.usagePercentage.toInt()}% full (Warning)")
                fs.isReadOnly -> alerts.add("📖 ${fs.mountPoint} is mounted read-only")
            }
        }

        return alerts
    }

    private fun printf(format: String, vararg args: Any) {
        print(String.format(format, *args))
    }

    private fun formatBytes(bytes: Long): String = when {
        bytes >= 1_000_000_000_000 -> "%.1f TB".format(bytes / 1_000_000_000_000.0)
        bytes >= 1_000_000_000 -> "%.1f GB".format(bytes / 1_000_000_000.0)
        bytes >= 1_000_000 -> "%.1f MB".format(bytes / 1_000_000.0)
        bytes >= 1_000 -> "%.1f KB".format(bytes / 1_000.0)
        else -> "$bytes B"
    }

    fun stop() {
        scope.cancel()
        println("📴 File system monitoring stopped")
    }
}

/**
 * Main application entry point
 */
fun main() = runBlocking {
    val dashboard = FileSystemDashboard()

    // Handle graceful shutdown
    Runtime.getRuntime().addShutdownHook(Thread {
        dashboard.stop()
    })

    try {
        dashboard.start()
    } catch (e: CancellationException) {
        println("Application cancelled")
    } catch (e: Exception) {
        println("Application error: ${e.message}")
        e.printStackTrace()
    }
}