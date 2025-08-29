import java.io.*
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlin.system.measureTimeMillis

/**
 * Advanced I/O Stream Manager
 * Demonstrates:
 * - Direct file descriptor management
 * - Blocking vs non-blocking I/O
 * - I/O multiplexing patterns
 * - Performance optimization techniques
 * - Real-time device monitoring
 * - Memory-mapped file access
 */

data class IOEvent(
    val source: String,
    val data: ByteArray,
    val timestamp: Long = System.currentTimeMillis(),
    val size: Int = data.size
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as IOEvent
        return source == other.source && data.contentEquals(other.data)
    }

    override fun hashCode(): Int {
        return source.hashCode() * 31 + data.contentHashCode()
    }
}

data class IOStats(
    val source: String,
    val totalBytes: Long,
    val totalEvents: Long,
    val averageEventSize: Double,
    val eventsPerSecond: Double,
    val lastEventTime: Long
)

/**
 * Input Event Structure for /dev/input/event* devices
 */
data class InputEvent(
    val timeSeconds: Long,
    val timeMicroseconds: Long,
    val type: Int,
    val code: Int,
    val value: Int
) {
    companion object {
        const val EV_KEY = 0x01    // Key press/release events
        const val EV_REL = 0x02    // Relative movement (mouse)
        const val EV_ABS = 0x03    // Absolute position (touchpad)
        const val EV_SYN = 0x00    // Synchronization events

        fun fromByteArray(data: ByteArray): InputEvent? {
            if (data.size < 24) return null  // input_event is 24 bytes
            val buffer = ByteBuffer.wrap(data)
            return InputEvent(
                timeSeconds = buffer.long,
                timeMicroseconds = buffer.long,
                type = buffer.short.toInt(),
                code = buffer.short.toInt(),
                value = buffer.int
            )
        }
    }

    fun getTypeString(): String = when (type) {
        EV_KEY -> "KEY"
        EV_REL -> "REL"
        EV_ABS -> "ABS"
        EV_SYN -> "SYN"
        else -> "UNK"
    }

    fun getDescription(): String = when (type) {
        EV_KEY -> "Key ${if (value == 1) "press" else if (value == 0) "release" else "repeat"}: $code"
        EV_REL -> "Relative movement: axis=$code, delta=$value"
        EV_ABS -> "Absolute position: axis=$code, value=$value"
        EV_SYN -> "Sync event"
        else -> "Unknown event type $type"
    }
}

class IOStreamManager {
    private val activeStreams = ConcurrentHashMap<String, FileInputStream>()
    private val statsMap = ConcurrentHashMap<String, IOStats>()
    private val eventCounts = ConcurrentHashMap<String, AtomicLong>()
    private val byteCounts = ConcurrentHashMap<String, AtomicLong>()
    private val startTime = System.currentTimeMillis()

    fun demonstrateIOPatterns() {
        println("=== I/O Pattern Performance Comparison ===")
        val testFile = File("/tmp/io_test_file")
        val testData = ByteArray(1024 * 1024) { it.toByte() }  // 1MB
        testFile.writeBytes(testData)

        try {
            // Small reads
            val smallReadTime = measureTimeMillis {
                val input = FileInputStream(testFile)
                val buffer = ByteArray(1)
                var totalRead = 0
                while (input.read(buffer) != -1) {
                    totalRead += buffer.size
                }
                input.close()
                println("Small reads (1 byte): ${totalRead} bytes read")
            }

            // Large reads
            val largeReadTime = measureTimeMillis {
                val input = FileInputStream(testFile)
                val buffer = ByteArray(8192)
                var totalRead = 0
                var bytesRead: Int
                while (input.read(buffer).also { bytesRead = it } != -1) {
                    totalRead += bytesRead
                }
                input.close()
                println("Large reads (8KB): ${totalRead} bytes read")
            }

            // Memory-mapped file
            val mmapTime = measureTimeMillis {
                val channel = FileInputStream(testFile).channel
                val buffer = channel.map(FileChannel.MapMode.READ_ONLY, 0, testFile.length())
                var totalRead = 0
                while (buffer.hasRemaining()) {
                    buffer.get()
                    totalRead++
                }
                channel.close()
                println("Memory-mapped: ${totalRead} bytes read")
            }

            // Buffered stream
            val bufferedTime = measureTimeMillis {
                val input = BufferedInputStream(FileInputStream(testFile))
                val buffer = ByteArray(1024)
                var totalRead = 0
                var bytesRead: Int
                while (input.read(buffer).also { bytesRead = it } != -1) {
                    totalRead += bytesRead
                }
                input.close()
                println("Buffered reads (1KB): ${totalRead} bytes read")
            }

            println("\nPerformance Results:")
            println("  Small reads:    ${smallReadTime}ms")
            println("  Large reads:    ${largeReadTime}ms")
            println("  Memory-mapped:  ${mmapTime}ms")
            println("  Buffered:       ${bufferedTime}ms")
            println("  Speedup (small → large): ${smallReadTime.toDouble() / largeReadTime}x")
        } finally {
            testFile.delete()
        }
    }

