# 📘 Lesson 3 – Kotlin Coroutines + IO Primer

## 🎯 Learning Objectives

By the end of this lesson, you will:

- **Deeply understand** *coroutine* mechanics, including *suspension*, *dispatchers*, and *context switching*, and their impact on system-level I/O performance.
- **Master** *Kotlin Flows* for reactive, high-performance streaming of system metrics and hardware events, akin to a live news ticker for your computer’s hardware.
- **Build** a sophisticated CLI-based *system monitor* that tracks CPU, memory, disk, and network usage concurrently, like a dashboard in a race car.
- **Implement** advanced *error handling*, *structured concurrency*, and *cancellation* strategies to create robust system programs that don’t crash under pressure.
- **Explore** coroutine debugging, performance profiling, and optimization techniques for low-latency I/O, ensuring your code runs as smoothly as a well-tuned engine.
- **Apply** these concepts to handle complex I/O patterns, such as multiplexing device inputs and aggregating system stats, like a conductor managing a symphony of hardware signals.

## 🔗 Building on Previous Lessons

- **Lesson 1**: You explored the *system-hardware interface*, learning how software communicates with hardware through the *operating system (OS)*, using tools like `lsusb` (lists USB devices) and `dmesg` (displays kernel messages) to inspect devices in `/dev`, `/proc`, and `/sys` *filesystems*.
- **Lesson 2**: You mastered *file descriptors* (handles to open resources), the *Unix philosophy* of “everything is a file,” and I/O patterns (*blocking*, *non-blocking*, and *multiplexing* with `select()`/`poll()`).

**Lesson 3** elevates these skills by introducing **Kotlin Coroutines** and **Flows** to manage *asynchronous* and *reactive* I/O operations. Think of coroutines as agile waiters in a busy restaurant, efficiently juggling multiple orders (I/O tasks) without hogging tables (threads), and Flows as a live news feed, delivering real-time updates from hardware.

## 🧠 Core Concepts

### 1. Deep Dive into Coroutines: Mechanics and System Programming

**Definition**: A *coroutine* is a lightweight, user-space concurrency construct in Kotlin that allows *asynchronous* execution of code, suspending without blocking the underlying thread. In system programming, coroutines are ideal for I/O tasks (e.g., reading `/proc/stat` for CPU stats or `/dev/input/event*` for keyboard events), which often involve waiting for hardware or kernel responses.

**Analogy**: Think of coroutines as jugglers in a circus. Each juggler (coroutine) can pause mid-act (suspend) to let another juggler perform, all sharing a single stage (thread) without tripping over each other, unlike heavy machinery (threads) that takes up space and resources.

#### How Coroutines Work

- **Suspension Points**: Places in code where a coroutine pauses, saving its state in a *continuation* (a snapshot of the coroutine’s execution state, including local variables and the next instruction). It’s like a bookmark in a book, letting you pick up exactly where you left off.
- **Dispatchers**: Components that decide which thread executes a coroutine. They’re like traffic controllers directing tasks:
  - *Dispatchers.IO*: For I/O-bound tasks (e.g., file reads, network requests), using a shared thread pool optimized for I/O.
  - *Dispatchers.Default*: For CPU-bound tasks (e.g., data parsing), using a thread pool sized to the number of CPU cores.
  - *Dispatchers.Main*: For UI updates (not used in CLI apps).
- **Context Switching**: The process of switching between coroutines within the same thread, managed by Kotlin’s runtime, not the OS. It’s like a chef quickly switching between cooking tasks on a single stove, avoiding the overhead of firing up new stoves (threads).

**Coroutines vs. Threads for I/O**:

- **Threads**: Block during I/O (e.g., waiting for `/dev/input` to return data), like a waiter standing idle at a table until the food is ready. Each thread consumes ~1MB of stack memory.
- **Coroutines**: Suspend during I/O, freeing the thread for other tasks, like a waiter taking new orders while waiting for the kitchen. Coroutines use ~1KB of memory per instance.

**Example**: Reading `/proc/stat` with coroutines vs. threads

