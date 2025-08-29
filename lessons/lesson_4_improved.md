# 📘 Lesson 4 – Reactive File Watcher

## 🎯 Learning Objectives
By the end of this lesson, you’ll:

- **Grasp** how the *Linux `inotify` API* powers real-time file system monitoring, like a tireless watchman spotting every flicker of activity in a bustling town square.
- **Harness** *Kotlin Coroutines* and *Flows* to craft responsive, scalable event streams, turning file changes into a live radio broadcast for instant updates.
- **Construct** a CLI-based *file system watcher* that tracks directories like `/etc/` and `/dev/`, logging events and spotting trends, akin to a detective piecing together clues from a crime scene.
- **Master** advanced *error handling*, *structured concurrency*, and *resource cleanup*, ensuring your watcher is as sturdy as a fortress against crashes.
- **Optimize** performance and scalability, tackling high-frequency events like a seasoned air traffic controller managing a busy runway.
- **Apply** these skills to practical tasks, such as spotting config updates or device hot-plugs, like a radar operator scanning for incoming signals.

## 🔗 Building on Past Lessons

- **Lesson 1**: You peeked under the hood of the *system-hardware interface* with tools like `lsusb`, `dmesg`, and `udevadm`, exploring `/dev`, `/proc`, and `/sys`.
- **Lesson 2**: You tamed *file descriptors*—keys to resources—and embraced the *Unix philosophy* that “everything is a file,” mastering I/O styles like *blocking* and *multiplexing*.
- **Lesson 3**: You wielded *Kotlin Coroutines* and *Flows* to juggle asynchronous I/O, building a system monitor that tracks CPU, memory, and more, like a spaceship’s control panel.

**Lesson 4** elevates these foundations by diving into *reactive file system monitoring*. You’ll wield `inotify` and Kotlin’s concurrency tools to respond to live file system events, setting the stage for network device management (Lesson 5) and audio I/O (Lesson 6).

---

## 🧠 Core Concepts

### 1. File System Monitoring and `inotify` Unveiled

**Definition**: *File system monitoring* is the art of keeping an eye on files and directories, catching changes—like creations, edits, or deletions—as they happen. The *Linux `inotify` API* is your trusty tool here, acting like a file descriptor-based spyglass that peers into the kernel’s file system chatter.

**Analogy**: Picture `inotify` as a watchful owl perched atop a tree in a forest (the file system). Every rustle—be it a squirrel (file) scurrying in or a branch (directory) snapping—gets spotted and reported back to you, the forest ranger (your program), in real time.