    fun openStream(path: String): Boolean {
        return try {
            val file = File(path)
            if (!file.exists()) {
                println("Error: File $path does not exist")
                return false
            }
            if (!file.canRead()) {
                println("Error: Cannot read from $path (check permissions)")
                return false
            }
            val stream = FileInputStream(file)
            activeStreams[path] = stream
            eventCounts[path] = AtomicLong(0)
            byteCounts[path] = AtomicLong(0)
            println("✓ Opened stream for $path")
            true
        } catch (e: Exception) {
            println("Error opening $path: ${e.message}")
            false
        }
    }

    fun closeStream(path: String) {
        activeStreams[path]?.let { stream ->
            stream.close()
            activeStreams.remove(path)
            println("✓ Closed stream for $path")
        }
    }

    fun closeAllStreams() {
        activeStreams.forEach { (path, stream) ->
            stream.close()
            println("✓ Closed stream for $path")
        }
        activeStreams.clear()
    }

    fun readFromStream(path: String, bufferSize: Int = 1024): ByteArray? {
        val stream = activeStreams[path] ?: return null
        return try {
            val buffer = ByteArray(bufferSize)
            val bytesRead = stream.read(buffer)
            if (bytesRead > 0) {
                val data = buffer.copyOf(bytesRead)
                updateStats(path, data)
                data
            } else {
                null
            }
        } catch (e: IOException) {
            println("Error reading from $path: ${e.message}")
            null
        }
    }

    fun createStreamFlow(path: String, bufferSize: Int = 1024): Flow<IOEvent> = flow {
        val stream = activeStreams[path] ?: throw IllegalArgumentException("Stream not open: $path")
        while (currentCoroutineContext().isActive) {
            try {
                val buffer = ByteArray(bufferSize)
                val bytesRead = stream.read(buffer)
                if (bytesRead > 0) {
                    val data = buffer.copyOf(bytesRead)
                    updateStats(path, data)
                    emit(IOEvent(path, data))
                } else {
                    delay(10)
                }
            } catch (e: IOException) {
                println("Error reading from $path: ${e.message}")
                break
            }
        }
    }

    suspend fun monitorStreams(paths: List<String>, durationSeconds: Int = 30) {
        println("=== Monitoring ${paths.size} streams for ${durationSeconds}s ===")
        val successfulPaths = paths.filter { openStream(it) }
        if (successfulPaths.isEmpty()) {
            println("No streams could be opened")
            return
        }

        try {
            val streamFlows = successfulPaths.map { path ->
                createStreamFlow(path).map { event -> event.copy(source = path) }
            }
            val mergedFlow = streamFlows.reduce { acc, flow -> merge(acc, flow) }

            withTimeout(durationSeconds * 1000L) {
                mergedFlow.collect { event -> handleIOEvent(event) }
            }
        } catch (e: TimeoutCancellationException) {
            println("Monitoring completed after ${durationSeconds}s")
        } catch (e: Exception) {
            println("Error during monitoring: ${e.message}")
        } finally {
            closeAllStreams()
        }
    }

    private fun handleIOEvent(event: IOEvent) {
        when {
            event.source.startsWith("/dev/input/event") -> handleInputEvent(event)
            event.source.startsWith("/proc/") -> handleProcEvent(event)
            event.source.startsWith("/sys/") -> handleSysEvent(event)
            else -> handleGenericEvent(event)
        }
    }