```kotlin
import kotlinx.coroutines.*
import java.io.File

// Thread-based (inefficient, like a waiter idling)
fun threadBasedRead() {
    Thread {
        while (true) {
            val stats = File("/proc/stat").readText()
            println("CPU: ${stats.lines().first()}")
            Thread.sleep(1000) // Blocks thread, wasting resources
        }
    }.start()
}

// Coroutine-based (efficient, like a waiter multitasking)
suspend fun coroutineBasedRead() = withContext(Dispatchers.IO) {
    while (isActive) { // Checks if coroutine is cancelled
        val stats = File("/proc/stat").readText()
        println("CPU: ${stats.lines().first()}")
        delay(1000) // Suspends, freeing thread
    }
}

fun main() = runBlocking {
    launch { coroutineBasedRead() }
    delay(3000) // Let it run for 3 seconds
}
```

**Terminology**:

- *runBlocking*: A coroutine builder that blocks the calling thread until all coroutines inside complete, used for bridging synchronous and asynchronous code.
- *withContext*: Changes the coroutine’s context (e.g., dispatcher) for a block of code, ensuring I/O runs on `Dispatchers.IO`.
- *delay*: A suspending function that pauses a coroutine for a specified time without blocking the thread.
- *isActive*: A property checking if a coroutine is still running (not cancelled).

### 2. Structured Concurrency: Managing Coroutine Lifecycles

**Definition**: *Structured Concurrency* is a paradigm ensuring all coroutines are tied to a scope, guaranteeing they complete or cancel when the scope ends, preventing *leaks* (coroutines running indefinitely). It’s like a manager ensuring all workers clock out when the shift ends.

**Analogy**: Imagine a film director (scope) managing actors (coroutines). If the director calls “cut,” all actors stop, ensuring no one’s left performing on set (leaking resources). If an actor messes up (throws an exception), the director can handle it without halting the entire production.

**Key Features**:

- **Scope Lifecycle**: Child coroutines are tied to their parent scope (e.g., `coroutineScope`, `supervisorScope`). When the scope cancels, all children cancel.
- **Exception Propagation**: In `coroutineScope`, an exception in one child cancels all siblings. In `supervisorScope`, children fail independently.

**Example**: Structured concurrency with cancellation

```kotlin
import kotlinx.coroutines.*

fun main() = runBlocking {
    try {
        coroutineScope {
            launch {
                repeat(5) {
                    println("Task 1: $it")
                    delay(500)
                }
            }
            launch {
                delay(1000)
                throw Exception("Task 2 failed")
            }
        }
    } catch (e: Exception) {
        println("Caught: ${e.message}")
    }
}
```

**Supervisor Scope Example**:

```kotlin
supervisorScope {
    launch { throw Exception("Task 1 fails") }
    launch { println("Task 2 still runs") }
}
```

**Terminology**:

- *coroutineScope*: A scope ensuring all child coroutines complete or cancel together, propagating exceptions.
- *supervisorScope*: A scope allowing child coroutines to fail independently without cancelling siblings.
- *Job*: An object representing a coroutine’s lifecycle, allowing cancellation or status checks.
- *CancellationException*: An exception thrown when a coroutine is cancelled, used for cleanup.

### 3. Kotlin Flows: Reactive Streams for System Monitoring

**Definition**: A *Flow* is a reactive stream in Kotlin that emits values asynchronously over time, ideal for real-time system monitoring (e.g., CPU usage, network traffic). Unlike a single value, a Flow is like a river, continuously delivering data to collectors.

**Analogy**: Think of a Flow as a live sports commentary feed, broadcasting game updates (system metrics) as they happen. Collectors (listeners) tune in to process these updates, using operators like `map` or `filter` to focus on specific plays (data transformations).

**Flow Types**:

- **Cold Flows**: Created with `flow {}`, they start emitting only when collected, like a podcast downloaded on demand.
- **Hot Flows**: `StateFlow` or `SharedFlow` emit even without collectors, like a live radio broadcast.

**Key Operators**:

- *emit*: Sends a value to collectors.
- *collect*: Receives values from a Flow.
- *map*: Transforms emitted values.
- *filter*: Selects values meeting a condition.
- *combine*: Merges multiple Flows, emitting when any updates.
- *merge*: Combines Flows, emitting values in order of arrival.
- *catch*: Handles exceptions in a Flow.

**Example**: CPU usage Flow

