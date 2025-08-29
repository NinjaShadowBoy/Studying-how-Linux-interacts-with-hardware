# 📘 Lesson 2 – File Descriptors & I/O Streams

## 🎯 Learning Objectives
By the end of this lesson, you will:

- Understand file descriptors as the kernel's interface to hardware and files
- Master the "everything is a file" philosophy and its practical implications
- Build applications that directly read from device files without high-level libraries
- Handle blocking vs non-blocking I/O patterns
- Implement efficient I/O multiplexing using select() and poll()
- Debug I/O operations using system call tracing
- Optimize performance through understanding I/O buffering and syscall overhead

## 🔗 Building on Lesson 1
In Lesson 1, you explored how hardware appears as files in /dev/ and how the kernel exposes system information through /proc/ and /sys/. This lesson dives deeper into how programs communicate with these files using file descriptors, the kernel's mechanism for tracking open files, devices, and communication channels. Every read(), write(), and close() operation in your programs relies on file descriptors.

## 🧠 Core Concepts

### File Descriptors: The Kernel's Resource Handles
A file descriptor (fd) is an integer that represents an open resource in the kernel, such as a file, device, or socket. It acts as a handle that your program uses to interact with these resources.

| Program fd | Kernel File Table | Actual Resource |
|------------|-------------------|-----------------|
| 0 | stdin entry | Terminal/keyboard |
| 1 | stdout entry | Terminal/screen |
| 2 | stderr entry | Terminal/screen |
| 3 | open file | /home/user/data.txt |
| 4 | device file | /dev/input/mouse0 |
| 5 | network socket | TCP connection |

**Key insights:**
- **Process-specific**: File descriptor 3 in one program is distinct from fd 3 in another
- **Kernel-managed**: The kernel maps the integer to the actual resource
- **Unified interface**: Files, devices, sockets, and pipes all use read(), write(), and close()

### The "Everything is a File" Philosophy
Unix systems treat diverse resources as files, providing a consistent interface for interaction:

```kotlin
// Common operations work across different resource types:
val regularFile = File("/home/user/document.txt")
val deviceFile = File("/dev/input/event0")       // Keyboard/mouse events
val procFile = File("/proc/cpuinfo")             // CPU information
val sysFile = File("/sys/class/thermal/thermal_zone0/temp")  // Temperature

regularFile.readText()    // Read from disk
deviceFile.readBytes()    // Read from hardware
procFile.readText()       // Read from kernel
sysFile.readText()        // Read from hardware sensors
```

**Examples of file-like resources:**
- Input devices: `/dev/input/event*` for raw keyboard/mouse events
- Audio devices: `/dev/snd/*` for sound card communication
- Storage devices: `/dev/sd*` for direct disk access
- Network sockets: Used for network communication
- Pipes and FIFOs: Facilitate interprocess communication

### File Descriptor Lifecycle
Understanding the lifecycle of a file descriptor is essential for managing resources and avoiding leaks:

```kotlin
// 1. OPEN: Request a file descriptor
val fd = openFile("/dev/input/event0", O_RDONLY)
// Kernel: Creates file table entry, returns integer handle

// 2. USE: Perform I/O operations
val buffer = ByteArray(1024)
val bytesRead = read(fd, buffer, buffer.size)
// Kernel: Uses fd to perform I/O

// 3. CLOSE: Release the file descriptor
close(fd)
// Kernel: Cleans up file table entry, releases resources
```

**Resource management considerations:**
- **Limits**: Each process has a file descriptor limit (typically 1024–4096)
- **Kernel memory**: Each open fd consumes kernel resources
- **Hardware locks**: Device files may hold exclusive locks, requiring careful management

### System Call Deep Dive
File operations translate to system calls, which involve:

```kotlin
// High-level Kotlin code:
val file = File("/dev/input/event0")
val data = file.readBytes()

// Corresponding system calls:
// 1. openat(AT_FDCWD, "/dev/input/event0", O_RDONLY) = 3
// 2. read(3, buffer, 4096) = 24  // Reads 24 bytes
// 3. close(3) = 0
```