    private fun handleInputEvent(event: IOEvent) {
        val inputEvent = InputEvent.fromByteArray(event.data)
        if (inputEvent != null) {
            println("[${event.source}] ${inputEvent.getTypeString()}: ${inputEvent.getDescription()}")
        } else {
            println("[${event.source}] Raw data: ${event.data.take(16).joinToString(" ") { "%02x".format(it) }}...")
        }
    }

    private fun handleProcEvent(event: IOEvent) {
        val content = event.data.toString(Charsets.UTF_8)
        println("[${event.source}] Data: ${content.take(100)}${if (content.length > 100) "..." else ""}")
    }

    private fun handleSysEvent(event: IOEvent) {
        val content = event.data.toString(Charsets.UTF_8).trim()
        println("[${event.source}] Value: $content")
    }

    private fun handleGenericEvent(event: IOEvent) {
        println("[${event.source}] Read ${event.size} bytes")
    }

    private fun updateStats(path: String, data: ByteArray) {
        val eventCount = eventCounts[path]?.incrementAndGet() ?: 1
        val byteCount = byteCounts[path]?.addAndGet(data.size.toLong()) ?: data.size.toLong()
        val elapsedSeconds = (System.currentTimeMillis() - startTime) / 1000.0
        val eventsPerSecond = eventCount / elapsedSeconds
        val averageEventSize = byteCount.toDouble() / eventCount

        statsMap[path] = IOStats(
            source = path,
            totalBytes = byteCount,
            totalEvents = eventCount,
            averageEventSize = averageEventSize,
            eventsPerSecond = eventsPerSecond,
            lastEventTime = System.currentTimeMillis()
        )
    }

    fun displayStats() {
        println("\n=== Stream Statistics ===")
        statsMap.forEach { (path, stats) ->
            println("$path:")
            println("  Total Events: ${stats.totalEvents}")
            println("  Total Bytes: ${stats.totalBytes}")
            println("  Average Event Size: ${"%.2f".format(stats.averageEventSize)} bytes")
            println("  Events/Second: ${"%.2f".format(stats.eventsPerSecond)}")
            println("  Last Event: ${java.time.Instant.ofEpochMilli(stats.lastEventTime)}")
            println()
        }
    }

    fun findInputDevices(): List<String> {
        val inputDir = File("/dev/input")
        if (!inputDir.exists()) {
            println("Warning: /dev/input directory not found")
            return emptyList()
        }
        return inputDir.listFiles()
            ?.filter { it.name.startsWith("event") }
            ?.map { it.absolutePath }
            ?.sorted()
            ?: emptyList()
    }

    fun demonstrateNonBlockingIO() {
        println("=== Non-Blocking I/O Demonstration ===")
        println("This simulates non-blocking I/O using coroutines")

        runBlocking {
            val jobs = mutableListOf<Job>()
            repeat(3) { index ->
                val job = launch {
                    val testFile = File("/tmp/test_$index")
                    testFile.writeText("Test data for file $index\n".repeat(100))

                    try {
                        val stream = FileInputStream(testFile)
                        val buffer = ByteArray(64)
                        var totalRead = 0

                        while (isActive) {
                            val bytesRead = stream.read(buffer)
                            if (bytesRead > 0) {
                                totalRead += bytesRead
                                println("Reader $index: Read $bytesRead bytes (total: $totalRead)")
                                delay(100)
                            } else {
                                break
                            }
                        }

                        stream.close()
                        testFile.delete()
                        println("Reader $index: Completed, total read: $totalRead bytes")
                    } catch (e: Exception) {
                        println("Reader $index: Error - ${e.message}")
                    }
                }
                jobs.add(job)
            }

            jobs.joinAll()
            println("All non-blocking readers completed")
        }
    }