```kotlin
import kotlinx.coroutines.flow.*
import java.io.File

fun cpuUsageFlow(): Flow<Double> = flow {
    var prevIdle = 0L
    var prevTotal = 0L
    while (true) {
        val stats = File("/proc/stat").readLines().first()
        val times = stats.split(" ").drop(1).mapNotNull { it.toLongOrNull() }
        val idle = times[3]
        val total = times.sum()
        val usage = if (prevTotal > 0) {
            (1.0 - (idle - prevIdle).toDouble() / (total - prevTotal)) * 100
        } else 0.0
        emit(usage)
        prevIdle = idle
        prevTotal = total
        delay(1000)
    }
}.flowOn(Dispatchers.IO)

fun main() = runBlocking {
    cpuUsageFlow()
        .catch { emit(0.0) } // Handle errors gracefully
        .collect { println("CPU Usage: %.2f%%".format(it)) }
}
```

**Terminology**:

- *flowOn*: Specifies the dispatcher for upstream Flow operations, leaving downstream (e.g., `collect`) on the current context.
- *backpressure*: The buildup of unprocessed data when a producer (Flow) emits faster than a consumer (collector) can handle.
- *buffer*: Stores excess values to handle backpressure.
- *conflate*: Drops intermediate values, keeping the latest, to manage backpressure.
- *debounce*: Emits only after a pause in events, reducing rapid emissions.

### 4. Advanced I/O Patterns with Coroutines

#### Multiplexing with Flows

*Multiplexing* combines multiple I/O streams (e.g., `/dev/input/event*`, `/proc/net/dev`) into a single stream, like a DJ mixing multiple tracks into one performance. Use `combine` for synchronized updates or `merge` for interleaved events.

**Example**: Merging input device events

```kotlin
import kotlinx.coroutines.flow.*
import java.io.FileInputStream
import java.nio.ByteBuffer

data class InputEvent(val device: String, val type: Int, val code: Int, val value: Int)

fun inputEventFlow(device: String): Flow<InputEvent> = flow {
    FileInputStream(File(device)).use { stream ->
        val buffer = ByteArray(24) // input_event struct size
        while (true) {
            val bytesRead = stream.read(buffer)
            if (bytesRead == 24) {
                val event = buffer.toInputEvent()
                emit(event.copy(device = device))
            }
            delay(10) // Prevent CPU overload
        }
    }
}.flowOn(Dispatchers.IO)

fun ByteArray.toInputEvent(): InputEvent {
    val buffer = ByteBuffer.wrap(this)
    buffer.position(16) // Skip timestamp
    return InputEvent("", buffer.short.toInt(), buffer.short.toInt(), buffer.int)
}

fun main() = runBlocking {
    val devices = listOf("/dev/input/event0", "/dev/input/event1")
        .filter { File(it).canRead() }
    val flows = devices.map { inputEventFlow(it) }
    merge(*flows.toTypedArray()).take(10).collect { event ->
        println("${event.device}: Type=${event.type}, Code=${event.code}, Value=${event.value}")
    }
}
```

#### Backpressure Handling

For high-frequency events (e.g., mouse movements), backpressure can overwhelm collectors. Use operators like:

- `buffer(100)`: Stores up to 100 events, like a dam holding water.
- `conflate()`: Keeps only the latest event, like a news ticker showing the most recent headline.
- `debounce(100)`: Waits for a 100ms pause, like a bouncer letting in guests only after a quiet moment.

**Example**: Debouncing mouse events

```kotlin
inputEventFlow("/dev/input/event0")
    .debounce(100)
    .collect { println("Mouse event: $it") }
```

### 5. Performance and Debugging Coroutines

#### Performance Considerations

- **Minimize Suspensions**: Each suspension has overhead (~1µs). Batch I/O operations (e.g., read 8KB at once) to reduce system calls.
- **Optimal Buffer Sizes**: Use `BufferedInputStream` with sizes like 8KB to match filesystem block sizes, like choosing the right bucket size for pouring water.
- **Dispatcher Selection**: Use `Dispatchers.IO` for I/O, `Dispatchers.Default` for parsing, to avoid clogging the wrong pipeline.

#### Debugging Coroutines

- **CoroutineName**: Tag coroutines for clarity, like labeling boxes in a warehouse:

  ```kotlin
  launch(CoroutineName("cpu-monitor")) { /* ... */ }
  ```

- **Debug Mode**: Enable with `-Dkotlinx.coroutines.debug` to log coroutine creation and completion, like a flight recorder for debugging.
- **Exception Handler**: Use `CoroutineExceptionHandler` to catch unhandled exceptions:

  ```kotlin
  val handler = CoroutineExceptionHandler { _, e ->
      println("Coroutine error: ${e.message}")
  }
  launch(handler) { /* ... */ }
  ```