**How `inotify` Operates**:
- **Setup**: Call `inotify_init()` or `inotify_init1()` to forge an `inotify` instance, yielding a *file descriptor*—your owl’s communication line.
- **Watch Posts**: Use `inotify_add_watch()` to station sentinels (watch descriptors) at specific files or directories, telling them what to watch for (e.g., `IN_MODIFY` for edits, `IN_CREATE` for arrivals).
- **Event Stream**: Read the file descriptor like a news ticker, pulling *inotify events*—each a snapshot of what happened, where, and to what.
- **Event Types**:
  - *IN_CREATE*: A new file or folder pops into existence.
  - *IN_MODIFY*: A file’s contents get a makeover.
  - *IN_DELETE*: Something vanishes from the scene.
  - *IN_MOVED_FROM*/*IN_MOVED_TO*: A file plays musical chairs between directories.

**Key Terms**:
- *`inotify`*: A Linux kernel feature that flags file system shifts, delivering them via a file descriptor.
- *Watch Descriptor*: A unique tag for each monitored spot, like a ranger’s outpost ID, returned by `inotify_add_watch()`.
- *File System Event*: A kernel dispatch detailing a change—think of it as a telegram with who, what, and when.
- *Non-blocking I/O*: Grabbing data from a file descriptor without twiddling your thumbs if nothing’s ready, keeping your owl alert but not stuck.

### 2. Marrying `inotify` with Kotlin Coroutines

**Definition**: By pairing `inotify` with *Kotlin Coroutines*, you turn its event stream into an asynchronous marvel, dodging the sluggishness of blocking reads. We’ll use *Kotlin Native* for raw `inotify` calls or a JVM bridge (like `jna`) for portability.

**Analogy**: Coroutines are like nimble couriers in a medieval castle (your program). They dash off to check the `inotify` watchtower (file descriptor), pause mid-step if no news arrives (suspend), and resume without tying up the castle’s guards (threads).

**Example**: A coroutine-powered watcher using Java’s `WatchService` (a portable `inotify` cousin):
```kotlin
import kotlinx.coroutines.*
import java.nio.file.*

suspend fun watchDirectory(path: String) = withContext(Dispatchers.IO) {
    val watchService = FileSystems.getDefault().newWatchService()
    Paths.get(path).register(
        watchService,
        StandardWatchEventKinds.ENTRY_CREATE,
        StandardWatchEventKinds.ENTRY_MODIFY,
        StandardWatchEventKinds.ENTRY_DELETE
    )
    while (isActive) {
        val key = watchService.take() // Awaits events
        key.pollEvents().forEach { event ->
            println("Spotted: ${event.kind()} on ${event.context()}")
        }
        key.reset() // Ready for the next watch
    }
}

fun main() = runBlocking {
    launch { watchDirectory("/etc") }
    delay(10000) // Scout for 10 seconds
}
```

**Key Terms**:
- *WatchService*: Java’s cross-platform scout for file events, akin to `inotify` but less Linux-specific.
- *Dispatchers.IO*: A coroutine dispatcher for I/O tasks, like assigning couriers to handle heavy lifting outside the main castle.
- *isActive*: A coroutine flag that says, “Keep going unless the king (scope) calls it quits.”

### 3. Reactive Magic with Flows

**Definition**: A *Kotlin Flow* is a reactive stream that dishes out values over time—like `inotify` events—letting you process them as they roll in. It’s your ticket to a dynamic, event-driven pipeline.

**Analogy**: Imagine a Flow as a river carrying messages in bottles (events) from upstream (file system) to downstream listeners (collectors). You can fish out bottles, filter for urgent ones, or tally them up—all without stopping the current.

**Example**: A Flow wrapping `WatchService` events:
```kotlin
import kotlinx.coroutines.flow.*
import java.nio.file.*
import java.time.LocalTime

fun fileWatchFlow(path: String): Flow<String> = flow {
    val watchService = FileSystems.getDefault().newWatchService()
    Paths.get(path).register(
        watchService,
        StandardWatchEventKinds.ENTRY_CREATE,
        StandardWatchEventKinds.ENTRY_MODIFY,
        StandardWatchEventKinds.ENTRY_DELETE
    )
    while (true) {
        val key = watchService.take()
        key.pollEvents().forEach { event ->
            emit("${event.kind()} on ${event.context()} at ${LocalTime.now()}")
        }
        key.reset()
    }
}.flowOn(Dispatchers.IO)

fun main() = runBlocking {
    fileWatchFlow("/etc")
        .catch { emit("Oops: ${it.message}") }
        .collect { println(it) }
}
```

**Key Terms**:
- *Reactive Programming*: Coding that dances to the tune of incoming data, like a bard strumming to the crowd’s cheers.
- *emit*: Tossing a bottle (event) into the Flow’s river for collectors to snag.
- *flowOn*: Setting the river’s course (context), like choosing a swift stream (Dispatchers.IO) for heavy loads.

### 4. Structured Concurrency: Keeping Order in Chaos

**Definition**: *Structured Concurrency* ties coroutines to a scope, ensuring they don’t wander off like lost sheep. For file watching, it guarantees `inotify` resources—like file descriptors—get tidied up when the job’s done.

**Analogy**: Think of it as a ship’s captain (scope) overseeing a crew (coroutines). When the voyage ends, the captain ensures every sailor disembarks and the ship’s gear (resources) is stowed, avoiding ghost ships drifting at sea.

**Example**: Watching multiple directories with structure:
```kotlin
import kotlinx.coroutines.*

suspend fun watchMultipleDirs(paths: List<String>) = coroutineScope {
    paths.forEach { path ->
        launch(CoroutineName("scout-$path")) {
            fileWatchFlow(path).collect { println("$path: $it") }
        }
    }
}

fun main() = runBlocking {
    try {
        watchMultipleDirs(listOf("/etc", "/tmp"))
        awaitCancellation() // Sail until halted
    } catch (e: CancellationException) {
        println("Voyage ended.")
    }
}
```

**Key Terms**:
- *coroutineScope*: A captain’s deck where coroutines muster, ensuring all hands are accounted for.
- *CoroutineName*: A name tag for each sailor, making it easy to spot who’s who in the logbook (debugging).
- *awaitCancellation*: The captain’s order to hold position until the mission’s scrubbed.

### 5. Performance and Scalability: Taming the Storm

**Definition**: High-frequency file events—like a torrent of changes in `/tmp`—demand optimization to keep your watcher from drowning.

**Analogy**: It’s like a postmaster sorting a flood of letters: batch them (buffer), pick the latest (conflate), or skim every few seconds (sample) to keep the mailroom humming.

**Tips**:
- **Buffer Events**: Use `buffer` to stack events like a conveyor belt, processing them in chunks.
- **Conflate**: Drop old news for the latest scoop, perfect for rapid-fire updates.
- **Watch Limits**: `inotify` caps watches (check `/proc/sys/fs/inotify/max_user_watches`). Scout only key posts to stay under the limit.

**Example**: Optimized Flow:
```kotlin
fun optimizedWatchFlow(path: String): Flow<String> = flow {
    val watchService = FileSystems.getDefault().newWatchService()
    Paths.get(path).register(watchService, StandardWatchEventKinds.ENTRY_MODIFY)
    while (true) {
        val key = watchService.take()
        key.pollEvents().forEach { emit("${event.kind()} on ${event.context()}") }
        key.reset()
    }
}.buffer(100).conflate().flowOn(Dispatchers.IO)

fun main() = runBlocking {
    optimizedWatchFlow("/tmp").collect { println(it) }
}
```

**Key Terms**:
- *Backpressure*: When the river (Flow) overflows because collectors can’t keep up—buffering builds a dam to cope.
- *ENOSPC*: The kernel’s “no room at the inn” error when `inotify` watches max out.

---

## 🛠️ Project: Elite File System Watcher

**Mission**: Craft a CLI-based *file system watcher* that monitors `/etc/`, `/dev/`, and `/tmp`, logs events, and crunches analytics—like event rates—while adapting to new directories and shrugging off errors, akin to a starship’s bridge crew tracking cosmic phenomena.

### Must-Haves
- **Core**: Tap `inotify` (via `WatchService` or Native) for event detection.
- **Features**:
  - Track multiple directories with Flows and coroutines.
  - Log events to `file_events.log` with timestamps.
  - Compute event frequency (events/minute) per directory.
  - Spot new directories in `/dev/` dynamically.
  - Handle errors (e.g., permissions, limits) with retries and logs.
  - Export stats to `events.json` with `kotlinx.serialization`.
- **Bonus**:
  - Filter by event type (e.g., `IN_MODIFY`) or file extension (e.g., `.conf`).
  - Load settings from `watcher.conf`.

### Sample Output
```
Starship File Watcher (Ctrl+C to Exit)
----------------------------------------
| Sector    | Event Type   | Target     | Time       | Rate (ev/min) |
----------------------------------------
| /etc      | MODIFY       | hosts      | 14:22:01   | 4.8           |
| /dev      | CREATE       | sdc1       | 14:22:02   | 2.9           |
| /tmp      | DELETE       | junk.txt   | 14:22:03   | 3.5           |
----------------------------------------
Alert: Sector /dev hit watch limit at 14:22:00
```

### Full Code
```kotlin
#!/usr/bin/env kotlin

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.*
import java.nio.file.*
import java.time.LocalTime
import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.*
import kotlinx.serialization.json.*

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
        val scans = sectors.map { sector ->
            scanFlow(sector)
                .catch { emit(FileEvent(LocalTime.now().toString().substring(0, 8), sector, "ERROR", it.message ?: "Unknown", 0.0)) }
        }
        val mergedScan = merge(*scans.toTypedArray())

        launch(handler) {
            mergedScan.collect { event ->
                logStats(event)
                print("\u001Bc") // Clear console
                println("Starship File Watcher (Ctrl+C to Exit)")
                println("----------------------------------------")
                println("| Sector    | Event Type   | Target     | Time       | Rate (ev/min) |")
                println("----------------------------------------")
                sectors.forEach { sector ->
                    if (event.sector == sector) {
                        println("| %-9s | %-12s | %-10s | %-10s | %-13.1f |".format(
                            sector, event.eventType, event.target, event.timestamp, event.rate
                        ))
                    }
                }
                println("----------------------------------------")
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
                    launch { scanFlow(sector).collect { mergedScan.emit(it) } }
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
        FileSystemWatcher(mutableListOf("/etc", "/dev", "/tmp")).launch()
    } catch (e: Exception) {
        println("Critical failure: ${e.message}")
    }
}
```

---

## 📝 Quizzes and Challenges

### Quiz 1: `inotify` Basics
1. **What’s the role of `inotify_add_watch()`?**
   - A) Opens a file descriptor
   - B) Sets up a watch post, returning its ID
   - C) Reads events
   - **Answer**: B
2. **Which event signals a file edit?**
   - A) `IN_CREATE`
   - B) `IN_MODIFY`
   - C) `IN_DELETE`
   - **Answer**: B
3. **What caps `inotify` watches?**
   - A) `/proc/sys/fs/inotify/max_user_watches`
   - B) `/etc/watch_limits`
   - C) CPU speed
   - **Answer**: A

### Challenge 1: Deep Recon
- **Task**: Make the watcher scan subdirectories recursively, adding new ones as they appear.
- **Tip**: Use `Files.walk()` to map the terrain and dynamically register watches.

### Quiz 2: Flows Unleashed
1. **What if a Flow’s collector lags?**
   - A) Flow halts
   - B) Backpressure piles up
   - C) Events vanish
   - **Answer**: B
2. **Which operator tames rapid events?**
   - A) `buffer`
   - B) `debounce`
   - C) `filter`
   - **Answer**: B
3. **What’s `merge`’s trick with multiple Flows?**
   - A) Syncs them
   - B) Blends them as they arrive
   - C) Stacks them
   - **Answer**: B

### Challenge 2: Pattern Hunt
- **Task**: Spot files edited thrice in 10 seconds, flagging them as anomalies in logs and JSON.
- **Tip**: Track timestamps in a `ConcurrentHashMap` and use `transform` to sniff out patterns.

### Quiz 3: Concurrency Mastery
1. **Why structured concurrency?**
   - A) Boosts speed
   - B) Ensures cleanup, no leaks
   - C) Locks threads
   - **Answer**: B
2. **What’s a `CoroutineExceptionHandler` for?**
   - A) Stops coroutines
   - B) Catches scope crashes
   - C) Logs files
   - **Answer**: B
3. **How to catch watch limit woes?**
   - A) Watch for `ENOSPC`
   - B) Check RAM
   - C) Poll CPU
   - **Answer**: A

### Challenge 3: Config Command
- **Task**: Add a `watcher.conf` to set sectors, event types, and extensions. Filter accordingly.
- **Tip**: Parse JSON with `kotlinx.serialization` and tweak the Flow with `filter`.

---

## 🔍 Advanced Frontiers

### 1. `inotify` via Kotlin Native
**Definition**: Use Kotlin Native to tap `inotify` directly, like a blacksmith forging tools from raw iron.
```kotlin
external fun inotify_init1(flags: Int): Int
external fun inotify_add_watch(fd: Int, path: String, mask: Int): Int
external fun read(fd: Int, buffer: ByteArray, len: Int): Int

fun nativeFlow(path: String): Flow<String> = flow {
    val fd = inotify_init1(0)
    val wd = inotify_add_watch(fd, path, IN_MODIFY or IN_CREATE)
    val buffer = ByteArray(4096)
    while (true) {
        val bytes = read(fd, buffer, buffer.size)
        emit("Event decoded: $bytes bytes")
    }
}.flowOn(Dispatchers.IO)
```

### 2. High-Frequency Mastery
**Tools**:
- `conflate()`: Keeps the latest, like a news anchor dropping old bulletins.
- `sample(100)`: Grabs snapshots every 100ms, like a photographer in a storm.
- `buffer(1000)`: Stockpiles events, like a granary for a siege.

---

## 🎓 Wrap-Up

You’ve built a *reactive file system watcher* that’s as sharp as an owl, as lively as a river, and as disciplined as a ship’s crew. With `inotify`, Coroutines, and Flows, you’ve turned file system whispers into actionable intel, ready for the next adventure in Lesson 5.