**System call overhead includes:**
- **Context switching**: Moving between user and kernel mode
- **Parameter validation**: Checking permissions and buffer validity
- **Hardware interaction**: Communicating with devices
- **Buffering**: Caching data to reduce hardware access

**Performance implications:**
- **Small reads**: High overhead due to frequent system calls
- **Large buffered reads**: Fewer system calls, better performance
- **Non-blocking I/O**: Avoids waiting when data is unavailable

## Blocking vs Non-Blocking I/O

### Blocking I/O
Blocking I/O waits for data, halting program execution until:
- Data is available
- End of file is reached
- An error occurs

```kotlin
// Blocks until data is available
val data = inputStream.read(buffer)
```

**Use cases:**
- Sequential programs processing files
- Batch processing of large datasets
- Single-threaded applications

### Non-Blocking I/O
Non-blocking I/O returns immediately, even if no data is available:

```kotlin
// Set file descriptor to non-blocking
val flags = fcntl(fd, F_GETFL)
fcntl(fd, F_SETFL, flags | O_NONBLOCK)

val result = read(fd, buffer, size)
// Returns immediately with:
// - Data if available
// - -1 with errno=EAGAIN if no data
// - -1 with other errno for errors
```

**Use cases:**
- Real-time applications (e.g., games, audio processing)
- Interactive programs (e.g., GUI, terminal apps)
- I/O multiplexing for multiple devices

## I/O Multiplexing: Managing Multiple Streams

### The Problem
Sequential blocking reads are inefficient for multiple sources:

```kotlin
while (true) {
    val keyboardData = keyboardStream.read()  // Blocks
    val mouseData = mouseStream.read()        // Blocks
    val networkData = networkStream.read()    // Blocks
}
// Blocks on keyboard, delaying mouse/network checks
```

### The Solution: select() and poll()
The select() system call monitors multiple file descriptors:

```c
// C example using select()
fd_set readfds;
FD_ZERO(&readfds);
FD_SET(keyboard_fd, &readfds);
FD_SET(mouse_fd, &readfds);
FD_SET(network_fd, &readfds);

int ready = select(max_fd + 1, &readfds, NULL, NULL, NULL);
if (ready > 0) {
    if (FD_ISSET(keyboard_fd, &readfds)) {
        // Handle keyboard input
    }
    if (FD_ISSET(mouse_fd, &readfds)) {
        // Handle mouse input
    }
    if (FD_ISSET(network_fd, &readfds)) {
        // Handle network data
    }
}
```

**Modern alternatives:**
- **epoll()** (Linux): Efficient for many file descriptors
- **kqueue()** (BSD/macOS): Similar to epoll()
- **Coroutines**: High-level abstraction for multiplexing

## Device File Formats and Protocols

### Input Events (/dev/input/event*)
Input devices use a specific structure:

```c
struct input_event {
    struct timeval time;  // Event timestamp
    __u16 type;          // Event type (key, mouse, etc.)
    __u16 code;          // Key/button code
    __s32 value;         // Value (pressed/released, movement)
};
```

### Network Interfaces (/proc/net/dev)
Network statistics are available in a tabular format:

```
Inter-|   Receive                                                |  Transmit
 face |bytes    packets errs drop fifo frame compressed multicast|bytes    packets errs drop fifo colls carrier compressed
    lo:   43200     528    0    0    0     0          0         0    43200     528    0    0    0     0       0          0
  eth0: 1234567   10000    0    0    0     0          0         0   567890    8000    0    0    0     0       0          0
```

### Block Devices
Raw disk access reads sectors directly:

```kotlin
val sectorSize = 512
val buffer = ByteArray(sectorSize)
val bytesRead = deviceFile.inputStream().read(buffer)
// buffer contains raw disk data
```

## Buffering and Performance

### Kernel Buffering
The kernel may buffer writes for efficiency:

```kotlin
file.write(data)
// Kernel: Buffers data, writes asynchronously
```

### Application Buffering
Buffering reduces system calls:

```kotlin
// Without buffering: many system calls
for (i in 0..10000) {
    outputStream.write(byteArrayOf(i.toByte()))
}

// With buffering: fewer system calls
val bufferedStream = BufferedOutputStream(outputStream)
for (i in 0..10000) {
    bufferedStream.write(byteArrayOf(i.toByte()))
}
bufferedStream.flush()
```