**Terminology**:

- *CoroutineExceptionHandler*: A context element that catches unhandled exceptions in coroutines.
- *system call*: A request from a program to the kernel for services like reading files or accessing devices.
- *buffer*: A temporary memory area to hold data during I/O, reducing system calls.

---

## 🛠️ Project: Advanced Real-Time System Monitor

Build a **CLI-based system monitor** that tracks **CPU** (per core), **memory**, **disk I/O**, **network usage**, and **input events** in real-time, with advanced features like moving averages, anomaly detection, and JSON logging. Think of it as a mission control dashboard for your computer’s hardware.

### Requirements

- **Sources**:
  - CPU: `/proc/stat` (per-core usage).
  - Memory: `/proc/meminfo` (free, used, swap).
  - Disk: `/proc/diskstats` (read/write rates).
  - Network: `/proc/net/dev` (bytes sent/received).
  - Input: `/dev/input/event*` (keyboard/mouse events).
- **Features**:
  - Display metrics in a formatted table, updated every second.
  - Use Flows for reactive updates and coroutines for concurrency.
  - Calculate 10-sample moving averages for each metric.
  - Log anomalies (e.g., CPU > 80%, memory < 10%) to `anomalies.log`.
  - Export stats to `stats.json` using `kotlinx.serialization`.
  - Handle errors (e.g., permission denied) gracefully.
  - Dynamically detect new devices (e.g., USB drives) via `/proc/partitions`.
- **Bonus**:
  - Filter input events to show only key presses or significant mouse movements.
  - Add a configuration file to set thresholds and intervals.

### Sample Output

```
System Monitor (Press Ctrl+C to quit)
----------------------------------------
| Metric         | Value       | Avg (10s) | Updated At |
----------------------------------------
| CPU Core 0     | 12.3%       | 15.7%     | 12:00:01   |
| CPU Core 1     | 8.5%        | 10.2%     | 12:00:01   |
| Memory Free    | 2.5 GB      | 2.6 GB    | 12:00:01   |
| Disk I/O       | 1.2 MB/s    | 1.0 MB/s  | 12:00:01   |
| Network TX/RX  | 500/300 KB  | 450/280 KB| 12:00:01   |
| Input Events   | Key: Enter  | 5 events  | 12:00:01   |
----------------------------------------
Anomaly: CPU Core 0 > 80% at 12:00:00
```

### Complete Implementation

