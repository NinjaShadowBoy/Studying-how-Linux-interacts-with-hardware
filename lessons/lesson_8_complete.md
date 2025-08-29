# 📘 Lesson 8 – Storage Manager

## 🎯 Learning Objectives

By the end of this lesson, you will:

- **Master** the distinction between *block and character devices*, understanding how different device types handle data transfer and why this matters for storage management, like knowing the difference between a freight train (block) and a telephone line (character).
- **Harness** *raw storage access* techniques to read and write directly to block devices, bypassing file system layers to access the underlying storage medium at the sector level.
- **Build** sophisticated *storage device scanners* that can analyze disk geometries, partition tables, boot sectors, and file system signatures without mounting the devices.
- **Implement** *USB storage monitoring* applications that detect hotplug events, analyze device capabilities, and automatically handle partition discovery and mounting.
- **Explore** *udev rules* and device management policies, learning how Linux automatically manages device nodes and implements custom automation for storage devices.
- **Apply** advanced concepts like *device mapper*, *LVM*, *RAID*, and *encryption* to understand modern storage virtualization and management layers.

## 🔗 Building on Previous Lessons

- **Lesson 1**: You explored the *system-hardware interface*, learning how storage devices appear in `/dev` and how drivers communicate with hardware.
- **Lesson 2**: You mastered *file descriptors* and direct device I/O, understanding how programs can read and write to device files.
- **Lesson 3**: You wielded *Kotlin Coroutines* and *Flows* for reactive programming, building responsive applications that handle asynchronous operations.
- **Lesson 4**: You created *file system watchers* using `inotify`, monitoring changes and events in real-time.
- **Lesson 5**: You built *network device management* systems, understanding device discovery and configuration patterns.
- **Lesson 6**: You developed *audio I/O systems*, learning device-specific protocols and real-time data handling.
- **Lesson 7**: You mastered *file systems*, understanding how data is organized and managed at the logical level.

**Lesson 8** dives deeper into the hardware abstraction layer, working directly with storage devices at the block level. You'll understand how to bypass file systems entirely and work with raw storage, implement device detection and management systems, and build tools that can analyze and manipulate storage devices at the lowest accessible level.

## 🧠 Core Concepts

### 1. Block vs Character Devices: Understanding Data Flow Patterns

**Definition**: Linux categorizes devices into two fundamental types based on how they handle data transfer: *block devices* provide random access to fixed-size blocks of data, while *character devices* handle streams of characters sequentially.

**Analogy**: Think of block devices like a library where you can jump directly to any book (random access), while character devices are like a telephone conversation where data flows sequentially and you can't skip ahead.

**Block Devices Characteristics**:

- **Random access**: Can read/write any block directly
- **Fixed block size**: Usually 512, 1024, 2048, or 4096 bytes
- **Buffered I/O**: Kernel caches blocks for performance
- **File system support**: Can host file systems
- **Examples**: Hard drives (`/dev/sda`), SSDs (`/dev/nvme0n1`), USB drives (`/dev/sdb`)

**Character Devices Characteristics**:

- **Sequential access**: Data flows in order
- **Variable data size**: No fixed transfer unit
- **Unbuffered I/O**: Direct communication with device
- **Stream-oriented**: Continuous data flow
- **Examples**: Serial ports (`/dev/ttyS0`), mice (`/dev/input/mouse0`), sound cards (`/dev/dsp`)

**Device File Identification**:

```bash
ls -l /dev/sda /dev/ttyS0
brw-rw---- 1 root disk    8,   0 Dec 20 10:30 /dev/sda    # 'b' = block device
crw-rw---- 1 root dialout 4,  64 Dec 20 10:30 /dev/ttyS0  # 'c' = character device

# First character indicates type:
# b = block device
# c = character device  
# l = symbolic link
# p = named pipe (FIFO)
# s = socket
```

### 2. Device Node Structure and Major/Minor Numbers

**Definition**: Device files in `/dev` are special files that provide access to hardware through *major* and *minor* numbers that identify the device driver and specific device instance.

**Device Number Format**:

```kotlin
data class DeviceNumber(
    val major: Int,    // Identifies the device driver
    val minor: Int     // Identifies specific device instance
) {
    // Linux encodes both numbers in a single dev_t value
    val deviceId: Long = (major.toLong() shl 8) or minor.toLong()
}

// Examples of common major numbers:
object MajorNumbers {
    const val IDE_DISK = 3          // /dev/hda, /dev/hdb
    const val SCSI_DISK = 8         // /dev/sda, /dev/sdb  
    const val SCSI_CDROM = 11       // /dev/sr0, /dev/sr1
    const val LOOP_DEVICE = 7       // /dev/loop0, /dev/loop1
    const val DEVICE_MAPPER = 253   // /dev/dm-0, /dev/dm-1
    const val NVME = 259           // /dev/nvme0n1, /dev/nvme0n2
}
```

**Device Discovery Process**:

```kotlin
class DeviceDiscovery {
    fun scanBlockDevices(): List<BlockDevice> {
        val devices = mutableListOf<BlockDevice>()
        
        // Read from /proc/partitions
        File("/proc/partitions").readLines().drop(2).forEach { line ->
            val parts = line.trim().split("\\s+".toRegex())
            if (parts.size >= 4) {
                val major = parts[0].toInt()
                val minor = parts[1].toInt()
                val blocks = parts[2].toLong()
                val name = parts[3]
                
                devices.add(BlockDevice(
                    name = name,
                    devicePath = "/dev/$name", 
                    major = major,
                    minor = minor,
                    sizeInBlocks = blocks,
                    sizeInBytes = blocks * 1024 // /proc/partitions uses 1KB blocks
                ))
            }
        }
        
        return devices
    }
}

data class BlockDevice(
    val name: String,
    val devicePath: String,
    val major: Int,
    val minor: Int,
    val sizeInBlocks: Long,
    val sizeInBytes: Long,
    val isPartition: Boolean = name.matches(".*\\d+$".toRegex())
)
```

### 3. Raw Storage Access: Reading Blocks Directly

**Definition**: *Raw storage access* involves reading and writing data directly to block devices, bypassing file system layers to access the underlying storage medium at the sector level.

**Sector and Block Concepts**:

- **Physical Sector**: Hardware-level storage unit (traditionally 512 bytes, modern drives use 4096)
- **Logical Block**: OS-level abstraction, typically matches sector size
- **File System Block**: Higher-level unit used by file systems (1KB, 2KB, 4KB, etc.)

**Raw Device Access in Kotlin**:

