import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap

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

                devices.add(
                    BlockDevice(
                        name = name,
                        devicePath = "/dev/$name",
                        major = major,
                        minor = minor,
                        sizeInBlocks = blocks,
                        sizeInBytes = blocks * 1024 // /proc/partitions uses 1KB blocks
                    )
                )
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
            sizeInSectors = ByteBuffer.wrap(partitionData.sliceArray(12..15))
                .order(java.nio.ByteOrder.LITTLE_ENDIAN).int
        )

        partitions.add(partition)
    }

    // Boot signature at bytes 510-511
    val signature = ((mbrData[511].toInt() and 0xFF) shl 8) or (mbrData[510].toInt() and 0xFF)

    return MasterBootRecord(bootCode, partitions, signature)
}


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
                    device.name.matches("nvme\\d+n\\d+".toRegex())
                ) {

                    val usbInfo = getUSBDeviceInfo(device.name)
                    if (usbInfo != null) {
                        emit(
                            USBStorageEvent(
                                type = EventType.CONNECTED,
                                device = device,
                                usbInfo = usbInfo,
                                timestamp = LocalDateTime.now()
                            )
                        )
                    }
                }
            }

            // Detect removed devices
            val removedDevices = previousDevices - currentDevices
            removedDevices.forEach { device ->
                emit(
                    USBStorageEvent(
                        type = EventType.DISCONNECTED,
                        device = device,
                        usbInfo = null,
                        timestamp = LocalDateTime.now()
                    )
                )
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
                    devices.add(
                        BlockDevice(
                            name = parts[3],
                            devicePath = "/dev/${parts[3]}",
                            major = parts[0].toInt(),
                            minor = parts[1].toInt(),
                            sizeInBlocks = parts[2].toLong(),
                            sizeInBytes = parts[2].toLong() * 1024
                        )
                    )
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
            val classFile = File("/sys/block/$deviceName/device/bintfaceClass")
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

                    partitions.add(
                        PartitionAnalysis(
                            partitionNumber = partitions.size + 1,
                            type = partition.getPartitionType(),
                            fileSystemType = fsType,
                            startSector = partition.startLBA.toLong(),
                            sizeInSectors = partition.sizeInSectors.toLong(),
                            sizeInBytes = partition.sizeInSectors.toLong() * 512,
                            isBootable = partition.isBootable()
                        )
                    )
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
                    physicalVolumes.add(
                        PhysicalVolume(
                            device = parts[0].trim(),
                            volumeGroup = parts[1].trim(),
                            size = parts[4].trim(),
                            free = parts[5].trim()
                        )
                    )
                }
            }

            val vgs = executeCommand("vgs --noheadings --separator=|")
            vgs.lines().forEach { line ->
                val parts = line.trim().split("|")
                if (parts.size >= 6) {
                    volumeGroups.add(
                        VolumeGroup(
                            name = parts[0].trim(),
                            physicalVolumes = parts[1].trim().toInt(),
                            logicalVolumes = parts[2].trim().toInt(),
                            size = parts[5].trim()
                        )
                    )
                }
            }

            val lvs = executeCommand("lvs --noheadings --separator=|")
            lvs.lines().forEach { line ->
                val parts = line.trim().split("|")
                if (parts.size >= 4) {
                    logicalVolumes.add(
                        LogicalVolume(
                            name = parts[0].trim(),
                            volumeGroup = parts[1].trim(),
                            attributes = parts[2].trim(),
                            size = parts[3].trim()
                        )
                    )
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


@Serializable
data class StorageDevice(
    val name: String,
    val devicePath: String,
    val type: DeviceType,
    val size: Long,
    val model: String = "",
    val vendor: String = "",
    val serial: String = "",
    val intface: String = "",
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
                    devices.add(
                        BlockDevice(
                            name = parts[3],
                            devicePath = "/dev/${parts[3]}",
                            major = parts[0].toInt(),
                            minor = parts[1].toInt(),
                            sizeInBlocks = parts[2].toLong(),
                            sizeInBytes = parts[2].toLong() * 1024
                        )
                    )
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
            intface = deviceInfo["intface"] ?: "",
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

            // Determine intface type
            val deviceRealPath = File("$devicePath/device").canonicalPath
            info["intface"] = when {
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
            deviceInfo["intface"] == "USB" && deviceInfo["removable"] == "1" -> DeviceType.USB
            deviceInfo["intface"] == "NVMe" -> DeviceType.NVME
            deviceInfo["intface"] == "MMC" -> DeviceType.SD_CARD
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
                    println("$index $partition")
                    if (partition.isActive()) {
                        val partitionDevice = "${device.devicePath}${index + 1}"
                        val mountInfo = getMountInfo(partitionDevice)

                        partitions.add(
                            StoragePartition(
                                number = index + 1,
                                devicePath = partitionDevice,
                                type = partition.getPartitionType().description,
                                fileSystem = detectFileSystem(partitionDevice),
                                size = partition.sizeInSectors.toLong() * 512,
                                startSector = partition.startLBA.toLong(),
                                isBootable = partition.isBootable(),
                                isMounted = mountInfo.first,
                                mountPoint = mountInfo.second
                            )
                        )
                        println(partitions)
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
        return@withContext try {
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
        return@withContext try {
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
        return@withContext try {
            // Try to get SMART data using smartctl
            val smartOutput = executeCommand("smartctl -H /dev/$deviceName")

            when {
                smartOutput.contains("OK") -> HealthStatus.GOOD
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
    fun storageEventFlow(): Flow<StorageEvent> = flow<StorageEvent> {
        // Monitor USB events
        usbMonitor.usbStorageEvents().collect { usbEvent ->
            emit(
                StorageEvent(
                    type = when (usbEvent.type) {
                        EventType.CONNECTED -> StorageEventType.DEVICE_ADDED
                        EventType.DISCONNECTED -> StorageEventType.DEVICE_REMOVED
                        else -> StorageEventType.DEVICE_CHANGED
                    },
                    deviceName = usbEvent.device.name,
                    description = "USB storage ${usbEvent.type.name.lowercase()}",
                    timestamp = usbEvent.timestamp
                )
            )
        }

        // Monitor device mapper changes
//        while (true) {
//            try {
//                dmAnalyzer.analyzeDeviceMapper()
//                // Compare with previous state and emit changes
//                // This is simplified - real implementation would track state changes
//
//            } catch (e: Exception) {
//                println("Error monitoring device mapper: ${e.message}")
//            }
//            delay(5000)
//        }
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
        return@withContext try {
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
        println("║                            Storage Manager Dashboard                           ║")
        println("╚════════════════════════════════════════════════════════════════════════════════╝")
        println()

        // Storage Devices Overview
        println("💽 Storage Devices:")
        println("┌─────────────┬──────────────┬─────────────┬─────────────┬─────────────┬──────────────┐")
        println("│ Device      │ Type         │ Size        │ interface   │ Health      │ Partitions   │")
        println("├─────────────┼──────────────┼─────────────┼─────────────┼─────────────┼──────────────┤")

        storageManager.getAllDevices().forEach { device ->
            printf(
                "│ %-11s │ %-12s │ %-11s │ %-11s │ %-11s │ %12d │\n",
                device.name.take(11),
                device.type.name.take(12),
                formatBytes(device.size).take(11),
                device.intface.take(11),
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

                printf(
                    "│ %-15s │ %-9s │ %-11s │ %-11s │ %-19s │\n",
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
