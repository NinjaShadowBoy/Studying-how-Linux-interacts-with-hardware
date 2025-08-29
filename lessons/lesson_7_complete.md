# 📘 Lesson 7 – File Systems 101

## 🎯 Learning Objectives

By the end of this lesson, you will:

- **Master** *file system fundamentals*, understanding how data is organized, stored, and retrieved on different storage media, like a librarian managing millions of books with perfect organization.
- **Explore** various *file system types* (Ext4, FAT32, NTFS, Btrfs, ZFS) and their unique characteristics, trade-offs, and optimal use cases, like choosing the right tool for each storage job.
- **Understand** *partitioning concepts*, mount points, and the Linux unified file system hierarchy, learning how multiple storage devices appear as a single cohesive directory tree.
- **Build** sophisticated *disk usage analyzers* that traverse file systems efficiently, calculate space usage, and identify storage bottlenecks, creating your own enhanced version of `du` and `df`.
- **Implement* *file system monitoring* applications that track disk space, detect corruption, and analyze performance metrics in real-time.
- **Apply** advanced concepts like *journaling*, *copy-on-write*, *snapshots*, and *compression* to understand modern file system features and their impact on performance and reliability.

## 🔗 Building on Previous Lessons

- **Lesson 1**: You explored the *system-hardware interface*, learning how storage devices appear in `/dev` and how the kernel manages hardware through drivers.
- **Lesson 2**: You mastered *file descriptors* and I/O operations, understanding how programs read and write data through the kernel's file interface.
- **Lesson 3**: You wielded *Kotlin Coroutines* and *Flows* to build reactive applications that monitor system resources asynchronously.
- **Lesson 4**: You created *reactive file system watchers* using `inotify` to respond to file and directory changes in real-time.
- **Lesson 5**: You built *network device management* systems, understanding how different types of devices are managed and configured.
- **Lesson 6**: You developed *audio I/O systems*, learning about device-specific protocols and data streaming patterns.

**Lesson 7** dives deep into the foundation layer that all previous lessons depend on: the file system. Every file operation, device access, and data storage ultimately relies on file system implementations. You'll understand how your data is actually organized on disk and how to work with multiple file systems efficiently.

## 🧠 Core Concepts

### 1. File System Architecture: The Data Organization Foundation

**Definition**: A *file system* is a structured method for organizing, storing, and retrieving data on storage devices. It provides the logical framework that transforms raw storage blocks into files, directories, and metadata that applications can understand and manipulate.

**Analogy**: Think of a file system as the organizational system in a massive warehouse. Raw storage blocks are like empty shelves, the file system is the cataloging and organization system that knows where everything is stored, and files are the actual products. The file system provides addresses (inodes), inventory management (directory structures), and ensures you can quickly find what you need.

**Core File System Components**:

```
File System Architecture
┌─────────────────────────────────────────────────────────────┐
│                    User Applications                        │
│                 (open, read, write, close)                  │
└─────────────────────┬───────────────────────────────────────┘
                      │ System Calls
┌─────────────────────▼───────────────────────────────────────┐
│                Virtual File System (VFS)                    │
│           (Unified interface for all file systems)          │
└─────────────────────┬───────────────────────────────────────┘
                      │ VFS Operations
┌─────────────────────▼───────────────────────────────────────┐
│              File System Implementations                    │
│         (ext4, NTFS, FAT32, Btrfs, XFS, etc.)               │
└─────────────────────┬───────────────────────────────────────┘
                      │ Block Operations
┌─────────────────────▼───────────────────────────────────────┐
│                  Block Layer                                │
│              (I/O scheduling, caching)                      │
└─────────────────────┬───────────────────────────────────────┘
                      │ Device Commands
┌─────────────────────▼───────────────────────────────────────┐
│               Storage Device Drivers                        │
│              (SATA, NVMe, USB, etc.)                        │
└─────────────────────┬───────────────────────────────────────┘
                      │ Hardware Interface
┌─────────────────────▼───────────────────────────────────────┐
│              Physical Storage Hardware                      │
│            (HDDs, SSDs, SD cards, etc.)                     │
└─────────────────────────────────────────────────────────────┘
```