    fun analyzeFileDescriptors() {
        println("=== File Descriptor Analysis ===")
        try {
            val pid = ProcessHandle.current().pid()
            val fdDir = File("/proc/$pid/fd")

            if (fdDir.exists()) {
                val fds = fdDir.listFiles()?.sortedBy { it.name.toIntOrNull() ?: 0 }
                println("Open file descriptors for process $pid:")

                fds?.forEach { fd ->
                    try {
                        val target = fd.canonicalPath
                        val fdNum = fd.name
                        val fdType = when {
                            target.contains("/dev/pts/") -> "Terminal"
                            target.contains("/dev/null") -> "Null device"
                            target.contains("/proc/") -> "Proc filesystem"
                            target.contains("/sys/") -> "Sys filesystem"
                            target.contains("/tmp/") -> "Temporary file"
                            target.contains("pipe:") -> "Pipe"
                            target.contains("socket:") -> "Socket"
                            else -> "Regular file"
                        }
                        println("  fd $fdNum: $target ($fdType)")
                    } catch (e: Exception) {
                        println("  fd ${fd.name}: <permission denied>")
                    }
                }
            }

            val limitsFile = File("/proc/$pid/limits")
            if (limitsFile.exists()) {
                val limits = limitsFile.readText()
                val fdLimitLine = limits.lines().find { it.contains("Max open files") }
                if (fdLimitLine != null) {
                    println("\nFile descriptor limits:")
                    println("  $fdLimitLine")
                }
            }
        } catch (e: Exception) {
            println("Error analyzing file descriptors: ${e.message}")
        }
    }
}

class IOStreamCLI(private val manager: IOStreamManager) {

    suspend fun run() {
        println("=== Advanced I/O Stream Manager ===")
        println("Demonstrates file descriptors, I/O patterns, and device interaction")
        println()

        while (true) {
            displayMenu()
            val choice = readLine()?.trim()

            try {
                when (choice) {
                    "1" -> manager.demonstrateIOPatterns()
                    "2" -> manager.demonstrateNonBlockingIO()
                    "3" -> manager.analyzeFileDescriptors()
                    "4" -> monitorInputDevices()
                    "5" -> monitorSystemFiles()
                    "6" -> customStreamMonitoring()
                    "7" -> manager.displayStats()
                    "8" -> {
                        println("Goodbye!")
                        break
                    }
                    else -> println("Invalid choice. Please try again.")
                }
            } catch (e: Exception) {
                println("Error: ${e.message}")
            }

            println("\nPress Enter to continue...")
            readLine()
        }

        manager.closeAllStreams()
    }

    private fun displayMenu() {
        println("\n=== Menu ===")
        println("1. Demonstrate I/O Pattern Performance")
        println("2. Non-Blocking I/O Demonstration")
        println("3. Analyze File Descriptors")
        println("4. Monitor Input Devices")
        println("5. Monitor System Files")
        println("6. Custom Stream Monitoring")
        println("7. Display Statistics")
        println("8. Exit")
        print("Choose an option: ")
    }

    private suspend fun monitorInputDevices() {
        val inputDevices = manager.findInputDevices()
        if (inputDevices.isEmpty()) {
            println("No input devices found in /dev/input/")
            return
        }

        println("Found input devices:")
        inputDevices.forEach { device ->
            println("  $device")
        }

        print("Enter monitoring duration (seconds, default 10): ")
        val duration = readLine()?.toIntOrNull() ?: 10

        println("Starting input device monitoring...")
        println("Move mouse or press keys to generate events")
        manager.monitorStreams(inputDevices, duration)
    }

    private suspend fun monitorSystemFiles() {
        val systemFiles = listOf(
            "/proc/loadavg",
            "/proc/meminfo",
            "/proc/stat",
            "/sys/class/thermal/thermal_zone0/temp"
        ).filter { File(it).exists() }

        if (systemFiles.isEmpty()) {
            println("No system files found to monitor")
            return
        }

        println("Monitoring system files:")
        systemFiles.forEach { file ->
            println("  $file")
        }

        print("Enter monitoring duration (seconds, default 15): ")
        val duration = readLine()?.toIntOrNull() ?: 15

        manager.monitorStreams(systemFiles, duration)
    }

    private suspend fun customStreamMonitoring() {
        println("Enter file paths to monitor (one per line, empty line to finish):")
        val paths = mutableListOf<String>()

        while (true) {
            val path = readLine()?.trim()
            if (path.isNullOrEmpty()) break

            if (File(path).exists()) {
                paths.add(path)
                println("Added: $path")
            } else {
                println("File not found: $path")
            }
        }

        if (paths.isEmpty()) {
            println("No valid paths provided")
            return
        }

        print("Enter monitoring duration (seconds, default 20): ")
        val duration = readLine()?.toIntOrNull() ?: 20

        manager.monitorStreams(paths, duration)
    }
}

// Main execution
suspend fun main() {
    val manager = IOStreamManager()
    val cli = IOStreamCLI(manager)
    cli.run()
}
