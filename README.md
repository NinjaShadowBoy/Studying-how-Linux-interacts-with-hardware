# Studying How Linux Interacts with Hardware

My notes and exercises from learning how Linux exposes hardware to programs,
worked through in Kotlin. Each lesson pairs a written explanation with a
runnable program that pokes at the real system: `/proc`, `/sys`, `/dev`, file
descriptors, network interfaces, block devices and file systems.

## Lessons

| # | Topic | Notes | Code |
|---|---|---|---|
| 1 | Intro to the system-hardware interface | [lesson_1_complete.md](lessons/lesson_1_complete.md) | [HardwareInspector.kt](src/HardwareInspector.kt) |
| 2 | File descriptors and I/O streams | [lesson2_complete.md](lessons/lesson2_complete.md) | [FileDescriptors.kt](src/FileDescriptors.kt) |
| 3 | Kotlin coroutines and I/O | [lesson_3_complete.md](lessons/lesson_3_complete.md) | [Coroutines.kt](src/Coroutines.kt) |
| 4 | A reactive file watcher | [lesson_4_improved.md](lessons/lesson_4_improved.md) | [FIleWatcher.kt](src/FIleWatcher.kt) |
| 5 | Network device management | [lesson_5_complete.md](lessons/lesson_5_complete.md) | [NetworkDeviceManager.kt](src/NetworkDeviceManager.kt) |
| 6 | Audio I/O and Bluetooth | [lesson_6_complete.md](lessons/lesson_6_complete.md) | |
| 7 | File systems 101 | [lesson_7_complete.md](lessons/lesson_7_complete.md) | [FileSystemMonitor.kt](src/FileSystemMonitor.kt) |
| 8 | A storage manager | [lesson_8_complete.md](lessons/lesson_8_complete.md) | [StorageManager.kt](src/StorageManager.kt) |

The lessons read fine on GitHub without running anything.

## Running the code

The programs read Linux-specific paths, so run them on Linux (or WSL). A few
files are only readable by root; the programs report "permission denied" for
those and carry on.

There is no Gradle or Maven build: this is a plain IntelliJ IDEA Kotlin module
(`LinuxHardware.iml`), and every file in `src/` has its own `main()`.

1. Clone the repository:

   ```bash
   git clone https://github.com/NinjaShadowBoy/Studying-how-Linux-interacts-with-hardware.git
   ```

2. Open the folder in IntelliJ IDEA with a JDK set as the project SDK.
3. Add two libraries from Maven under *File > Project Structure > Libraries*:
   `org.jetbrains.kotlinx:kotlinx-coroutines-core` and
   `org.jetbrains.kotlinx:kotlinx-serialization-json`. Every program except
   `HardwareInspector.kt` uses them. The files that use `@Serializable` also
   need the kotlinx.serialization compiler plugin enabled in the module's
   Kotlin facet settings.
4. Open a lesson file in `src/` and click the run icon next to its `main()`.

`HardwareInspector.kt` has no dependencies, so you can also run it with just the
Kotlin compiler:

```bash
kotlinc src/HardwareInspector.kt -include-runtime -d inspector.jar
java -jar inspector.jar
```