#### Virtual File System (VFS)

**Definition**: The *VFS* is Linux's abstraction layer that provides a unified interface for all file systems, allowing applications to work with different file system types through the same API.

**Key VFS Objects**:

- **Superblock**: Contains file system metadata (size, block size, mount options)
- **Inode**: Represents a file or directory with metadata (permissions, timestamps, size)
- **Dentry**: Directory entry that maps names to inodes
- **File**: Represents an open file with current position and access mode

### 2. File System Types: Choosing the Right Foundation

#### Ext4 (Fourth Extended File System)

**Definition**: *Ext4* is the current default file system for most Linux distributions, evolved from ext3 with improved performance, reliability, and capacity.

**Key Features**:

- **Maximum file size**: 16 TB
- **Maximum volume size**: 1 EB (exabyte)
- **Extents**: Reduces fragmentation by storing contiguous blocks efficiently
- **Delayed allocation**: Improves performance by deferring block allocation
- **Journal checksumming**: Detects and prevents journal corruption
- **Online defragmentation**: Reduces fragmentation while mounted

**Ext4 Structure**:

```bash
Ext4 File System Layout
┌─────────────┬─────────────┬─────────────┬─────────────┬─────────────┐
│ Boot Block  │ Block Group │ Block Group │ Block Group │     ...     │
│   (1KB)     │      0      │      1      │      2      │             │
└─────────────┴─────────────┴─────────────┴─────────────┴─────────────┘

Each Block Group Contains:
┌─────────────┬─────────────┬─────────────┬─────────────┬─────────────┐
│ Group Desc  │ Block Bitmap│ Inode Bitmap│ Inode Table │ Data Blocks │
└─────────────┴─────────────┴─────────────┴─────────────┴─────────────┘
```

**Use Cases**:

- General-purpose Linux file systems
- Root file systems
- Home directories
- Development environments

#### FAT32 (File Allocation Table 32-bit)

**Definition**: *FAT32* is a simple, widely compatible file system used primarily for removable media and systems requiring cross-platform compatibility.

**Key Features**:

- **Maximum file size**: 4 GB
- **Maximum volume size**: 2 TB
- **Simple structure**: Easy to implement and recover
- **Universal compatibility**: Supported by virtually all operating systems
- **No built-in permissions**: All files accessible to all users

**FAT32 Structure**:

```bash
FAT32 Layout
┌─────────────┬─────────────┬─────────────┬─────────────┬─────────────┐
│ Boot Sector │   FAT 1     │   FAT 2     │ Root Dir    │ Data Area   │
│             │ (Primary)   │ (Backup)    │             │             │
└─────────────┴─────────────┴─────────────┴─────────────┴─────────────┘
```

**Use Cases**:

- USB flash drives
- SD cards
- Compatibility with Windows/Mac
- Embedded systems

#### NTFS (New Technology File System)

**Definition**: *NTFS* is Microsoft's modern file system with advanced features like compression, encryption, and extensive metadata support.

**Key Features**:

- **Maximum file size**: 256 TB
- **Maximum volume size**: 256 TB
- **Access Control Lists (ACLs)**: Fine-grained permissions
- **File compression**: Built-in compression support
- **Encryption**: File-level encryption (EFS)
- **Hard links and junctions**: Advanced linking capabilities
- **Volume snapshots**: Point-in-time recovery

**Use Cases**:

- Windows system drives
- Large storage volumes
- Security-sensitive environments
- Dual-boot systems

#### Btrfs (B-tree File System)

**Definition**: *Btrfs* is a modern copy-on-write file system designed for advanced features like snapshots, RAID, and dynamic resizing.

**Key Features**:

- **Copy-on-write**: Efficient snapshots and cloning
- **Built-in RAID**: Software RAID 0, 1, 5, 6, 10
- **Subvolumes**: Independent file system trees
- **Compression**: Transparent compression (zlib, lzo, zstd)
- **Checksumming**: Data and metadata integrity checking
- **Online resizing**: Grow or shrink while mounted

