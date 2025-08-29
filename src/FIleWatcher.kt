import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.*
import kotlinx.serialization.json.*
import java.io.File
import java.io.FileWriter
import java.nio.file.*
import java.time.LocalTime
import java.util.concurrent.ConcurrentHashMap

@Serializable
data class FileEvent(
    val timestamp: String,
    val sector: String,
    val eventType: String,
    val target: String,
    val rate: Double
)

class FileSystemWatcher(private val sectors: MutableList<String>) {
    private val log = File("file_events.log")
    private val stats = File("events.json")
    private val eventCounts = ConcurrentHashMap<String, Long>()
    private val launchTime = System.currentTimeMillis()
    private val handler = CoroutineExceptionHandler { _, e -> logAlert("Distress: ${e.message}") }

    init {
        log.delete(); stats.delete()
        sectors.forEach { eventCounts[it] = 0L }
    }

    fun scanFlow(sector: String): Flow<FileEvent> = flow {
        val watchService = FileSystems.getDefault().newWatchService()
        Paths.get(sector).register(
            watchService,
            StandardWatchEventKinds.ENTRY_CREATE,
            StandardWatchEventKinds.ENTRY_MODIFY,
            StandardWatchEventKinds.ENTRY_DELETE
        )
        var i = 0
        while (true) {
            try {
                val key = watchService.take()
                key.pollEvents().forEach { event ->
                    val target = event.context().toString()
                    val eventType = event.kind().name()
                    val timestamp = LocalTime.now().toString().substring(0, 8)
                    eventCounts.compute(sector) { _, c -> (c ?: 0) + 1 }
                    val minutes = (System.currentTimeMillis() - launchTime) / 1000.0 / 60
                    val rate = if (minutes > 0) eventCounts[sector]!! / minutes else 0.0
                    emit(FileEvent(timestamp, sector, eventType, target, rate))
                }
                key.reset()
            } catch (e: Exception) {
                logAlert("Sector $sector glitch: ${e.message}")
                emit(FileEvent(LocalTime.now().toString().substring(0, 8), sector, "ERROR", "", 0.0))
            } finally {
                println("Event count $sector: ${i++}")
            }
        }
    }.buffer(100).flowOn(Dispatchers.IO)

    private fun logAlert(message: String) {
        FileWriter(log, true).use { it.append("${LocalTime.now()}: $message\n") }
    }

    private fun logStats(event: FileEvent) {
        FileWriter(stats, true).use { it.append(Json.encodeToString(event) + "\n") }
    }

    suspend fun launch() = coroutineScope {
        println("Starship File Watcher (Ctrl+C to Exit)")
//        (0..30000).forEach { print("${Char(it)} ") }
        val scans = sectors.map { sector ->
            scanFlow(sector)
                .catch {
                    emit(
                        FileEvent(
                            LocalTime.now().toString().substring(0, 8),
                            sector,
                            "ERROR",
                            it.message ?: "Unknown",
                            0.0
                        )
                    )
                }
        }.toMutableList()
        var mergedScan = merge(*scans.toTypedArray())

        launch(handler) {
            mergedScan.collect { event ->
//                logStats(event)
                print("\u001Bc") // Clear console
                println("Starship File Watcher (Ctrl+C to Exit)")
                println("┌────────────────────────────────────────────────────────────────────┐")
                println("│ Sector    │ Event Type   │ Target     │ Time       │ Rate (ev/min) │")
                println("├────────────────────────────────────────────────────────────────────┤")
                sectors.forEach { sector ->
                    if (event.sector == sector) {
                        println(
                            "│ %-9s │ %-12s │ %-10s │ %-10s │ %-13.1f │".format(
                                sector, event.eventType, event.target, event.timestamp, event.rate
                            )
                        )
                    }
                }
                println("└────────────────────────────────────────────────────────────────────┘")
            }
        }

        launch(handler) {
            flow {
                while (true) {
                    val newSectors = File("/dev").listFiles()
                        ?.filter { it.isDirectory && !sectors.contains(it.absolutePath) }
                        ?.map { it.absolutePath } ?: emptyList()
                    emit(newSectors)
                    delay(5000)
                }
            }.collect { newSectors ->
                newSectors.forEach { sector ->
                    sectors.add(sector)
                    eventCounts[sector] = 0L
                    val flowNew = scanFlow(sector)
                            .catch {
                                emit(
                                    FileEvent(
                                        LocalTime.now().toString().substring(0, 8),
                                        sector,
                                        "ERROR",
                                        it.message ?: "Unknown",
                                        0.0
                                    )
                                )
                            }
                    scans.add(flowNew)
                    mergedScan = merge(*scans.toTypedArray())
                }
            }
        }

        try {
            awaitCancellation()
        } catch (e: CancellationException) {
            println("\nMission aborted.")
        }
    }
}

fun main() = runBlocking {
    try {
        FileSystemWatcher(mutableListOf("/etc", "/dev")).launch()
    } catch (e: Exception) {
        println("Critical failure: ${e.message}")
    }
}
