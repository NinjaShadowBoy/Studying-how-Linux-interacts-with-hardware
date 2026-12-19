# Studying How Linux Interacts with Hardware

My notes and small Kotlin programs from learning how Linux exposes hardware to user-space software: `/proc`, `/sys`, `/dev`, file descriptors, network interfaces, block devices, and file systems.

## Lessons

| # | Topic | Notes | Code |
| --- | --- | --- | --- |
| 1 | System-hardware interface | [lesson_1_complete.md](lessons/lesson_1_complete.md) | [HardwareInspector.kt](src/HardwareInspector.kt) |
| 2 | File descriptors and I/O streams | [lesson2_complete.md](lessons/lesson2_complete.md) | [FileDescriptors.kt](src/FileDescriptors.kt) |
| 3 | Kotlin coroutines and I/O | [lesson_3_complete.md](lessons/lesson_3_complete.md) | [Coroutines.kt](src/Coroutines.kt) |
| 4 | Reactive file watcher | [lesson_4_improved.md](lessons/lesson_4_improved.md) | [FIleWatcher.kt](src/FIleWatcher.kt) |
| 5 | Network device management | [lesson_5_complete.md](lessons/lesson_5_complete.md) | [NetworkDeviceManager.kt](src/NetworkDeviceManager.kt) |
| 6 | Audio I/O and Bluetooth | [lesson_6_complete.md](lessons/lesson_6_complete.md) | - |
| 7 | File systems 101 | [lesson_7_complete.md](lessons/lesson_7_complete.md) | [FileSystemMonitor.kt](src/FileSystemMonitor.kt) |
| 8 | Storage manager | [lesson_8_complete.md](lessons/lesson_8_complete.md) | [StorageManager.kt](src/StorageManager.kt) |

The Markdown notes read fine directly on GitHub.

## Running the code

Run these on Linux (or WSL) since they read Linux-specific paths. A few files need root; the programs print "permission denied" and keep going.

This is a plain IntelliJ IDEA Kotlin module (`LinuxHardware.iml`) without Gradle or Maven. Each file in `src/` has its own `main()`:

1. Open the repo in IntelliJ IDEA with a JDK set.
2. Add `org.jetbrains.kotlinx:kotlinx-coroutines-core` and `org.jetbrains.kotlinx:kotlinx-serialization-json` from Maven (*File > Project Structure > Libraries*) and enable the `kotlinx.serialization` compiler plugin. Every file except `HardwareInspector.kt` uses them.
3. Run any file's `main()`.

`HardwareInspector.kt` has no external dependencies, so you can run it straight with `kotlinc`:

```bash
kotlinc src/HardwareInspector.kt -include-runtime -d inspector.jar
java -jar inspector.jar
```