```kotlin
import java.io.*
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

class RawStorageReader(private val devicePath: String) {
    private val blockSize = 512 // Standard sector size
    
    /**
     * Read raw sectors from a block device
     */
    fun readSectors(startSector: Long, sectorCount: Int): ByteArray? {
        return try {
            RandomAccessFile(devicePath, "r").use { file ->
                val channel = file.channel
                val buffer = ByteBuffer.allocate(sectorCount * blockSize)
                
                // Seek to the starting sector
                channel.position(startSector * blockSize)
                
                // Read the requested sectors
                val bytesRead = channel.read(buffer)
                
                if (bytesRead > 0) {
                    buffer.flip()
                    val data = ByteArray(bytesRead)
                    buffer.get(data)
                    data
                } else null
            }
        } catch (e: Exception) {
            println("Error reading sectors: ${e.message}")
            null
        }
    }
    
    /**
     * Read and parse Master Boot Record (MBR)
     */
    fun readMBR(): MasterBootRecord? {
        val mbrData = readSectors(0, 1) ?: return null
        return parseMBR(mbrData)
    }
    
    /**
     * Read partition table entries
     */
    fun readPartitionTable(): List<PartitionEntry> {
        val mbr = readMBR() ?: return emptyList()
        return mbr.partitions.filter { it.isActive() }
    }
    
    /**
     * Detect file system type from boot sector
     */
    fun detectFileSystemType(partitionStart: Long): FileSystemType {
        val bootSector = readSectors(partitionStart, 1) ?: return FileSystemType.UNKNOWN
        
        return when {
            // FAT32 signature
            bootSector.sliceArray(82..89).contentEquals("FAT32   ".toByteArray()) -> FileSystemType.FAT32
            
            // NTFS signature
            bootSector.sliceArray(3..6).contentEquals("NTFS".toByteArray()) -> FileSystemType.NTFS
            
            // ext2/3/4 signature (check superblock at offset 1024)
            hasExtSignature(partitionStart) -> FileSystemType.EXT4
            
            // Btrfs signature
            hasBtrfsSignature(partitionStart) -> FileSystemType.BTRFS
            
            else -> FileSystemType.UNKNOWN
        }
    }
    
    private fun hasExtSignature(partitionStart: Long): Boolean {
        // ext filesystems have superblock at offset 1024 (2 sectors)
        val superblock = readSectors(partitionStart + 2, 2) ?: return false
        
        // ext magic number at offset 56-57 in superblock (0xEF53)
        return superblock.size >= 58 && 
               superblock[56] == 0x53.toByte() && 
               superblock[57] == 0xEF.toByte()
    }
    
    private fun hasBtrfsSignature(partitionStart: Long): Boolean {
        // Btrfs superblock at offset 65536 (128 sectors)
        val superblock = readSectors(partitionStart + 128, 1) ?: return false
        
        // Btrfs magic "_BHRfS_M"
        return superblock.size >= 8 && 
               superblock.sliceArray(0..7).contentEquals("_BHRfS_M".toByteArray())
    }
}

/**
 * Master Boot Record structure
 */
data class MasterBootRecord(
    val bootCode: ByteArray,
    val partitions: List<PartitionEntry>,
    val signature: Int
) {
    fun isValid(): Boolean = signature == 0xAA55
}

/**
 * Partition table entry (16 bytes each)
 */
data class PartitionEntry(
    val status: Byte,           // 0x80 = bootable, 0x00 = inactive
    val firstSectorCHS: ByteArray,  // Cylinder-Head-Sector address (legacy)
    val type: Byte,             // Partition type (0x83 = Linux, 0x07 = NTFS, etc.)
    val lastSectorCHS: ByteArray,   // Last sector CHS
    val startLBA: Int,          // Starting sector (LBA)
    val sizeInSectors: Int      // Size in sectors
) {
    fun isActive(): Boolean = sizeInSectors > 0
    fun isBootable(): Boolean = status == 0x80.toByte()
    
    fun getPartitionType(): PartitionType = when (type.toInt() and 0xFF) {
        0x00 -> PartitionType.EMPTY
        0x07 -> PartitionType.NTFS
        0x0B, 0x0C -> PartitionType.FAT32
        0x83 -> PartitionType.LINUX
        0x82 -> PartitionType.LINUX_SWAP
        0x8E -> PartitionType.LINUX_LVM
        0xEE -> PartitionType.GPT_PROTECTIVE
        else -> PartitionType.UNKNOWN
    }
}

enum class PartitionType(val code: Int, val description: String) {
    EMPTY(0x00, "Empty"),
    FAT32(0x0B, "FAT32"),
    NTFS(0x07, "NTFS"),
    LINUX(0x83, "Linux"),
    LINUX_SWAP(0x82, "Linux Swap"),
    LINUX_LVM(0x8E, "Linux LVM"),
    GPT_PROTECTIVE(0xEE, "GPT Protective"),
    UNKNOWN(0xFF, "Unknown")
}

enum class FileSystemType {
    FAT32, NTFS, EXT4, BTRFS, UNKNOWN
}

/**
 * Parse MBR from raw sector data
 */
fun parseMBR(mbrData: ByteArray): MasterBootRecord {
    require(mbrData.size >= 512) { "MBR data must be at least 512 bytes" }
    
    val bootCode = mbrData.sliceArray(0..445)
    val partitions = mutableListOf<PartitionEntry>()
    
    // Parse 4 partition entries (16 bytes each, starting at offset 446)
    for (i in 0..3) {
        val offset = 446 + (i * 16)
        val partitionData = mbrData.sliceArray(offset until offset + 16)
        
        val partition = PartitionEntry(
            status = partitionData[0],
            firstSectorCHS = partitionData.sliceArray(1..3),
            type = partitionData[4],
            lastSectorCHS = partitionData.sliceArray(5..7),
            startLBA = ByteBuffer.wrap(partitionData.sliceArray(8..11)).order(java.nio.ByteOrder.LITTLE_ENDIAN).int,
            sizeInSectors = ByteBuffer.wrap(partitionData.sliceArray(12..15)).order(java.nio.ByteOrder.LITTLE_ENDIAN).int
        )
        
        partitions.add(partition)
    }
    
    // Boot signature at bytes 510-511
    val signature = ((mbrData[511].toInt() and 0xFF) shl 8) or (mbrData[510].toInt() and 0xFF)
    
    return MasterBootRecord(bootCode, partitions, signature)
}
```

### 4. USB Storage Detection and Management

**Definition**: *USB storage detection* involves monitoring USB device insertion/removal events, analyzing device capabilities, and automatically handling storage device discovery and mounting.

**USB Device Hierarchy**:

```
USB Storage Device Detection Flow
┌─────────────────┐    ┌─────────────────┐    ┌─────────────────┐
│ Physical USB    │───▶│ USB Subsystem   │───▶│ Mass Storage    │
│ Connection      │    │ Detection       │    │ Driver          │
└─────────────────┘    └─────────────────┘    └─────────────────┘
         │                       │                       │
         ▼                       ▼                       ▼
┌─────────────────┐    ┌─────────────────┐    ┌─────────────────┐
│ udev Event      │    │ Device Node     │    │ Block Device    │
│ Generation      │    │ Creation        │    │ Registration    │
└─────────────────┘    └─────────────────┘    └─────────────────┘
```

**USB Storage Monitor**:

```kotlin
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.*
import java.time.LocalDateTime

class USBStorageMonitor {
    
    /**
     * Monitor USB storage device events
     */
    fun usbStorageEvents(): Flow<USBStorageEvent> = flow {
        // Monitor /proc/partitions for new devices
        var previousDevices = getCurrentBlockDevices()
        
        while (true) {
            val currentDevices = getCurrentBlockDevices()
            
            // Detect new devices
            val newDevices = currentDevices - previousDevices
            newDevices.forEach { device ->
                if (device.name.matches("sd[a-z]\\d*".toRegex()) || 
                    device.name.matches("nvme\\d+n\\d+".toRegex())) {
                    
                    val usbInfo = getUSBDeviceInfo(device.name)
                    if (usbInfo != null) {
                        emit(USBStorageEvent(
                            type = EventType.CONNECTED,
                            device = device,
                            usbInfo = usbInfo,
                            timestamp = LocalDateTime.now()
                        ))
                    }
                }
            }
            
            // Detect removed devices
            val removedDevices = previousDevices - currentDevices
            removedDevices.forEach { device ->
                emit(USBStorageEvent(
                    type = EventType.DISCONNECTED,
                    device = device,
                    usbInfo = null,
                    timestamp = LocalDateTime.now()
                ))
            }
            
            previousDevices = currentDevices
            delay(1000) // Check every second
        }
    }.flowOn(Dispatchers.IO)
    
    /**
     * Get current block devices from /proc/partitions
     */
    private suspend fun getCurrentBlockDevices(): Set<BlockDevice> = withContext(Dispatchers.IO) {
        val devices = mutableSetOf<BlockDevice>()
        
        try {
            File("/proc/partitions").readLines().drop(2).forEach { line ->
                val parts = line.trim().split("\\s+".toRegex())
                if (parts.size >= 4) {
                    devices.add(BlockDevice(
                        name = parts[3],
                        devicePath = "/dev/${parts[3]}",
                        major = parts[0].toInt(),
                        minor = parts[1].toInt(),
                        sizeInBlocks = parts[2].toLong(),
                        sizeInBytes = parts[2].toLong() * 1024
                    ))
                }
            }
        } catch (e: Exception) {
            // Handle errors silently
        }
        
        devices
    }
    
    /**
     * Get USB device information from sysfs
     */
    private suspend fun getUSBDeviceInfo(deviceName: String): USBDeviceInfo? = withContext(Dispatchers.IO) {
        try {
            // Try to find USB information in sysfs
            val devicePath = "/sys/block/$deviceName"
            val deviceDir = File(devicePath)
            
            if (!deviceDir.exists()) return@withContext null
            
            // Look for USB vendor and product info
            var vendor = ""
            var product = ""
            var serial = ""
            var speed = ""
            
            // Walk up the device tree looking for USB information
            var currentPath = deviceDir.canonicalPath
            while (currentPath.isNotEmpty() && currentPath != "/") {
                val usbVendor = File("$currentPath/idVendor")
                val usbProduct = File("$currentPath/idProduct")
                val usbSerial = File("$currentPath/serial")
                val usbSpeed = File("$currentPath/speed")
                
                if (usbVendor.exists()) {
                    vendor = usbVendor.readText().trim()
                    product = usbProduct.readText().trim()
                    if (usbSerial.exists()) serial = usbSerial.readText().trim()
                    if (usbSpeed.exists()) speed = usbSpeed.readText().trim()
                    break
                }
                
                currentPath = File(currentPath).parent ?: ""
            }
            
            if (vendor.isNotEmpty()) {
                USBDeviceInfo(
                    vendorId = vendor,
                    productId = product,
                    serialNumber = serial,
                    speed = speed,
                    deviceClass = getUSBDeviceClass(deviceName)
                )
            } else null
            
        } catch (e: Exception) {
            null
        }
    }
    
    /**
     * Determine USB device class (Mass Storage, etc.)
     */
    private fun getUSBDeviceClass(deviceName: String): String {
        return try {
            val classFile = File("/sys/block/$deviceName/device/bInterfaceClass")
            if (classFile.exists()) {
                val classCode = classFile.readText().trim()
                when (classCode) {
                    "08" -> "Mass Storage"
                    "09" -> "Hub"
                    "03" -> "HID"
                    else -> "Unknown ($classCode)"
                }
            } else "Unknown"
        } catch (e: Exception) {
            "Unknown"
        }
    }
    
    /**
     * Analyze USB storage device structure
     */
    suspend fun analyzeUSBStorage(device: BlockDevice): USBStorageAnalysis = withContext(Dispatchers.IO) {
        val reader = RawStorageReader(device.devicePath)
        val partitions = mutableListOf<PartitionAnalysis>()
        
        try {
            // Read MBR and analyze partitions
            val mbr = reader.readMBR()
            if (mbr != null && mbr.isValid()) {
                mbr.partitions.filter { it.isActive() }.forEach { partition ->
                    val fsType = reader.detectFileSystemType(partition.startLBA.toLong())
                    
                    partitions.add(PartitionAnalysis(
                        partitionNumber = partitions.size + 1,
                        type = partition.getPartitionType(),
                        fileSystemType = fsType,
                        startSector = partition.startLBA.toLong(),
                        sizeInSectors = partition.sizeInSectors.toLong(),
                        sizeInBytes = partition.sizeInSectors.toLong() * 512,
                        isBootable = partition.isBootable()
                    ))
                }
            }
            
        } catch (e: Exception) {
            println("Error analyzing USB storage: ${e.message}")
        }
        
        USBStorageAnalysis(
            device = device,
            totalSize = device.sizeInBytes,
            partitionCount = partitions.size,
            partitions = partitions,
            hasValidMBR = reader.readMBR()?.isValid() ?: false
        )
    }
}

data class USBStorageEvent(
    val type: EventType,
    val device: BlockDevice,
    val usbInfo: USBDeviceInfo?,
    val timestamp: LocalDateTime
)

enum class EventType {
    CONNECTED, DISCONNECTED, MOUNTED, UNMOUNTED
}

data class USBDeviceInfo(
    val vendorId: String,
    val productId: String,
    val serialNumber: String,
    val speed: String,
    val deviceClass: String
)

data class PartitionAnalysis(
    val partitionNumber: Int,
    val type: PartitionType,
    val fileSystemType: FileSystemType,
    val startSector: Long,
    val sizeInSectors: Long,
    val sizeInBytes: Long,
    val isBootable: Boolean
)

data class USBStorageAnalysis(
    val device: BlockDevice,
    val totalSize: Long,
    val partitionCount: Int,
    val partitions: List<PartitionAnalysis>,
    val hasValidMBR: Boolean
)
```

### 5. udev Rules and Device Management Automation

**Definition**: *udev* is the Linux device manager that creates device nodes, manages device permissions, and can trigger custom actions when devices are added or removed.

**udev Rule Components**:

```bash
# Basic udev rule syntax:
# MATCH_KEY=="value", MATCH_KEY=="value", ..., ACTION_KEY="value", ACTION_KEY="value"

# Example rules for USB storage devices:

# Auto-mount USB drives for specific users
ACTION=="add", KERNEL=="sd[a-z][0-9]", SUBSYSTEM=="block", \
    ENV{ID_FS_TYPE}=="vfat|ntfs|ext4", \
    RUN+="/usr/local/bin/auto-mount.sh %k"

# Set custom permissions for USB storage
ACTION=="add", KERNEL=="sd[a-z]", SUBSYSTEM=="block", \
    ATTRS{idVendor}=="090c", ATTRS{idProduct}=="1000", \
    GROUP="storage", MODE="0660"

# Create custom device symlinks
ACTION=="add", KERNEL=="sd[a-z]", SUBSYSTEM=="block", \
    ATTRS{serial}=="123456789", \
    SYMLINK+="my-backup-drive"

# Trigger custom notifications
ACTION=="add", KERNEL=="sd[a-z]", SUBSYSTEM=="block", \
    RUN+="/usr/local/bin/notify-usb-connected.sh %k %p"
```

**Advanced udev Rule System**:

```kotlin
class UdevRuleManager {
    private val rulesDirectory = "/etc/udev/rules.d"
    
    /**
     * Create custom udev rule for USB storage auto-mounting
     */
    fun createAutoMountRule(
        vendorId: String? = null,
        productId: String? = null,
        mountPoint: String = "/media/auto",
        fileSystemTypes: List<String> = listOf("vfat", "ntfs", "ext4")
    ): String {
        val matchConditions = mutableListOf<String>()
        matchConditions.add("ACTION==\"add\"")
        matchConditions.add("KERNEL==\"sd[a-z][0-9]\"")
        matchConditions.add("SUBSYSTEM==\"block\"")
        
        if (vendorId != null) {
            matchConditions.add("ATTRS{idVendor}==\"$vendorId\"")
        }
        if (productId != null) {
            matchConditions.add("ATTRS{idProduct}==\"$productId\"")
        }
        
        val fsTypePattern = fileSystemTypes.joinToString("|")
        matchConditions.add("ENV{ID_FS_TYPE}==\"$fsTypePattern\"")
        
        val actions = listOf(
            "GROUP=\"users\"",
            "MODE=\"0660\"",
            "RUN+=\"/usr/local/bin/auto-mount.sh %k $mountPoint\""
        )
        
        return (matchConditions + actions).joinToString(", ")
    }
    
    /**
     * Generate auto-mount script
     */
    fun generateAutoMountScript(): String {
        return """
            #!/bin/bash
            # Auto-mount script for USB storage devices
            
            DEVICE="/dev/$1"
            MOUNT_BASE="$2"
            
            # Get filesystem type
            FS_TYPE=$(blkid -o value -s TYPE "$DEVICE")
            
            # Get filesystem label or use device name
            LABEL=$(blkid -o value -s LABEL "$DEVICE")
            if [ -z "$LABEL" ]; then
                LABEL="$1"
            fi
            
            # Create mount point
            MOUNT_POINT="$MOUNT_BASE/$LABEL"
            mkdir -p "$MOUNT_POINT"
            
            # Mount with appropriate options
            case "$FS_TYPE" in
                "vfat"|"fat32")
                    mount -t vfat -o uid=1000,gid=100,umask=002 "$DEVICE" "$MOUNT_POINT"
                    ;;
                "ntfs")
                    mount -t ntfs-3g -o uid=1000,gid=100,umask=002 "$DEVICE" "$MOUNT_POINT"
                    ;;
                "ext4"|"ext3"|"ext2")
                    mount -t ext4 "$DEVICE" "$MOUNT_POINT"
                    ;;
                *)
                    mount "$DEVICE" "$MOUNT_POINT"
                    ;;
            esac
            
            # Log the mount operation
            echo "$(date): Mounted $DEVICE at $MOUNT_POINT" >> /var/log/auto-mount.log
            
            # Notify desktop environment (if available)
            if [ -n "$DISPLAY" ]; then
                notify-send "USB Storage" "Mounted $LABEL at $MOUNT_POINT"
            fi
        """.trimIndent()
    }
    
    /**
     * Monitor udev events in real-time
     */
    fun monitorUdevEvents(): Flow<UdevEvent> = flow {
        try {
            // Use udevadm monitor to watch for events
            val process = ProcessBuilder("udevadm", "monitor", "--property")
                .redirectErrorStream(true)
                .start()
            
            process.inputStream.bufferedReader().use { reader ->
                var currentEvent: MutableMap<String, String>? = null
                
                reader.lineSequence().forEach { line ->
                    when {
                        line.startsWith("UDEV") -> {
                            // New event starting
                            currentEvent?.let { event ->
                                emit(parseUdevEvent(event))
                            }
                            currentEvent = mutableMapOf()
                            
                            // Parse the UDEV line: "UDEV [timestamp] action device"
                            val parts = line.split(" ")
                            if (parts.size >= 4) {
                                currentEvent!!["ACTION"] = parts[2]
                                currentEvent!!["DEVPATH"] = parts[3]
                            }
                        }
                        line.contains("=") -> {
                            // Property line
                            val (key, value) = line.split("=", limit = 2)
                            currentEvent?.put(key, value)
                        }
                        line.isEmpty() -> {
                            // End of event
                            currentEvent?.let { event ->
                                emit(parseUdevEvent(event))
                            }
                            currentEvent = null
                        }
                    }
                }
            }
        } catch (e: Exception) {
            println("Error monitoring udev events: ${e.message}")
        }
    }.flowOn(Dispatchers.IO)
    
    private fun parseUdevEvent(eventData: Map<String, String>): UdevEvent {
        return UdevEvent(
            action = eventData["ACTION"] ?: "unknown",
            devicePath = eventData["DEVPATH"] ?: "",
            deviceName = eventData["DEVNAME"] ?: "",
            subsystem = eventData["SUBSYSTEM"] ?: "",
            deviceType = eventData["DEVTYPE"] ?: "",
            properties = eventData.toMap()
        )
    }
}

data class UdevEvent(
    val action: String,         // add, remove, change, etc.
    val devicePath: String,     // /devices/...
    val deviceName: String,     // /dev/sdb1
    val subsystem: String,      // block, usb, etc.
    val deviceType: String,     // disk, partition, etc.
    val properties: Map<String, String>
)
```

### 6. Advanced Storage Concepts: LVM, RAID, and Device Mapper

**Definition**: Modern storage management involves multiple abstraction layers that provide features like volume management, redundancy, and encryption through the *device mapper* framework.

**Storage Stack Architecture**:

```
Application Layer
    ↓
File System (ext4, xfs, btrfs)
    ↓
Device Mapper Targets
├── LVM (Logical Volume Manager)
├── RAID (md devices)
├── Encryption (dm-crypt/LUKS)
└── Multipath
    ↓
Block Devices (/dev/sda, /dev/sdb)
    ↓
Hardware (SATA, NVMe, SCSI)
```

**Device Mapper Analysis**:

```kotlin
class DeviceMapperAnalyzer {
    
    /**
     * Analyze device mapper devices
     */
    fun analyzeDeviceMapper(): List<DeviceMapperDevice> {
        val devices = mutableListOf<DeviceMapperDevice>()
        
        try {
            // Read device mapper devices from /proc/misc or /sys/block
            File("/sys/block").listFiles()?.forEach { blockDir ->
                if (blockDir.name.startsWith("dm-")) {
                    val dmDevice = analyzeDeviceMapperDevice(blockDir.name)
                    if (dmDevice != null) {
                        devices.add(dmDevice)
                    }
                }
            }
        } catch (e: Exception) {
            println("Error analyzing device mapper: ${e.message}")
        }
        
        return devices
    }
    
    private fun analyzeDeviceMapperDevice(deviceName: String): DeviceMapperDevice? {
        return try {
            val dmPath = "/sys/block/$deviceName/dm"
            if (!File(dmPath).exists()) return null
            
            val dmName = File("$dmPath/name").readText().trim()
            val dmUuid = File("$dmPath/uuid").readText().trim()
            
            // Determine device mapper type
            val dmType = when {
                dmName.contains("crypt") -> DeviceMapperType.CRYPT
                dmName.contains("lvm") || dmUuid.startsWith("LVM-") -> DeviceMapperType.LVM
                dmName.contains("raid") -> DeviceMapperType.RAID
                dmName.contains("multipath") -> DeviceMapperType.MULTIPATH
                else -> DeviceMapperType.UNKNOWN
            }
            
            val size = File("/sys/block/$deviceName/size").readText().trim().toLong() * 512
            
            DeviceMapperDevice(
                deviceName = deviceName,
                dmName = dmName,
                dmUuid = dmUuid,
                type = dmType,
                size = size,
                slaves = getDeviceSlaves(deviceName)
            )
        } catch (e: Exception) {
            null
        }
    }
    
    private fun getDeviceSlaves(deviceName: String): List<String> {
        return try {
            val slavesDir = File("/sys/block/$deviceName/slaves")
            slavesDir.listFiles()?.map { it.name } ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }
    
    /**
     * Analyze LVM configuration
     */
    fun analyzeLVM(): LVMConfiguration {
        val physicalVolumes = mutableListOf<PhysicalVolume>()
        val volumeGroups = mutableListOf<VolumeGroup>()
        val logicalVolumes = mutableListOf<LogicalVolume>()
        
        try {
            // Use lvdisplay, vgdisplay, pvdisplay commands
            // This is a simplified version - real implementation would parse command output
            
            val pvs = executeCommand("pvs --noheadings --separator=|")
            pvs.lines().forEach { line ->
                val parts = line.trim().split("|")
                if (parts.size >= 6) {
                    physicalVolumes.add(PhysicalVolume(
                        device = parts[0].trim(),
                        volumeGroup = parts[1].trim(),
                        size = parts[4].trim(),
                        free = parts[5].trim()
                    ))
                }
            }
            
            val vgs = executeCommand("vgs --noheadings --separator=|")
            vgs.lines().forEach { line ->
                val parts = line.trim().split("|")
                if (parts.size >= 6) {
                    volumeGroups.add(VolumeGroup(
                        name = parts[0].trim(),
                        physicalVolumes = parts[1].trim().toInt(),
                        logicalVolumes = parts[2].trim().toInt(),
                        size = parts[5].trim()
                    ))
                }
            }
            
            val lvs = executeCommand("lvs --noheadings --separator=|")
            lvs.lines().forEach { line ->
                val parts = line.trim().split("|")
                if (parts.size >= 4) {
                    logicalVolumes.add(LogicalVolume(
                        name = parts[0].trim(),
                        volumeGroup = parts[1].trim(),
                        attributes = parts[2].trim(),
                        size = parts[3].trim()
                    ))
                }
            }
            
        } catch (e: Exception) {
            println("Error analyzing LVM: ${e.message}")
        }
        
        return LVMConfiguration(physicalVolumes, volumeGroups, logicalVolumes)
    }
    
    private fun executeCommand(command: String): String {
        return try {
            val process = ProcessBuilder(*command.split(" ").toTypedArray())
                .redirectErrorStream(true)
                .start()
            
            val result = process.inputStream.bufferedReader().readText()
            process.waitFor()
            result
        } catch (e: Exception) {
            ""
        }
    }
}

enum class DeviceMapperType {
    LVM, CRYPT, RAID, MULTIPATH, UNKNOWN
}

data class DeviceMapperDevice(
    val deviceName: String,
    val dmName: String,
    val dmUuid: String,
    val type: DeviceMapperType,
    val size: Long,
    val slaves: List<String>
)

data class PhysicalVolume(
    val device: String,
    val volumeGroup: String,
    val size: String,
    val free: String
)

data class VolumeGroup(
    val name: String,
    val physicalVolumes: Int,
    val logicalVolumes: Int,
    val size: String
)

data class LogicalVolume(
    val name: String,
    val volumeGroup: String,
    val attributes: String,
    val size: String
)

data class LVMConfiguration(
    val physicalVolumes: List<PhysicalVolume>,
    val volumeGroups: List<VolumeGroup>,
    val logicalVolumes: List<LogicalVolume>
)
```