### Memory-Mapped Files
Map files into memory for direct access:

```kotlin
val channel = FileInputStream(file).channel
val buffer = channel.map(FileChannel.MapMode.READ_ONLY, 0, file.length())
val firstByte = buffer.get(0)
```

## 🛠️ Complete CLI Application

Here's the complete Advanced I/O Stream Manager CLI application:

```kotlin
#!/usr/bin/env kotlin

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
```

## 🔧 Debugging I/O Operations

### Using strace to trace system calls:
```bash
# Trace all system calls
strace -e trace=openat,read,write,close ./your_program

# Trace specific file operations
strace -e trace=file ./your_program

# Show timing information
strace -T -e trace=read,write ./your_program
```

### Common debugging patterns:
- **EAGAIN/EWOULDBLOCK**: No data available for non-blocking read
- **EINTR**: System call interrupted by signal
- **EBADF**: Invalid file descriptor
- **EPIPE**: Write to broken pipe

## 🎯 Key Takeaways

1. **File descriptors are the fundamental interface** between programs and system resources
2. **Everything is a file** philosophy provides unified access to diverse resources
3. **Blocking vs non-blocking I/O** affects program responsiveness and resource usage
4. **I/O multiplexing** enables efficient handling of multiple streams
5. **Buffering strategies** significantly impact performance and system call overhead
6. **Device files** provide direct hardware access through standard file operations
7. **Memory-mapped I/O** can dramatically improve performance for large files
8. **Proper resource management** prevents file descriptor leaks and system issues

## 🏋️ Practical Exercises

### Exercise 1: File Descriptor Limits
Write a program that:
- Opens files until hitting the file descriptor limit
- Monitors `/proc/self/limits` to track current limits
- Demonstrates proper cleanup to avoid resource leaks

```kotlin
fun testFileDescriptorLimits() {
    val openFiles = mutableListOf<FileInputStream>()
    var count = 0
    
    try {
        while (true) {
            val tempFile = File.createTempFile("fd_test", ".tmp")
            val stream = FileInputStream(tempFile)
            openFiles.add(stream)
            count++
            
            if (count % 100 == 0) {
                println("Opened $count file descriptors")
            }
        }
    } catch (e: Exception) {
        println("Hit limit at $count file descriptors: ${e.message}")
    } finally {
        openFiles.forEach { it.close() }
        println("Cleaned up $count file descriptors")
    }
}
```

### Exercise 2: Raw Input Device Processing
Create a program that:
- Reads from `/dev/input/event0` (keyboard)
- Parses input events in real-time
- Filters for specific key combinations
- Logs timing information

```kotlin
fun processRawInput() {
    val inputDevice = "/dev/input/event0"
    val file = File(inputDevice)
    
    if (!file.exists() || !file.canRead()) {
        println("Cannot access $inputDevice (run as root or check permissions)")
        return
    }
    
    FileInputStream(file).use { stream ->
        val buffer = ByteArray(24) // Size of input_event struct
        
        while (true) {
            val bytesRead = stream.read(buffer)
            if (bytesRead == 24) {
                val event = InputEvent.fromByteArray(buffer)
                if (event != null && event.type == InputEvent.EV_KEY) {
                    println("Key event: ${event.getDescription()}")
                }
            }
        }
    }
}
```

### Exercise 3: System Resource Monitor
Build a real-time system monitor that:
- Reads from multiple `/proc` and `/sys` files
- Uses coroutines for concurrent monitoring
- Displays trends and alerts