**Use Cases**:

- Server environments
- Systems requiring snapshots
- Advanced storage management
- Data integrity critical applications

#### ZFS (Zettabyte File System)

**Definition**: *ZFS* is an advanced file system and volume manager with enterprise-grade features like built-in RAID, compression, and data integrity verification.

**Key Features**:

- **Integrated volume management**: No need for separate RAID/LVM
- **End-to-end checksumming**: Detects and corrects silent corruption
- **Snapshots and clones**: Instant point-in-time copies
- **Deduplication**: Eliminates duplicate data blocks
- **ARC (Adaptive Replacement Cache)**: Intelligent caching
- **RAID-Z**: Advanced parity-based protection

### 3. Partitioning and Mount Points: Organizing Storage

**Definition**: *Partitioning* divides physical storage devices into logical sections, each potentially containing a different file system. *Mount points* integrate these partitions into Linux's unified directory hierarchy.

**Partition Types**:

- **Primary partitions**: Basic partitions (max 4 per disk on MBR)
- **Extended partitions**: Container for logical partitions
- **Logical partitions**: Partitions within extended partitions
- **GPT partitions**: Modern GUID partition table (128+ partitions)

**Common Partition Schemes**:

```bash
Typical Linux Partition Layout
┌─────────────┬─────────────┬─────────────┬─────────────┬─────────────┐
│   /boot     │     /       │    /home    │    swap     │    /var     │
│   (ext4)    │   (ext4)    │   (ext4)    │ (swap area) │   (ext4)    │
│   200MB     │    20GB     │    100GB    │     8GB     │    10GB     │
└─────────────┴─────────────┴─────────────┴─────────────┴─────────────┘

/dev/sda1 → /boot       (Boot files, kernels)
/dev/sda2 → /           (Root file system)
/dev/sda3 → /home       (User directories)
/dev/sda4 → swap        (Virtual memory)
/dev/sda5 → /var        (Variable data, logs)
```

#### Mount Points and the Unified Hierarchy

**Definition**: Linux presents all storage as a single directory tree, with different file systems *mounted* at specific directories called *mount points*.

**Example Mount Hierarchy**:

```bash
/ (root)
├── boot/          ← /dev/sda1 (ext4)
├── home/          ← /dev/sda3 (ext4)
│   ├── user1/
│   └── user2/
├── var/           ← /dev/sda5 (ext4)
│   ├── log/
│   └── cache/
├── mnt/
│   ├── usb/       ← /dev/sdb1 (fat32)
│   └── external/  ← /dev/sdc1 (ntfs)
└── media/
    └── cdrom/     ← /dev/sr0 (iso9660)
```

### 4. File System Configuration: `/etc/fstab` and Mount Management

**Definition**: `/etc/fstab` (file systems table) defines how storage devices should be mounted automatically at boot time and provides default mount options.

**`/etc/fstab` Format**:

```bash
# Device/UUID          Mount Point   FS Type   Options                Dump Pass
UUID=abc123...         /             ext4      defaults               1    1
UUID=def456...         /boot         ext4      defaults               1    2
UUID=ghi789...         /home         ext4      defaults,noatime       1    2
UUID=jkl012...         none          swap      sw                     0    0
/dev/cdrom             /media/cdrom  iso9660   noauto,ro,user         0    0
tmpfs                  /tmp          tmpfs     defaults,size=2G       0    0
```

**Field Explanations**:

1. **Device**: Device path, UUID, or LABEL
2. **Mount Point**: Directory where device is mounted
3. **File System Type**: ext4, ntfs, fat32, etc.
4. **Options**: Mount options (defaults, noatime, etc.)
5. **Dump**: Backup utility support (usually 0 or 1)
6. **Pass**: File system check order (0=no check, 1=first, 2=after root)

**Common Mount Options**:

```bash
defaults        # rw,suid,dev,exec,auto,nouser,async
noatime         # Don't update access times (performance)
ro              # Read-only
rw              # Read-write
noexec          # Prevent execution of binaries
nosuid          # Ignore suid/sgid bits
nodev           # Don't interpret device files
user            # Allow regular users to mount
noauto          # Don't mount automatically at boot
sync            # Synchronous I/O
async           # Asynchronous I/O
```

### 5. File System Monitoring: `/proc/mounts` and Real-time Information

**Definition**: `/proc/mounts` provides real-time information about currently mounted file systems, while other `/proc` entries offer detailed file system statistics and status.

**Key Monitoring Files**:

```bash
/proc/mounts            # Currently mounted file systems
/proc/filesystems       # Supported file system types
/proc/partitions        # Available partitions
/proc/diskstats         # Disk I/O statistics
/proc/meminfo           # Memory usage (includes disk cache)
/proc/sys/vm/           # Virtual memory and I/O tuning parameters
```

**Example `/proc/mounts` Output**:

```bash
rootfs / rootfs rw 0 0
proc /proc proc rw,nosuid,nodev,noexec,relatime 0 0
/dev/sda2 / ext4 rw,relatime,errors=remount-ro 0 0
/dev/sda1 /boot ext4 rw,relatime 0 0
/dev/sda3 /home ext4 rw,relatime,noatime 0 0
tmpfs /tmp tmpfs rw,nosuid,nodev,size=2097152k 0 0
```

### 6. Advanced File System Concepts

#### Journaling: Ensuring Data Consistency

**Definition**: *Journaling* records changes to a log before committing them to the main file system, ensuring consistency after unexpected shutdowns.

**Journal Types**:

- **Metadata journaling**: Only file system metadata is journaled
- **Data journaling**: Both data and metadata are journaled
- **Ordered mode**: Data written before metadata changes

**Performance vs. Safety Trade-offs**:

```kotlin
enum class JournalMode(val safety: String, val performance: String) {
    WRITEBACK("Lower", "Highest"),    // No data ordering
    ORDERED("Medium", "Good"),        // Default, data before metadata  
    JOURNAL("Highest", "Lowest")      // Full data + metadata journaling
}
```

#### Copy-on-Write (CoW) and Snapshots

**Definition**: *Copy-on-Write* delays copying data until it's modified, enabling efficient snapshots and clones.

**CoW Benefits**:

- **Instant snapshots**: No data copying required
- **Space efficiency**: Only modified blocks consume additional space
- **Data deduplication**: Identical blocks shared between files
- **Atomic operations**: All-or-nothing transaction semantics

#### Compression and Deduplication

**Modern file systems offer built-in compression and deduplication**:

- **Transparent compression**: Files compressed/decompressed automatically
- **Block-level deduplication**: Identical blocks stored only once
- **Compression algorithms**: zlib, lzo, zstd with different speed/ratio trade-offs

## 🛠️ Complete File System Management and Analysis Application

Here's a comprehensive file system analyzer and monitoring application:

```kotlin
#!/usr/bin/env kotlin

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.*
import java.nio.file.*
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.*
import kotlinx.serialization.*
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
        fun fromString(type: String): FileSystemType {
            return values().find { it.typeName.equals(type, ignoreCase = true) } ?: UNKNOWN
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
    private suspend fun executeCommand(command: String): String = withContext(Dispatchers.IO) {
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
    ) = withContext(Dispatchers.IO) {
        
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
                printf("│ %-15s │ %9.1f   │ %9.1f   │ %9.1f MB │ %10d ms │\n",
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
```

## 📝 Comprehensive Quiz Questions

### Quiz 1: File System Fundamentals (10 Questions)

1. **What is the primary purpose of a file system?**
   - A) Manage network connections
   - B) Organize and store data on storage devices
   - C) Control hardware interrupts
   - D) Handle memory allocation
   - **Answer**: B

2. **Which component provides a unified interface for all file systems in Linux?**
   - A) ALSA
   - B) VFS (Virtual File System)
   - C) ELF loader
   - D) Device mapper
   - **Answer**: B