```kotlin
#!/usr/bin/env kotlin

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.*
import java.time.LocalTime
import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.*
import kotlinx.serialization.json.*

@Serializable
data class MetricSample(
    val timestamp: String,
    val cpu: Map<String, Double>,
    val memoryFree: Long,
    val diskIo: Long,
    val networkTx: Long,
    val networkRx: Long,
    val inputEvents: Int
)

data class InputEvent(val device: String, val type: Int, val code: Int, val value: Int)

class SystemMonitor {
    private val anomalyLog = File("anomalies.log")
    private val statsLog = File("stats.json")
    private val movingAverages = ConcurrentHashMap<String, MutableList<Double>>()
    private val windowSize = 10
    private val inputEventCount = ConcurrentHashMap<String, AtomicLong>()
    private val devices = ConcurrentHashMap.newKeySet<String>()

    init {
        anomalyLog.delete()
        statsLog.delete()
        // Initialize input devices
        File("/dev/input").listFiles()
            ?.filter { it.name.startsWith("event") && it.canRead() }
            ?.forEach { devices.add(it.absolutePath) }
    }

    fun cpuUsageFlow(): Flow<Map<String, Double>> = flow {
        val prevStats = mutableMapOf<String, Pair<Long, Long>>()
        while (true) {
            val lines = File("/proc/stat").readLines()
            val cpuStats = lines.filter { it.startsWith("cpu") }
                .associate { line ->
                    val parts = line.split("\\s+".toRegex())
                    val name = parts[0]
                    val times = parts.drop(1).mapNotNull { it.toLongOrNull() }
                    val idle = times[3]
                    val total = times.sum()
                    name to (idle to total)
                }
            val usage = cpuStats.mapValues { (name, current) ->
                val (idle, total) = current
                val (prevIdle, prevTotal) = prevStats[name] ?: (0L to 0L)
                if (prevTotal > 0) {
                    (1.0 - (idle - prevIdle).toDouble() / (total - prevTotal)) * 100
                } else 0.0
            }
            emit(usage)
            prevStats.putAll(cpuStats)
            delay(1000)
        }
    }.flowOn(Dispatchers.IO)

    fun memoryFreeFlow(): Flow<Long> = flow {
        while (true) {
            val meminfo = File("/proc/meminfo").readLines()
            val free = meminfo.find { it.startsWith("MemFree:") }
                ?.split("\\s+".toRegex())?.get(1)?.toLongOrNull() ?: 0L
            emit(free * 1024)
            delay(1000)
        }
    }.flowOn(Dispatchers.IO)

    fun diskIoFlow(): Flow<Long> = flow {
        var prevIo = 0L
        while (true) {
            val diskstats = File("/proc/diskstats").readLines()
            val io = diskstats.sumOf { line ->
                line.split("\\s+".toRegex()).getOrNull(9)?.toLongOrNull() ?: 0L
            }
            val ioRate = if (prevIo > 0) (io - prevIo) * 512 else 0L
            emit(ioRate)
            prevIo = io
            delay(1000)
        }
    }.flowOn(Dispatchers.IO)

    fun networkFlow(): Flow<Pair<Long, Long>> = flow {
        var prevTx = 0L
        var prevRx = 0L
        while (true) {
            val netdev = File("/proc/net/dev").readLines()
            val tx = netdev.sumOf { it.split("\\s+".toRegex()).getOrNull(9)?.toLongOrNull() ?: 0L }
            val rx = netdev.sumOf { it.split("\\s+".toRegex()).getOrNull(1)?.toLongOrNull() ?: 0L }
            val txRate = if (prevTx > 0) tx - prevTx else 0L
            val rxRate = if (prevRx > 0) rx - prevRx else 0L
            emit(txRate to rxRate)
            prevTx = tx
            prevRx = rx
            delay(1000)
        }
    }.flowOn(Dispatchers.IO)

    fun inputEventFlow(device: String): Flow<InputEvent> = flow {
        FileInputStream(File(device)).use { stream ->
            val buffer = ByteArray(24)
            while (true) {
                val bytesRead = stream.read(buffer)
                if (bytesRead == 24) {
                    val event = buffer.toInputEvent()
                    inputEventCount.computeIfAbsent(device) { AtomicLong(0) }.incrementAndGet()
                    emit(event.copy(device = device))
                }
                delay(10)
            }
        }
    }.flowOn(Dispatchers.IO)

    private fun ByteArray.toInputEvent(): InputEvent {
        val buffer = java.nio.ByteBuffer.wrap(this)
        buffer.position(16)
        return InputEvent("", buffer.short.toInt(), buffer.short.toInt(), buffer.int)
    }

    private fun updateMovingAverage(metric: String, value: Double) {
        val values = movingAverages.computeIfAbsent(metric) { mutableListOf() }
        values.add(value)
        if (values.size > windowSize) values.removeAt(0)
    }

    private fun getMovingAverage(metric: String): Double {
        return movingAverages[metric]?.average() ?: 0.0
    }

    private fun logAnomaly(message: String) {
        FileWriter(anomalyLog, true).use {
            it.write("${LocalTime.now()}: $message\n")
        }
    }

    private fun logStats(sample: MetricSample) {
        FileWriter(statsLog, true).use {
            it.write(Json.encodeToString(sample) + "\n")
        }
    }

    suspend fun run() = coroutineScope {
        println("System Monitor (Press Ctrl+C to quit)")
        val cpuFlow = cpuUsageFlow().catch { emit(emptyMap()) }
        val memFlow = memoryFreeFlow().catch { emit(0L) }
        val diskFlow = diskIoFlow().catch { emit(0L) }
        val netFlow = networkFlow().catch { emit(0L to 0L) }
        val inputFlows = devices.map { inputEventFlow(it).debounce(100) }
        val inputEventFlow = merge(*inputFlows.toTypedArray()).map { it to inputEventCount.values.sumOf { it.get() } }

        launch {
            combine(cpuFlow, memFlow, diskFlow, netFlow, inputEventFlow) { cpu, mem, disk, net, input ->
                val (tx, rx) = net
                val (lastInput, eventCount) = input
                val time = LocalTime.now().toString().substring(0, 8)
                val sample = MetricSample(time, cpu, mem, disk, tx, rx, eventCount.toInt())

                // Update moving averages and check anomalies
                cpu.forEach { (core, usage) ->
                    updateMovingAverage("cpu_$core", usage)
                    if (usage > 80) logAnomaly("CPU $core > 80%: $usage%")
                }
                updateMovingAverage("memory", mem.toDouble() / 1e9)
                if (mem < 1e9) logAnomaly("Memory Free < 1GB: ${mem / 1e6} MB")
                updateMovingAverage("disk", disk.toDouble() / 1e6)
                updateMovingAverage("net_tx", tx.toDouble() / 1e3)
                updateMovingAverage("net_rx", rx.toDouble() / 1e3)

                // Log to JSON
                logStats(sample)

                // Render table
                buildString {
                    appendLine("\u001Bc")
                    appendLine("System Monitor (Press Ctrl+C to quit)")
                    appendLine("----------------------------------------")
                    appendLine("| Metric         | Value       | Avg (10s) | Updated At |")
                    appendLine("----------------------------------------")
                    cpu.forEach { (core, usage) ->
                        appendLine("| $core         | %.1f%%      | %.1f%%    | $time      |".format(usage, getMovingAverage("cpu_$core")))
                    }
                    appendLine("| Memory Free    | %.1f GB     | %.1f GB   | $time      |".format(mem / 1e9, getMovingAverage("memory")))
                    appendLine("| Disk I/O       | %.1f MB/s   | %.1f MB/s | $time      |".format(disk / 1e6, getMovingAverage("disk")))
                    appendLine("| Network TX/RX  | %.1f/%.1f KB| %.1f/%.1f KB | $time   |".format(tx / 1e3, rx / 1e3, getMovingAverage("net_tx"), getMovingAverage("net_rx")))
                    appendLine("| Input Events   | ${lastInput.code}   | $eventCount events| $time      |")
                    appendLine("----------------------------------------")
                }
            }.collect { println(it) }
        }

        try {
            awaitCancellation()
        } catch (e: CancellationException) {
            println("\nMonitoring stopped.")
        }
    }
}

fun main() = runBlocking {
    try {
        SystemMonitor().run()
    } catch (e: Exception) {
        println("Error: ${e.message}")
    }
}
```