```kotlin
suspend fun systemResourceMonitor() {
    val sources = mapOf(
        "CPU" to "/proc/loadavg",
        "Memory" to "/proc/meminfo",
        "Temperature" to "/sys/class/thermal/thermal_zone0/temp",
        "Network" to "/proc/net/dev"
    )
    
    val jobs = sources.map { (name, path) ->
        launch {
            while (isActive) {
                try {
                    val data = File(path).readText()
                    processSystemData(name, data)
                    delay(1000)
                } catch (e: Exception) {
                    println("Error reading $name: ${e.message}")
                }
            }
        }
    }
    
    jobs.joinAll()
}

fun processSystemData(source: String, data: String) {
    when (source) {
        "CPU" -> {
            val loadAvg = data.split(" ")[0].toDoubleOrNull()
            if (loadAvg != null && loadAvg > 2.0) {
                println("⚠️  High CPU load: $loadAvg")
            }
        }
        "Temperature" -> {
            val temp = data.trim().toIntOrNull()?.div(1000)
            if (temp != null && temp > 70) {
                println("🔥 High temperature: ${temp}°C")
            }
        }
        // Add more processing as needed
    }
}
```

## 🔍 Advanced Topics

### Memory-Mapped I/O Performance
Memory-mapped files can provide significant performance benefits:

```kotlin
fun compareFileAccessMethods(file: File) {
    val data = ByteArray(1024)
    
    // Traditional I/O
    val traditionalTime = measureTimeMillis {
        FileInputStream(file).use { stream ->
            while (stream.read(data) != -1) {
                // Process data
            }
        }
    }
    
    // Memory-mapped I/O
    val mmapTime = measureTimeMillis {
        FileInputStream(file).channel.use { channel ->
            val buffer = channel.map(FileChannel.MapMode.READ_ONLY, 0, file.length())
            while (buffer.hasRemaining()) {
                buffer.get(data, 0, minOf(data.size, buffer.remaining()))
                // Process data
            }
        }
    }
    
    println("Traditional I/O: ${traditionalTime}ms")
    println("Memory-mapped I/O: ${mmapTime}ms")
    println("Speedup: ${traditionalTime.toDouble() / mmapTime}x")
}
```

### Asynchronous I/O with NIO
Java NIO provides non-blocking I/O capabilities:

```kotlin
fun demonstrateNIO() {
    val selector = Selector.open()
    val channel = FileChannel.open(Paths.get("/dev/random"), StandardOpenOption.READ)
    
    // Configure non-blocking mode would require special setup for file channels
    // This is more applicable to SocketChannels
    
    val buffer = ByteBuffer.allocate(1024)
    
    try {
        while (true) {
            val bytesRead = channel.read(buffer)
            if (bytesRead > 0) {
                buffer.flip()
                println("Read $bytesRead bytes of random data")
                buffer.clear()
            }
            
            // In a real implementation, you'd use selector.select() here
            Thread.sleep(100)
        }
    } finally {
        channel.close()
        selector.close()
    }
}
```

### Custom Device Protocols
When working with specialized hardware:

```kotlin
class SerialDeviceReader(private val devicePath: String) {
    private val device = File(devicePath)
    
    fun readSensorData(): SensorReading? {
        if (!device.exists()) return null
        
        return try {
            FileInputStream(device).use { stream ->
                val buffer = ByteArray(32) // Device-specific packet size
                val bytesRead = stream.read(buffer)
                
                if (bytesRead >= 8) { // Minimum packet size
                    parseSensorPacket(buffer, bytesRead)
                } else null
            }
        } catch (e: Exception) {
            null
        }
    }
    
    private fun parseSensorPacket(data: ByteArray, size: Int): SensorReading {
        // Device-specific parsing logic
        val buffer = ByteBuffer.wrap(data)
        return SensorReading(
            timestamp = System.currentTimeMillis(),
            temperature = buffer.getFloat(0),
            humidity = buffer.getFloat(4),
            pressure = if (size >= 12) buffer.getFloat(8) else 0.0f
        )
    }
}

data class SensorReading(
    val timestamp: Long,
    val temperature: Float,
    val humidity: Float,
    val pressure: Float
)
```

## 🛡️ Error Handling and Recovery