## 🛠️ Complete Storage Manager Application

Here's the comprehensive storage management and analysis application:

```kotlin
#!/usr/bin/env kotlin

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.*
import java.nio.ByteBuffer
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.*
import kotlinx.serialization.json.*

/**
 * Advanced Storage Manager and Analysis System
 * 
 * Features:
 * - Block device discovery and analysis
 * - Raw storage access and partition table reading
 * - USB storage monitoring and auto-mounting
 * - Device mapper and LVM analysis
 * - udev event monitoring
 * - Storage health monitoring
 * - Comprehensive storage reporting
 */

@Serializable
data class StorageDevice(
    val name: String,
    val devicePath: String,
    val type: DeviceType,
    val size: Long,
    val model: String = "",
    val vendor: String = "",
    val serial: String = "",
    val interface: String = "",
    val isRemovable: Boolean = false,
    val partitions: List<StoragePartition> = emptyList(),
    val healthStatus: HealthStatus = HealthStatus.UNKNOWN
)

@Serializable
data class StoragePartition(
    val number: Int,
    val devicePath: String,
    val type: String,
    val fileSystem: String,
    val size: Long,
    val startSector: Long,
    val isBootable: Boolean = false,
    val isMounted: Boolean = false,
    val mountPoint: String = ""
)

enum class DeviceType {
    HDD, SSD, NVME, USB, SD_CARD, CD_DVD, FLOPPY, UNKNOWN
}

enum class HealthStatus {
    GOOD, WARNING, CRITICAL, UNKNOWN
}

class StorageManager {
    private val devices = ConcurrentHashMap<String, StorageDevice>()
    private val usbMonitor = USBStorageMonitor()
    private val dmAnalyzer = DeviceMapperAnalyzer()
    
    /**
     * Discover all storage devices
     */
    suspend fun discoverStorageDevices(): List<StorageDevice> = withContext(Dispatchers.IO) {
        val discoveredDevices = mutableListOf<StorageDevice>()
        
        try {
            // Read block devices from /proc/partitions
            val blockDevices = parseBlockDevices()
            
            blockDevices.filter { !it.isPartition }.forEach { device ->
                val storageDevice = analyzeStorageDevice(device)
                discoveredDevices.add(storageDevice)
                devices[device.name] = storageDevice
            }
            
        } catch (e: Exception) {
            println("Error discovering storage devices: ${e.message}")
        }
        
        discoveredDevices.sortedBy { it.name }
    }
    
    /**
     * Parse block devices from /proc/partitions
     */
    private suspend fun parseBlockDevices(): List<BlockDevice> = withContext(Dispatchers.IO) {
        val devices = mutableListOf<BlockDevice>()
        
        try {
            File("/proc/partitions").readLines().drop(2).forEach { line ->
                val parts = line.trim().split("\\s+".toRegex())
                if (parts.size >= 4) {
                    devices.add(BlockDevice(
                        name = parts[3],
                        devicePath = "/dev/${parts[3]}",
                        major = parts[0].toInt(),
                        minor = parts[1].toInt(),
                        sizeInBlocks = parts[2].toLong(),
                        sizeInBytes = parts[2].toLong() * 1024
                    ))
                }
            }
        } catch (e: Exception) {
            println("Error parsing block devices: ${e.message}")
        }
        
        devices
    }
    
    /**
     * Analyze individual storage device
     */
    private suspend fun analyzeStorageDevice(blockDevice: BlockDevice): StorageDevice = withContext(Dispatchers.IO) {
        val deviceInfo = getDeviceInfo(blockDevice.name)
        val partitions = analyzePartitions(blockDevice)
        val healthStatus = checkDeviceHealth(blockDevice.name)
        
        StorageDevice(
            name = blockDevice.name,
            devicePath = blockDevice.devicePath,
            type = determineDeviceType(blockDevice.name, deviceInfo),
            size = blockDevice.sizeInBytes,
            model = deviceInfo["model"] ?: "",
            vendor = deviceInfo["vendor"] ?: "",
            serial = deviceInfo["serial"] ?: "",
            interface = deviceInfo["interface"] ?: "",
            isRemovable = deviceInfo["removable"] == "1",
            partitions = partitions,
            healthStatus = healthStatus
        )
    }
    
    /**
     * Get device information from sysfs
     */
    private suspend fun getDeviceInfo(deviceName: String): Map<String, String> = withContext(Dispatchers.IO) {
        val info = mutableMapOf<String, String>()
        
        try {
            val devicePath = "/sys/block/$deviceName"
            
            // Read various device attributes
            val attributes = mapOf(
                "model" to "$devicePath/device/model",
                "vendor" to "$devicePath/device/vendor",
                "serial" to "$devicePath/device/serial",
                "removable" to "$devicePath/removable",
                "rotational" to "$devicePath/queue/rotational"
            )
            
            attributes.forEach { (key, path) ->
                try {
                    val file = File(path)
                    if (file.exists()) {
                        info[key] = file.readText().trim()
                    }
                } catch (e: Exception) {
                    // Ignore missing attributes
                }
            }
            
            // Determine interface type
            val deviceRealPath = File("$devicePath/device").canonicalPath
            info["interface"] = when {
                deviceRealPath.contains("usb") -> "USB"
                deviceRealPath.contains("ata") -> "SATA"
                deviceRealPath.contains("nvme") -> "NVMe"
                deviceRealPath.contains("mmc") -> "MMC"
                else -> "Unknown"
            }
            
        } catch (e: Exception) {
            println("Error getting device info for $deviceName: ${e.message}")
        }
        
        info
    }
    
    /**
     * Determine device type based on characteristics
     */
    private fun determineDeviceType(deviceName: String, deviceInfo: Map<String, String>): DeviceType {
        return when {
            deviceInfo["interface"] == "USB" && deviceInfo["removable"] == "1" -> DeviceType.USB
            deviceInfo["interface"] == "NVMe" -> DeviceType.NVME
            deviceInfo["interface"] == "MMC" -> DeviceType.SD_CARD
            deviceInfo["rotational"] == "0" -> DeviceType.SSD
            deviceInfo["rotational"] == "1" -> DeviceType.HDD
            deviceName.startsWith("sr") -> DeviceType.CD_DVD
            deviceName.startsWith("fd") -> DeviceType.FLOPPY
            else -> DeviceType.UNKNOWN
        }
    }
    
    /**
     * Analyze partition table and partitions
     */
    private suspend fun analyzePartitions(device: BlockDevice): List<StoragePartition> = withContext(Dispatchers.IO) {
        val partitions = mutableListOf<StoragePartition>()
        
        try {
            val reader = RawStorageReader(device.devicePath)
            val mbr = reader.readMBR()
            
            if (mbr != null && mbr.isValid()) {
                mbr.partitions.forEachIndexed { index, partition ->
                    if (partition.isActive()) {
                        val partitionDevice = "${device.devicePath}${index + 1}"
                        val mountInfo = getMountInfo(partitionDevice)
                        
                        partitions.add(StoragePartition(
                            number = index + 1,
                            devicePath = partitionDevice,
                            type = partition.getPartitionType().description,
                            fileSystem = detectFileSystem(partitionDevice),
                            size = partition.sizeInSectors.toLong() * 512,
                            startSector = partition.startLBA.toLong(),
                            isBootable = partition.isBootable(),
                            isMounted = mountInfo.first,
                            mountPoint = mountInfo.second
                        ))
                    }
                }
            }
            
        } catch (e: Exception) {
            println("Error analyzing partitions for ${device.name}: ${e.message}")
        }
        
        partitions
    }
    
    /**
     * Detect file system type using blkid
     */
    private suspend fun detectFileSystem(devicePath: String): String = withContext(Dispatchers.IO) {
        return try {
            val result = executeCommand("blkid -o value -s TYPE $devicePath")
            result.ifEmpty { "Unknown" }
        } catch (e: Exception) {
            "Unknown"
        }
    }
    
    /**
     * Get mount information for a device
     */
    private suspend fun getMountInfo(devicePath: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        return try {
            val mounts = File("/proc/mounts").readLines()
            val mountLine = mounts.find { it.startsWith(devicePath) }
            
            if (mountLine != null) {
                val parts = mountLine.split(" ")
                if (parts.size >= 2) {
                    Pair(true, parts[1])
                } else {
                    Pair(false, "")
                }
            } else {
                Pair(false, "")
            }
        } catch (e: Exception) {
            Pair(false, "")
        }
    }
    
    /**
     * Check device health using SMART data
     */
    private suspend fun checkDeviceHealth(deviceName: String): HealthStatus = withContext(Dispatchers.IO) {
        return try {
            // Try to get SMART data using smartctl
            val smartOutput = executeCommand("smartctl -H /dev/$deviceName")
            
            when {
                smartOutput.contains("PASSED") -> HealthStatus.GOOD
                smartOutput.contains("FAILED") -> HealthStatus.CRITICAL
                smartOutput.contains("WARNING") -> HealthStatus.WARNING
                else -> HealthStatus.UNKNOWN
            }
        } catch (e: Exception) {
            HealthStatus.UNKNOWN
        }
    }
    
    /**
     * Monitor storage events
     */
    fun storageEventFlow(): Flow<StorageEvent> = flow {
        // Monitor USB events
        launch {
            usbMonitor.usbStorageEvents().collect { usbEvent ->
                emit(StorageEvent(
                    type = when (usbEvent.type) {
                        EventType.CONNECTED -> StorageEventType.DEVICE_ADDED
                        EventType.DISCONNECTED -> StorageEventType.DEVICE_REMOVED
                        else -> StorageEventType.DEVICE_CHANGED
                    },
                    deviceName = usbEvent.device.name,
                    description = "USB storage ${usbEvent.type.name.lowercase()}",
                    timestamp = usbEvent.timestamp
                ))
            }
        }
        
        // Monitor device mapper changes
        launch {
            while (true) {
                try {
                    val currentDmDevices = dmAnalyzer.analyzeDeviceMapper()
                    // Compare with previous state and emit changes
                    // This is simplified - real implementation would track state changes
                    
                } catch (e: Exception) {
                    println("Error monitoring device mapper: ${e.message}")
                }
                delay(5000)
            }
        }
    }.flowOn(Dispatchers.IO)
    
    /**
     * Create comprehensive storage report
     */
    suspend fun generateStorageReport(): StorageReport = withContext(Dispatchers.IO) {
        val allDevices = discoverStorageDevices()
        val dmDevices = dmAnalyzer.analyzeDeviceMapper()
        val lvmConfig = dmAnalyzer.analyzeLVM()
        
        val totalCapacity = allDevices.sumOf { it.size }
        val totalPartitions = allDevices.sumOf { it.partitions.size }
        val mountedPartitions = allDevices.flatMap { it.partitions }.count { it.isMounted }
        
        val healthSummary = allDevices.groupingBy { it.healthStatus }.eachCount()
        
        StorageReport(
            timestamp = LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME),
            deviceCount = allDevices.size,
            totalCapacity = totalCapacity,
            devices = allDevices,
            partitionCount = totalPartitions,
            mountedPartitions = mountedPartitions,
            deviceMapperDevices = dmDevices,
            lvmConfiguration = lvmConfig,
            healthSummary = healthSummary
        )
    }
    
    /**
     * Execute system command
     */
    private suspend fun executeCommand(command: String): String = withContext(Dispatchers.IO) {
        return try {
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
     * Get all discovered devices
     */
    fun getAllDevices(): List<StorageDevice> = devices.values.toList()
    
    /**
     * Get device by name
     */
    fun getDevice(name: String): StorageDevice? = devices[name]
    
    /**
     * Export storage information to JSON
     */
    suspend fun exportToJson(filename: String) = withContext(Dispatchers.IO) {
        try {
            val report = generateStorageReport()
            File(filename).writeText(Json.encodeToString(report))
            println("Storage report exported to $filename")
        } catch (e: Exception) {
            println("Failed to export storage report: ${e.message}")
        }
    }
}

enum class StorageEventType {
    DEVICE_ADDED, DEVICE_REMOVED, DEVICE_CHANGED, PARTITION_MOUNTED, PARTITION_UNMOUNTED
}

data class StorageEvent(
    val type: StorageEventType,
    val deviceName: String,
    val description: String,
    val timestamp: LocalDateTime
)

@Serializable
data class StorageReport(
    val timestamp: String,
    val deviceCount: Int,
    val totalCapacity: Long,
    val devices: List<StorageDevice>,
    val partitionCount: Int,
    val mountedPartitions: Int,
    val deviceMapperDevices: List<DeviceMapperDevice>,
    val lvmConfiguration: LVMConfiguration,
    val healthSummary: Map<HealthStatus, Int>
)

/**
 * Storage Manager Dashboard
 */
class StorageManagerDashboard {
    private val storageManager = StorageManager()
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    
    suspend fun start() {
        println("💾 Advanced Storage Manager Dashboard")
        println("═══════════════════════════════════════")
        
        // Initial discovery
        storageManager.discoverStorageDevices()
        
        // Start event monitoring
        scope.launch {
            storageManager.storageEventFlow()
                .catch { e -> println("Storage event monitoring error: ${e.message}") }
                .collect { event ->
                    println("📢 ${event.description} at ${event.timestamp}")
                }
        }
        
        // Start dashboard loop
        runDashboard()
    }
    
    private suspend fun runDashboard() {
        while (true) {
            displayDashboard()
            delay(5000) // Update every 5 seconds
        }
    }
    
    private suspend fun displayDashboard() {
        print("\u001b[2J\u001b[H") // Clear screen
        
        println("╔════════════════════════════════════════════════════════════════════════════════╗")
        println("║                            Storage Manager Dashboard                            ║")
        println("╚════════════════════════════════════════════════════════════════════════════════╝")
        println()
        
        // Storage Devices Overview
        println("💽 Storage Devices:")
        println("┌─────────────┬──────────────┬─────────────┬─────────────┬─────────────┬──────────────┐")
        println("│ Device      │ Type         │ Size        │ Interface   │ Health      │ Partitions   │")
        println("├─────────────┼──────────────┼─────────────┼─────────────┼─────────────┼──────────────┤")
        
        storageManager.getAllDevices().forEach { device ->
            printf("│ %-11s │ %-12s │ %-11s │ %-11s │ %-11s │ %12d │\n",
                device.name.take(11),
                device.type.name.take(12),
                formatBytes(device.size).take(11),
                device.interface.take(11),
                device.healthStatus.name.take(11),
                device.partitions.size
            )
        }
        println("└─────────────┴──────────────┴─────────────┴─────────────┴─────────────┴──────────────┘")
        println()
        
        // Partition Information
        val allPartitions = storageManager.getAllDevices().flatMap { device ->
            device.partitions.map { partition -> device.name to partition }
        }
        
        if (allPartitions.isNotEmpty()) {
            println("🗂️  Partitions:")
            println("┌─────────────────┬───────────┬─────────────┬─────────────┬─────────────────────┐")
            println("│ Device          │ Type      │ Filesystem  │ Size        │ Mount Point         │")
            println("├─────────────────┼───────────┼─────────────┼─────────────┼─────────────────────┤")
            
            allPartitions.take(10).forEach { (deviceName, partition) ->
                val partitionName = "${deviceName}${partition.number}"
                val mountStatus = if (partition.isMounted) partition.mountPoint else "Not mounted"
                
                printf("│ %-15s │ %-9s │ %-11s │ %-11s │ %-19s │\n",
                    partitionName.take(15),
                    partition.type.take(9),
                    partition.fileSystem.take(11),
                    formatBytes(partition.size).take(11),
                    mountStatus.take(19)
                )
            }
            println("└─────────────────┴───────────┴─────────────┴─────────────┴─────────────────────┘")
            println()
        }
        
        // Storage Summary
        val totalStorage = storageManager.getAllDevices().sumOf { it.size }
        val totalPartitions = allPartitions.size
        val mountedPartitions = allPartitions.count { it.second.isMounted }
        
        println("📊 Summary:")
        println("  Total Storage: ${formatBytes(totalStorage)}")
        println("  Devices: ${storageManager.getAllDevices().size}")
        println("  Partitions: $totalPartitions ($mountedPartitions mounted)")
        println()
        println("🎛️  Controls: [S] Scan Devices | [A] Analyze USB | [R] Generate Report | [Q] Quit")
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
        println("🛑 Storage monitoring stopped")
    }
}

/**
 * Main application entry point
 */
fun main() = runBlocking {
    val dashboard = StorageManagerDashboard()
    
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

### Quiz 1: Block vs Character Devices (15 Questions)

1. **What is the fundamental difference between block and character devices?**
   - A) Block devices are faster than character devices
   - B) Block devices provide random access, character devices provide sequential access
   - C) Block devices are hardware, character devices are software
   - D) There is no difference
   - **Answer**: B

2. **Which of the following is a block device?**
   - A) `/dev/ttyS0`
   - B) `/dev/mouse0`
   - C) `/dev/sda`
   - D) `/dev/dsp`
   - **Answer**: C

3. **What does the first character 'b' in `brw-rw----` indicate?**
   - A) Binary file
   - B) Block device
   - C) Backup file
   - D) Boot device
   - **Answer**: B

4. **What is the typical block size for traditional hard drives?**
   - A) 256 bytes
   - B) 512 bytes
   - C) 1024 bytes
   - D) 2048 bytes
   - **Answer**: B

5. **Which type of device typically supports file systems?**
   - A) Character devices only
   - B) Block devices only
   - C) Both block and character devices
   - D) Neither type
   - **Answer**: B

6. **What do major numbers identify in device files?**
   - A) Device size
   - B) Device driver
   - C) Device speed
   - D) Device manufacturer
   - **Answer**: B

7. **What do minor numbers identify in device files?**
   - A) Device driver version
   - B) Specific device instance
   - C) Device capacity
   - D) Device interface type
   - **Answer**: B

8. **Which command shows device major and minor numbers?**
   - A) `ls -l /dev/`
   - B) `cat /proc/devices`
   - C) `lsblk`
   - D) All of the above
   - **Answer**: D

9. **What is the major number for SCSI disks?**
   - A) 3
   - B) 8
   - C) 11
   - D) 253
   - **Answer**: B

10. **Which file contains information about partitions?**
    - A) `/proc/partitions`
    - B) `/proc/devices`
    - C) `/proc/diskstats`
    - D) `/proc/mounts`
    - **Answer**: A

11. **What does buffered I/O mean for block devices?**
    - A) Data is compressed before writing
    - B) Kernel caches data for performance
    - C) Data is encrypted automatically
    - D) Data is transmitted in buffers
    - **Answer**: B

12. **Which device type is `/dev/nvme0n1`?**
    - A) Character device
    - B) Block device
    - C) Socket
    - D) Pipe
    - **Answer**: B

13. **What happens when you write to a character device?**
    - A) Data is buffered by the kernel
    - B) Data goes directly to the device
    - C) Data is compressed first
    - D) Data is cached for later writing
    - **Answer**: B

14. **Which devices typically have random access capability?**
    - A) Serial ports
    - B) Network interfaces
    - C) Storage devices
    - D) Audio devices
    - **Answer**: C

15. **What is the purpose of device mapper devices?**
    - A) Map network addresses
    - B) Provide virtual block devices
    - C) Map memory addresses
    - D) Create device aliases
    - **Answer**: B

### Quiz 2: Raw Storage Access and Partition Tables (18 Questions)

16. **What is a Master Boot Record (MBR)?**
    - A) A file system type
    - B) The first sector of a disk containing boot code and partition table
    - C) A device driver
    - D) A backup mechanism
    - **Answer**: B

17. **How many primary partitions can an MBR support?**
    - A) 2
    - B) 4
    - C) 8
    - D) 16
    - **Answer**: B

18. **What is the MBR signature?**
    - A) 0x55AA
    - B) 0xAA55
    - C) 0xFF00
    - D) 0x0000
    - **Answer**: B

19. **At which sector is the MBR located?**
    - A) Sector 0
    - B) Sector 1
    - C) Sector 2
    - D) Sector 63
    - **Answer**: A

20. **What does LBA stand for?**
    - A) Logical Block Array
    - B) Logical Block Addressing
    - C) Linear Block Access
    - D) Local Block Allocation
    - **Answer**: B

21. **What is the maximum disk size that MBR can handle?**
    - A) 1 TB
    - B) 2 TB
    - C) 4 TB
    - D) 8 TB
    - **Answer**: B

22. **What is GPT?**
    - A) GNU Partition Table
    - B) Generic Partition Type
    - C) GUID Partition Table
    - D) Global Partition Tool
    - **Answer**: C

23. **How many partitions can GPT support?**
    - A) 4
    - B) 16
    - C) 64
    - D) 128
    - **Answer**: D

24. **What is the partition type code for Linux in MBR?**
    - A) 0x07
    - B) 0x82
    - C) 0x83
    - D) 0x8E
    - **Answer**: C

25. **What is the partition type code for Linux swap?**
    - A) 0x82
    - B) 0x83
    - C) 0x8E
    - D) 0x0B
    - **Answer**: A

26. **Where is the ext2/3/4 superblock typically located?**
    - A) Sector 0
    - B) Sector 1
    - C) Byte offset 1024
    - D) Byte offset 2048
    - **Answer**: C

27. **What is the ext filesystem magic number?**
    - A) 0xAA55
    - B) 0xEF53
    - C) 0x5346
    - D) 0x4D5A
    - **Answer**: B

28. **What does CHS addressing stand for?**
    - A) Cylinder-Head-Sector
    - B) Cache-Hash-Storage
    - C) Cluster-Hash-System
    - D) Control-Header-Sync
    - **Answer**: A

29. **Why is LBA preferred over CHS?**
    - A) LBA is faster
    - B) LBA supports larger disks
    - C) LBA is more secure
    - D) LBA uses less space
    - **Answer**: B

30. **What is the typical sector size for modern SSDs?**
    - A) 512 bytes
    - B) 1024 bytes
    - C) 2048 bytes
    - D) 4096 bytes
    - **Answer**: D

31. **Which partition is typically marked as bootable?**
    - A) The largest partition
    - B) The first partition
    - C) The partition containing the operating system
    - D) The last partition
    - **Answer**: C

32. **What does a partition table entry contain?**
    - A) File system type only
    - B) Start and end locations, type, and status
    - C) File names and sizes
    - D) User permissions
    - **Answer**: B

33. **What happens when you read sector 0 of a disk?**
    - A) You get file system metadata
    - B) You get the MBR or GPT header
    - C) You get user data
    - D) You get an error
    - **Answer**: B

### Quiz 3: USB Storage and Device Management (12 Questions)

34. **What is the USB mass storage device class code?**
    - A) 0x03
    - B) 0x08
    - C) 0x09
    - D) 0x0A
    - **Answer**: B

35. **Where can you find USB device information in Linux?**
    - A) `/proc/usb/devices`
    - B) `/sys/bus/usb/devices`
    - C) Both A and B
    - D) `/dev/usb`
    - **Answer**: C

36. **What does the `idVendor` field identify?**
    - A) Product model
    - B) Device serial number
    - C) Manufacturer
    - D) USB version
    - **Answer**: C

37. **What does the `idProduct` field identify?**
    - A) Manufacturer
    - B) Specific product model
    - C) USB speed
    - D) Device class
    - **Answer**: B

38. **Which command lists connected USB devices?**
    - A) `lsusb`
    - B) `lspci`
    - C) `lsmod`
    - D) `lsblk`
    - **Answer**: A

39. **What is the purpose of udev?**
    - A) USB driver management
    - B) Device node creation and management
    - C) User account management
    - D) Network device configuration
    - **Answer**: B

40. **Where are udev rules typically stored?**
    - A) `/etc/udev/`
    - B) `/usr/lib/udev/`
    - C) `/etc/udev/rules.d/`
    - D) All of the above
    - **Answer**: D

41. **What does the ACTION=="add" condition match?**
    - A) Device removal events
    - B) Device addition events
    - C) Device modification events
    - D) All device events
    - **Answer**: B

42. **Which udev command monitors device events in real-time?**
    - A) `udevadm info`
    - B) `udevadm monitor`
    - C) `udevadm control`
    - D) `udevadm test`
    - **Answer**: B

43. **What does the KERNEL=="sd[a-z]" pattern match?**
    - A) All SCSI devices
    - B) SCSI disk devices (sda, sdb, etc.)
    - C) SCSI partition devices
    - D) Network devices
    - **Answer**: B

44. **What is the purpose of the RUN+= action in udev rules?**
    - A) Start a service
    - B) Execute a command or script
    - C) Create a device node
    - D) Set device permissions
    - **Answer**: B

45. **How can you reload udev rules without rebooting?**
    - A) `udevadm control --reload`
    - B) `systemctl restart udev`
    - C) `service udev restart`
    - D) All of the above
    - **Answer**: A

### Quiz 4: Advanced Storage Concepts (15 Questions)

46. **What does LVM stand for?**
    - A) Linux Volume Manager
    - B) Logical Volume Manager
    - C) Large Volume Management
    - D) Local Volume Mapping
    - **Answer**: B

47. **What are the three main components of LVM?**
    - A) Disks, partitions, filesystems
    - B) Physical Volumes, Volume Groups, Logical Volumes
    - C) Primary, extended, logical
    - D) Block, character, special
    - **Answer**: B

48. **What is a Physical Volume (PV) in LVM?**
    - A) A virtual disk
    - B) A physical disk or partition used by LVM
    - C) A file system type
    - D) A RAID configuration
    - **Answer**: B

49. **What command creates a Physical Volume?**
    - A) `lvcreate`
    - B) `vgcreate`
    - C) `pvcreate`
    - D) `mkfs`
    - **Answer**: C

50. **What is device mapper?**
    - A) A file system
    - B) A kernel framework for mapping block devices
    - C) A partition table type
    - D) A USB protocol
    - **Answer**: B

51. **Which device mapper target provides encryption?**
    - A) linear
    - B) striped
    - C) crypt
    - D) snapshot
    - **Answer**: C

52. **What does RAID 0 provide?**
    - A) Data redundancy
    - B) Performance improvement through striping
    - C) Error correction
    - D) Data compression
    - **Answer**: B

53. **What does RAID 1 provide?**
    - A) Performance improvement
    - B) Data mirroring/redundancy
    - C) Data compression
    - D) Load balancing
    - **Answer**: B

54. **What is the minimum number of disks required for RAID 5?**
    - A) 2
    - B) 3
    - C) 4
    - D) 5
    - **Answer**: B

55. **What does LUKS provide?**
    - A) File compression
    - B) Disk encryption
    - C) Network access
    - D) Performance monitoring
    - **Answer**: B

56. **Which command shows LVM logical volumes?**
    - A) `pvs`
    - B) `vgs`
    - C) `lvs`
    - D) `lsblk`
    - **Answer**: C

57. **What is a snapshot in LVM?**
    - A) A backup copy
    - B) A point-in-time copy of a logical volume
    - C) A compressed archive
    - D) A performance measurement
    - **Answer**: B

58. **What does multipath provide?**
    - A) Multiple file systems
    - B) Multiple paths to the same storage device
    - C) Multiple users access
    - D) Multiple RAID levels
    - **Answer**: B

59. **Which directory contains device mapper devices?**
    - A) `/dev/dm/`
    - B) `/dev/mapper/`
    - C) `/sys/dm/`
    - D) `/proc/dm/`
    - **Answer**: B

60. **What is the purpose of the device-mapper target 'linear'?**
    - A) Provide encryption
    - B) Map a range of sectors linearly
    - C) Create RAID arrays
    - D) Compress data
    - **Answer**: B

### Quiz 5: Storage Monitoring and Troubleshooting (10 Questions)

61. **Which file shows disk I/O statistics?**
    - A) `/proc/diskstats`
    - B) `/proc/meminfo`
    - C) `/proc/cpuinfo`
    - D) `/proc/version`
    - **Answer**: A

62. **What does SMART stand for?**
    - A) Simple Monitoring and Reporting Technology
    - B) Self-Monitoring, Analysis and Reporting Technology
    - C) Storage Management and Recovery Tool
    - D) System Management and Response Technology
    - **Answer**: B

63. **Which tool can display SMART information?**
    - A) `fdisk`
    - B) `smartctl`
    - C) `lsblk`
    - D) `mount`
    - **Answer**: B

64. **What does a high number of read errors indicate?**
    - A) Good disk health
    - B) Potential disk failure
    - C) Fast disk performance
    - D) Low disk usage
    - **Answer**: B

65. **Which command shows block device hierarchy?**
    - A) `lsblk`
    - B) `fdisk -l`
    - C) `blkid`
    - D) `df -h`
    - **Answer**: A

66. **What does `blkid` command do?**
    - A) Lists block devices
    - B) Shows file system information
    - C) Creates partitions
    - D) Mounts devices
    - **Answer**: B

67. **How can you monitor real-time disk activity?**
    - A) `top`
    - B) `iotop`
    - C) `htop`
    - D) `ps`
    - **Answer**: B

68. **What indicates high disk utilization?**
    - A) High CPU usage
    - B) High memory usage
    - C) High iowait percentage
    - D) High network usage
    - **Answer**: C

69. **Which parameter shows average disk queue length?**
    - A) avgqu-sz
    - B) await
    - C) svctm
    - D) util%
    - **Answer**: A

70. **What should you do if a disk shows SMART errors?**
    - A) Ignore them
    - B) Backup data and replace the disk
    - C) Format the disk
    - D) Restart the system
    - **Answer**: B

## 🚀 Advanced Challenges

### Challenge 1: Custom Partition Manager

Build a comprehensive partition management tool that:

- Reads and modifies partition tables safely
- Supports both MBR and GPT partition tables
- Provides partition resizing capabilities
- Implements safe partition operations with undo
- Handles edge cases and error recovery

### Challenge 2: Storage Health Monitor

Create a real-time storage health monitoring system that:

- Continuously monitors SMART data for all drives
- Predicts drive failures using machine learning
- Sends alerts before critical failures
- Maintains historical health data
- Provides wear leveling analysis for SSDs

### Challenge 3: Encrypted Storage Manager

Implement a secure storage management system that:

- Creates and manages LUKS encrypted volumes
- Supports key escrow and recovery
- Implements secure key derivation
- Provides encrypted backup mechanisms
- Handles multiple encryption layers

### Challenge 4: Performance Optimization Tool

Build a storage performance analysis and optimization tool that:

- Analyzes I/O patterns and bottlenecks
- Recommends optimal file system settings
- Implements intelligent caching strategies
- Provides benchmark and tuning capabilities
- Optimizes for different workload patterns

## 🎓 Summary and Next Steps

You've built a comprehensive storage management system that demonstrates:

- **Deep understanding** of block vs character devices and storage architecture
- **Raw storage access** techniques for direct device manipulation
- **Advanced partition analysis** and management capabilities
- **USB storage monitoring** and automated device handling
- **udev integration** for dynamic device management
- **Modern storage concepts** including LVM, RAID, and encryption

**Key Accomplishments**:

- Built a complete storage discovery and analysis engine
- Implemented raw sector reading and partition table parsing
- Created USB hotplug monitoring with automatic analysis
- Developed comprehensive storage health monitoring
- Learned advanced storage virtualization concepts

**Next**: The Capstone Project will bring together all the concepts from Lessons 1-8 to build a Universal Device Monitor that demonstrates the complete hardware-software interaction stack.