3. **What does an inode represent in a file system?**
   - A) A network interface
   - B) A process identifier
   - C) File metadata and location information
   - D) A memory page
   - **Answer**: C

4. **Which file system feature allows multiple files to share the same data blocks?**
   - A) Journaling
   - B) Compression
   - C) Hard links
   - D) Encryption
   - **Answer**: C

5. **What is the maximum file size limitation of FAT32?**
   - A) 2 GB
   - B) 4 GB
   - C) 8 GB
   - D) 16 GB
   - **Answer**: B

6. **Which file system uses extents to reduce fragmentation?**
   - A) ext2
   - B) ext3
   - C) ext4
   - D) FAT32
   - **Answer**: C

7. **What does the 'noatime' mount option do?**
   - A) Disables automatic mounting
   - B) Prevents access time updates
   - C) Removes all timestamps
   - D) Disables time synchronization
   - **Answer**: B

8. **Which file contains information about currently mounted file systems?**
   - A) /proc/filesystems
   - B) /proc/mounts
   - C) /proc/partitions
   - D) /proc/diskstats
   - **Answer**: B

9. **What is the purpose of the /etc/fstab file?**
   - A) Store file system drivers
   - B) Define automatic mount configurations
   - C) List available partitions
   - D) Configure network file systems
   - **Answer**: B

10. **Which command shows disk space usage by file system?**
    - A) du
    - B) df
    - C) lsblk
    - D) fdisk
    - **Answer**: B

### Quiz 2: Advanced File System Features (15 Questions)

11. **What is the primary advantage of copy-on-write (CoW) file systems?**
    - A) Faster read operations
    - B) Efficient snapshots and space usage
    - C) Better compression ratios
    - D) Improved security
    - **Answer**: B

12. **Which file system supports built-in RAID functionality?**
    - A) ext4
    - B) NTFS
    - C) Btrfs
    - D) FAT32
    - **Answer**: C

13. **What is the purpose of journaling in file systems?**
    - A) Improve read performance
    - B) Ensure data consistency after crashes
    - C) Compress data automatically
    - D) Encrypt sensitive files
    - **Answer**: B

14. **Which journal mode provides the highest data safety?**
    - A) writeback
    - B) ordered
    - C) journal (data journaling)
    - D) metadata-only
    - **Answer**: C

15. **What does deduplication do in file systems?**
    - A) Removes duplicate files
    - B) Eliminates identical data blocks
    - C) Compresses file contents
    - D) Defragments the disk
    - **Answer**: B

16. **Which file system feature allows transparent compression?**
    - A) ext4 extents
    - B) NTFS compression
    - C) Btrfs compression
    - D) Both B and C
    - **Answer**: D

17. **What is a subvolume in Btrfs?**
    - A) A compressed file
    - B) A snapshot of data
    - C) An independent file system tree
    - D) A RAID configuration
    - **Answer**: C

18. **Which file system provides end-to-end checksumming?**
    - A) ext4
    - B) NTFS
    - C) ZFS
    - D) FAT32
    - **Answer**: C

19. **What is the ZFS ARC?**
    - A) A RAID configuration
    - B) An adaptive cache system
    - C) A compression algorithm
    - D) A snapshot format
    - **Answer**: B

20. **Which feature allows instant file system snapshots?**
    - A) Journaling
    - B) Copy-on-write
    - C) Compression
    - D) Defragmentation
    - **Answer**: B

21. **What is RAID-Z in ZFS?**
    - A) A compression method
    - B) A parity-based protection scheme
    - C) A caching mechanism
    - D) A snapshot type
    - **Answer**: B

22. **Which file system supports online resizing?**
    - A) FAT32
    - B) ext4
    - C) ISO9660
    - D) Both A and B
    - **Answer**: B

23. **What does the sync mount option do?**
    - A) Synchronizes with network time
    - B) Forces synchronous I/O operations
    - C) Enables file synchronization
    - D) Syncs with backup systems
    - **Answer**: B