---

## 📝 Quizzes and Challenges

### Quiz 1: Coroutine Mechanics

1. **What is a continuation in a coroutine?**
   - A) A thread’s memory allocation
   - B) A snapshot of the coroutine’s state and resumption point
   - C) A system call wrapper
   - **Answer**: B
2. **Why does `Dispatchers.IO` use a shared thread pool?**
   - A) To limit CPU usage
   - B) To optimize for I/O-bound tasks with many threads
   - C) To prevent context switching
   - **Answer**: B
3. **What happens if a coroutine in a `coroutineScope` throws an exception?**
   - A) Only the failing coroutine stops
   - B) The scope and all child coroutines cancel
   - C) The exception is ignored
   - **Answer**: B

### Challenge 1: Dynamic Device Detection

- **Task**: Extend the monitor to detect new block devices by polling `/proc/partitions` every 5 seconds. Launch new disk I/O Flows for added devices and stop Flows for removed devices.
- **Hint**: Use a Flow to monitor `/proc/partitions` and a `ConcurrentHashMap` to track active Flows.

### Quiz 2: Flows and Reactive Programming

1. **What’s the difference between a cold and hot Flow?**
   - A) Cold Flows emit on demand; hot Flows emit continuously
   - B) Cold Flows are synchronous; hot Flows are asynchronous
   - C) Cold Flows are faster
   - **Answer**: A
2. **How does `merge` differ from `combine` in Flows?**
   - A) Merge emits in order of arrival; combine emits synchronized updates
   - B) Merge buffers values; combine does not
   - C) Merge is for single Flows; combine is for multiple
   - **Answer**: A
3. **What does `debounce(100)` do?**
   - A) Buffers 100 values
   - B) Emits after a 100ms pause
   - C) Limits to 100 emissions
   - **Answer**: B

### Challenge 2: Adaptive Flow Throttling

- **Task**: Create a custom Flow operator that throttles CPU usage emissions to once every 2 seconds for changes < 2%, but emits immediately for changes > 10%. Log significant changes to a separate file.
- **Hint**: Use `transform` with a state variable to track the last emitted value and time.

