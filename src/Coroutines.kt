import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileInputStream
import java.io.FileWriter
import java.time.LocalTime
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.atomics.ExperimentalAtomicApi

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

data class InputEvent1(val device: String, val type: Int, val code: Int, val value: Int)

class SystemMonitor {
    private val anomalyLog = File("anomalies.log")
    private val statsLog = File("stats.json")
    private val movingAverages = ConcurrentHashMap<String, MutableList<Double>>()
    private val windowSize = 10

    @OptIn(ExperimentalAtomicApi::class)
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

    @OptIn(ExperimentalAtomicApi::class)
    fun inputEventFlow(device: String): Flow<InputEvent1> = flow {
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

    private fun ByteArray.toInputEvent(): InputEvent1 {
        val buffer = java.nio.ByteBuffer.wrap(this)
        buffer.position(16)
        return InputEvent1("", buffer.short.toInt(), buffer.short.toInt(), buffer.int)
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

    @OptIn(ExperimentalAtomicApi::class, FlowPreview::class)
    suspend fun run() = coroutineScope {
        println("System Monitor (Press Ctrl+C to quit)")
        val cpuFlow = cpuUsageFlow().catch { emit(emptyMap()) }
        val memFlow = memoryFreeFlow().catch { emit(0L) }
        val diskFlow = diskIoFlow().catch { emit(0L) }
        val netFlow = networkFlow().catch { emit(0L to 0L) }
        val inputFlows = (devices + "null").map { inputEventFlow(it).debounce(100) }
        val inputEventFlow =
            merge(*inputFlows.toTypedArray()).map { it to inputEventCount.values.sumOf(AtomicLong::get) }.catch { emit(InputEvent1("null", 0, 0, 0) to 0L) }

        combine(cpuFlow, memFlow, diskFlow, netFlow, inputEventFlow) { cpu, mem, disk, net, input ->
            val (tx, rx) = net
            val (lastInput, eventCount) = input
            val time = LocalTime.now().toString().substring(0, 8)
            val sample = MetricSample(time, cpu, mem, disk, tx, rx, eventCount.toInt())
            println(sample)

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
//            logStats(sample)

            // Render table
            val table = buildString {
                appendLine("\u001Bc")
                appendLine("System Monitor (Press Ctrl+C to quit)")
                appendLine("----------------------------------------")
                appendLine("| Metric         | Value       | Avg (10s) | Updated At |")
                appendLine("----------------------------------------")
                cpu.forEach { (core, usage) ->
                    appendLine(
                        "| $core         | %.1f%%      | %.1f%%    | $time      |".format(
                            usage,
                            getMovingAverage("cpu_$core")
                        )
                    )
                }
                appendLine(
                    "| Memory Free    | %.1f GB     | %.1f GB   | $time      |".format(
                        mem / 1e9,
                        getMovingAverage("memory")
                    )
                )
                appendLine(
                    "| Disk I/O       | %.1f MB/s   | %.1f MB/s | $time      |".format(
                        disk / 1e6,
                        getMovingAverage("disk")
                    )
                )
                appendLine(
                    "| Network TX/RX  | %.1f/%.1f KB| %.1f/%.1f KB | $time   |".format(
                        tx / 1e3,
                        rx / 1e3,
                        getMovingAverage("net_tx"),
                        getMovingAverage("net_rx")
                    )
                )
                appendLine("| Input Events   | ${lastInput.code}   | $eventCount events| $time      |")
                appendLine("----------------------------------------")
            }
            return@combine table
        }.flowOn(Dispatchers.IO).collect { println(it) }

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