### Robust Stream Management
```kotlin
class RobustStreamManager {
    private val streams = mutableMapOf<String, FileInputStream>()
    private val retryDelays = mapOf(
        "EACCES" to 5000L,   // Permission denied
        "ENOENT" to 1000L,   // File not found
        "EAGAIN" to 100L     // Resource temporarily unavailable
    )
    
    suspend fun openStreamWithRetry(path: String, maxRetries: Int = 3): Boolean {
        repeat(maxRetries) { attempt ->
            try {
                val stream = FileInputStream(path)
                streams[path] = stream
                return true
            } catch (e: Exception) {
                val errorType = classifyError(e)
                val delay = retryDelays[errorType] ?: 1000L
                
                println("Attempt ${attempt + 1} failed for $path: ${e.message}")
                if (attempt < maxRetries - 1) {
                    println("Retrying in ${delay}ms...")
                    delay(delay)
                }
            }
        }
        return false
    }
    
    private fun classifyError(e: Exception): String {
        return when {
            e.message?.contains("Permission denied") == true -> "EACCES"
            e.message?.contains("No such file") == true -> "ENOENT"
            e.message?.contains("Resource temporarily unavailable") == true -> "EAGAIN"
            else -> "OTHER"
        }
    }
}
```

### Graceful Degradation
```kotlin
fun createResilientMonitor(preferredPaths: List<String>, fallbackPaths: List<String>) {
    val workingPaths = preferredPaths.filter { File(it).canRead() }
    
    if (workingPaths.isEmpty()) {
        println("Preferred paths unavailable, trying fallbacks...")
        val fallbackWorkingPaths = fallbackPaths.filter { File(it).canRead() }
        
        if (fallbackWorkingPaths.isEmpty()) {
            println("No viable monitoring paths available")
            return
        }
        
        println("Using fallback paths: $fallbackWorkingPaths")
        // Continue with fallback monitoring
    }
}
```

## 📊 Performance Optimization

### Batch Operations
```kotlin
fun optimizedBatchRead(paths: List<String>, batchSize: Int = 10) {
    paths.chunked(batchSize).forEach { batch ->
        val results = batch.map { path ->
            async {
                try {
                    File(path).readBytes()
                } catch (e: Exception) {
                    null
                }
            }
        }
        
        runBlocking {
            results.awaitAll().filterNotNull().forEach { data ->
                processData(data)
            }
        }
    }
}
```

### Buffer Size Optimization
```kotlin
fun findOptimalBufferSize(file: File): Int {
    val testSizes = listOf(512, 1024, 2048, 4096, 8192, 16384)
    var bestSize = 1024
    var bestTime = Long.MAX_VALUE
    
    testSizes.forEach { size ->
        val time = measureTimeMillis {
            FileInputStream(file).use { stream ->
                val buffer = ByteArray(size)
                while (stream.read(buffer) != -1) {
                    // Read all data
                }
            }
        }
        
        if (time < bestTime) {
            bestTime = time
            bestSize = size
        }
    }
    
    return bestSize
}
```

## 🎓 Next Steps

In **Lesson 3**, we'll explore:
- **Process Management**: Creating, monitoring, and controlling processes
- **Inter-Process Communication**: Pipes, signals, and shared memory
- **Process Hierarchies**: Parent-child relationships and process groups
- **Resource Limits**: Memory, CPU, and file descriptor constraints
- **Process Scheduling**: Understanding kernel scheduling and priorities

### Preparation for Lesson 3
1. Review process creation with `ProcessBuilder`
2. Understand the relationship between processes and file descriptors
3. Familiarize yourself with `/proc/[pid]/` directory structure
4. Practice with command-line tools like `ps`, `top`, and `pstree`

### Additional Resources
- **Linux Programming Interface** by Michael Kerrisk
- **Advanced Programming in the UNIX Environment** by Stevens & Rago
- **man pages**: `man 2 open`, `man 2 read`, `man 2 select`
- **Kernel documentation**: `/usr/src/linux/Documentation/`

## 🏆 Summary

This lesson covered the fundamental concepts of file descriptors and I/O streams in Unix-like systems. You've learned how the kernel manages resources through file descriptors, explored different I/O patterns and their performance implications, and built practical tools for monitoring and interacting with system resources.

Key skills developed:
- Understanding file descriptor lifecycle and management
- Implementing efficient I/O patterns
- Working with device files and system information
- Building robust error handling and recovery mechanisms
- Optimizing I/O performance through proper buffering and memory mapping

These concepts form the foundation for process management, network programming, and system administration tasks you'll encounter in advanced system programming.