### Quiz 3: Advanced Concurrency

1. **When should you use `supervisorScope`?**
   - A) To ensure all coroutines fail together
   - B) To allow child coroutines to fail independently
   - C) To block the calling thread
   - **Answer**: B
2. **How do you enable coroutine debugging?**
   - A) Use `CoroutineName`
   - B) Set `-Dkotlinx.coroutines.debug`
   - C) Wrap in `runBlocking`
   - **Answer**: B
3. **What does `awaitCancellation()` do?**
   - A) Cancels the scope immediately
   - B) Suspends until the scope is cancelled
   - C) Throws a CancellationException
   - **Answer**: B

### Challenge 3: Input Event Filtering

- **Task**: Enhance the input event Flow to filter for specific key presses (e.g., Enter, Space) and significant mouse movements (>50 pixels). Display these alongside system stats, using `conflate` to handle high-frequency events.
- **Hint**: Parse `type` and `code` fields in `input_event` structs and use `filter` and `conflate`.

### Challenge 4: Performance Optimization

- **Task**: Profile the monitor with `strace -c` to count system calls and `measureTimeMillis` to measure latency. Optimize by adjusting buffer sizes (e.g., 8KB for `BufferedInputStream`) and Flow operators (e.g., `buffer`, `conflate`). Compare before/after performance.
- **Hint**: Focus on reducing `read()` calls and optimizing Flow emissions.

---

## 🔍 Advanced Topics

### 1. Coroutine Context Inheritance

Coroutines inherit their parent’s context (e.g., dispatcher, exception handler) but can override specific elements. It’s like a child inheriting family traits but choosing their own career path.

**Example**:

```kotlin
val handler = CoroutineExceptionHandler { _, e -> println("Error: $e") }
val scope = CoroutineScope(Dispatchers.Default + handler)
scope.launch(Dispatchers.IO) { // Overrides dispatcher
    File("/proc/stat").readText()
}
```

### 2. Flow Optimization for High-Frequency Data

For high-frequency device events, optimize with:

- `buffer(100)`: Like a warehouse storing goods before shipping.
- `sample(100)`: Emits every 100ms, like a photographer taking snapshots at intervals.
- `distinctUntilChanged()`: Skips duplicate values, like a news editor filtering out repeated stories.

**Example**:

```kotlin
inputEventFlow("/dev/input/event0")
    .buffer(100)
    .sample(100)
    .distinctUntilChanged()
    .collect { println("Unique event: $it") }
```

### 3. Native I/O Integration

For low-level control, use Kotlin Native to call `select()` or `poll()` directly, interfacing with the kernel like a mechanic tweaking an engine.

**Example**:

```kotlin
external fun select(nfds: Int, readfds: Any?, writefds: Any?, exceptfds: Any?, timeout: Any?): Int

fun monitorDevices(devices: List<String>) = runBlocking {
    val fds = devices.map { FileInputStream(File(it)).fd }
    // Use native select() (requires JNI/Kotlin Native)
}
```

### 4. Robust Resource Cleanup

Ensure file descriptors are closed using `use` or explicit `close()` in `finally` blocks, like locking the door when leaving a room.

**Example**:

```kotlin
suspend fun readDevice(device: String) = withContext(Dispatchers.IO) {
    FileInputStream(File(device)).use { stream ->
        val buffer = ByteArray(24)
        while (isActive) {
            val bytesRead = stream.read(buffer)
            if (bytesRead > 0) println("Read $bytesRead bytes")
        }
    }
}
```

---

## 🎓 Summary

This lesson provided a comprehensive exploration of **Kotlin Coroutines** and **Flows** for system programming, using analogies like jugglers, news feeds, and mission control dashboards to make concepts relatable. You built an advanced system monitor that handles multiple hardware streams concurrently, with real-time analytics, anomaly detection, and JSON logging. These skills prepare you for reactive file watching (Lesson 4) and network device management (Lesson 5).

**Key Takeaways**:

- Coroutines are lightweight jugglers, managing I/O without blocking threads.
- Flows are live news feeds, delivering reactive hardware updates.
- Structured concurrency ensures resources are managed like a disciplined film crew.
- Advanced Flow operators handle complex data streams like a DJ mixing tracks.
- Performance optimization and debugging keep your code running like a well-tuned engine.