24. **Which file system feature helps prevent silent data corruption?**
    - A) Journaling
    - B) Checksumming
    - C) Compression
    - D) Defragmentation
    - **Answer**: B

25. **What is LVM in relation to file systems?**
    - A) A file system type
    - B) A logical volume manager
    - C) A compression algorithm
    - D) A backup utility
    - **Answer**: B

### Quiz 3: Partitioning and Storage Management (12 Questions)

26. **What is the maximum number of primary partitions on an MBR disk?**
    - A) 2
    - B) 4
    - C) 8
    - D) 16
    - **Answer**: B

27. **Which partition table type supports more than 4 partitions?**
    - A) MBR
    - B) GPT
    - C) Both A and B
    - D) Neither A nor B
    - **Answer**: B

28. **What is the purpose of swap space?**
    - A) Store temporary files
    - B) Extend virtual memory
    - C) Cache frequently used files
    - D) Store system logs
    - **Answer**: B

29. **Which directory is typically mounted on a separate partition for system logs?**
    - A) /home
    - B) /var
    - C) /tmp
    - D) /opt
    - **Answer**: B

30. **What does the 'user' mount option allow?**
    - A) Multiple user access
    - B) Regular users to mount the file system
    - C) User-specific permissions
    - D) User quota management
    - **Answer**: B

31. **Which command creates a new file system on a partition?**
    - A) mount
    - B) fdisk
    - C) mkfs
    - D) fsck
    - **Answer**: C

32. **What is the difference between /dev/sda and /dev/sda1?**
    - A) sda is a partition, sda1 is a disk
    - B) sda is a disk, sda1 is a partition
    - C) No difference, they're the same
    - D) sda1 is a logical volume
    - **Answer**: B

33. **Which mount option prevents execution of binaries?**
    - A) nodev
    - B) nosuid
    - C) noexec
    - D) noauto
    - **Answer**: C

34. **What does the loop device (/dev/loop0) typically mount?**
    - A) Network file systems
    - B) File system images and ISO files
    - C) Encrypted partitions
    - D) Memory-based file systems
    - **Answer**: B

35. **Which field in /etc/fstab controls file system check order?**
    - A) The 4th field (options)
    - B) The 5th field (dump)
    - C) The 6th field (pass)
    - D) The 2nd field (mount point)
    - **Answer**: C

36. **What is a bind mount?**
    - A) Mounting over an existing mount
    - B) Mounting a directory to another location
    - C) Creating a symbolic link
    - D) Mounting with specific permissions
    - **Answer**: B

37. **Which command shows the partition table of a disk?**
    - A) mount
    - B) fdisk -l
    - C) df -h
    - D) lsmod
    - **Answer**: B

### Quiz 4: File System Performance and Monitoring (8 Questions)

38. **Which /proc file shows disk I/O statistics?**
    - A) /proc/meminfo
    - B) /proc/diskstats
    - C) /proc/mounts
    - D) /proc/filesystems
    - **Answer**: B

39. **What does high iowait percentage indicate?**
    - A) High CPU usage
    - B) Memory pressure
    - C) Storage I/O bottleneck
    - D) Network congestion
    - **Answer**: C

40. **Which tool provides detailed file system I/O monitoring?**
    - A) top
    - B) iotop
    - C) htop
    - D) ps
    - **Answer**: B

41. **What is the purpose of the Linux page cache?**
    - A) Store program code
    - B) Cache frequently accessed file data
    - C) Manage virtual memory
    - D) Store network packets
    - **Answer**: B

42. **Which mount option can improve performance by reducing metadata updates?**
    - A) sync
    - B) noatime
    - C) barrier
    - D) rw
    - **Answer**: B

43. **What does file system fragmentation affect?**
    - A) File permissions
    - B) Read/write performance
    - C) File compression
    - D) File encryption
    - **Answer**: B

44. **Which command can be used to check file system integrity?**
    - A) mount
    - B) fsck
    - C) fdisk
    - D) lsblk
    - **Answer**: B

45. **What is the purpose of the dirty_ratio kernel parameter?**
    - A) Control file permissions
    - B) Manage when dirty pages are written to disk
    - C) Set file system cache size
    - D) Configure swap usage
    - **Answer**: B

### Quiz 5: Troubleshooting and Recovery (10 Questions)

46. **What should you do if a file system becomes read-only unexpectedly?**
    - A) Restart the system immediately
    - B) Check for disk errors with fsck
    - C) Reinstall the operating system
    - D) Format the partition
    - **Answer**: B

47. **Which mount option forces a file system check on next boot?**
    - A) Adding 'forcefsck' to kernel parameters
    - B) Setting the pass field to 1 in /etc/fstab
    - C) Using mount -o force
    - D) Creating /forcefsck file
    - **Answer**: A

48. **What does the 'errors=remount-ro' option do?**
    - A) Ignore all errors
    - B) Remount file system as read-only on errors
    - C) Force file system check
    - D) Create error logs
    - **Answer**: B

49. **Which command can attempt to recover deleted files on ext file systems?**
    - A) recover
    - B) undelete
    - C) extundelete
    - D) fsck
    - **Answer**: C

50. **What is a superblock in file systems?**
    - A) The largest file in the system
    - B) Metadata describing the file system structure
    - C) A compressed data block
    - D) An encrypted data container
    - **Answer**: B

51. **How can you repair a corrupted file system?**
    - A) Use defragmentation tools
    - B) Run fsck in repair mode
    - C) Reinstall the operating system
    - D) Format and restore from backup
    - **Answer**: B

52. **What does the journal replay process do?**
    - A) Compresses old data
    - B) Replays uncommitted transactions after a crash
    - C) Backs up important files
    - D) Optimizes file placement
    - **Answer**: B

53. **Which file system recovery option is safest?**
    - A) fsck with -y (yes to all)
    - B) fsck with -n (no changes, check only)
    - C) Format and restore
    - D) Manual repair
    - **Answer**: B

54. **What causes file system corruption?**
    - A) Sudden power loss
    - B) Hardware failures
    - C) Improper unmounting
    - D) All of the above
    - **Answer**: D

55. **Which backup strategy protects against file system corruption?**
    - A) Daily incremental backups
    - B) Multiple backup copies
    - C) Regular backup verification
    - D) All of the above
    - **Answer**: D

## 🚀 Advanced Challenges

### Challenge 1: Multi-Threaded Directory Scanner

Build an enhanced directory analyzer that:

- Uses multiple threads to scan large directory trees
- Implements work-stealing for load balancing
- Provides real-time progress updates
- Handles permission errors gracefully
- Generates detailed reports with file type statistics

### Challenge 2: File System Health Monitor

Create a comprehensive health monitoring system that:

- Tracks file system performance metrics over time
- Detects anomalies in I/O patterns
- Monitors disk space growth trends
- Sends alerts for potential issues
- Provides predictive failure analysis

### Challenge 3: Custom File System Implementation

Implement a simple file system that:

- Supports basic file operations (create, read, write, delete)
- Uses a custom on-disk format
- Implements journaling for crash recovery
- Provides mount/unmount functionality
- Handles concurrent access safely

### Challenge 4: Distributed File System Client

Build a client for a distributed file system that:

- Connects to multiple storage nodes
- Implements data striping and replication
- Handles node failures transparently
- Provides caching for performance
- Supports concurrent access from multiple clients

## 🎓 Summary and Next Steps

You've built a comprehensive file system management and analysis system that demonstrates:

- **Deep understanding** of file system architecture and types
- **Practical skills** in disk usage analysis and monitoring
- **Advanced techniques** for performance optimization
- **Real-world applications** of file system concepts
- **Professional-grade tools** for system administration

**Key Accomplishments**:

- Built a multi-threaded disk usage analyzer
- Implemented real-time file system monitoring
- Created mount/unmount management tools
- Developed performance analysis capabilities
- Learned advanced file system features

**Next**: Lesson 8 will explore Storage Manager concepts, diving deeper into block devices, raw storage access, and building tools to manage storage at the hardware level.
