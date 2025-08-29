# 📘 Lesson 6 – Audio I/O and Bluetooth

## 🎯 Learning Objectives

By the end of this lesson, you will:

- **Master** the *Linux audio architecture*, understanding how ALSA, PulseAudio, and PipeWire orchestrate sound flow from applications to hardware, like a conductor directing a digital symphony.
- **Harness** *audio I/O programming* with Kotlin to capture microphone input, process audio streams, and visualize waveforms in real-time, transforming your computer into a digital recording studio.
- **Build** sophisticated *Bluetooth audio applications* that discover, connect to, and stream audio to wireless devices, creating seamless wireless audio experiences.
- **Implement** *real-time audio processing* with low-latency patterns, handling audio buffers, sample rates, and format conversions like a professional audio engineer.
- **Explore** *Bluetooth protocols* (A2DP, HSP, HFP) and audio codecs (SBC, AAC, aptX), understanding how wireless audio maintains quality and synchronization.
- **Apply** *reactive programming patterns* to audio streams, creating responsive audio applications that handle device connections, disconnections, and audio quality adaptations.

## 🔗 Building on Previous Lessons

- **Lesson 1**: You explored the *system-hardware interface*, learning how devices appear in `/dev`, `/proc`, and `/sys`, and how software communicates with hardware through the kernel.
- **Lesson 2**: You mastered *file descriptors* and I/O patterns, understanding how programs interact with device files and handle blocking vs non-blocking operations.
- **Lesson 3**: You wielded *Kotlin Coroutines* and *Flows* to build reactive system monitors, handling asynchronous operations with elegant concurrency patterns.
- **Lesson 4**: You created *reactive file system watchers* that respond to real-time changes, using structured concurrency and error handling.
- **Lesson 5**: You built *network device management* systems that monitor interfaces, scan Wi-Fi, and handle network state changes dynamically.

**Lesson 6** extends these foundations into the audio realm, where timing is critical, latency matters, and wireless protocols add complexity. You'll discover how audio data flows through multiple layers of software and hardware, requiring precise synchronization and buffer management to deliver smooth, glitch-free audio experiences.

## 🧠 Core Concepts

### 1. Linux Audio Architecture: The Sound Stack

**Definition**: The *Linux audio architecture* is a multi-layered system that routes audio from applications to hardware, providing abstraction layers for different use cases. Think of it as a sophisticated plumbing system where audio data flows through various pipes, valves, and processing stations before reaching your speakers.

**Analogy**: Imagine a concert hall's audio system. Applications are like performers on stage, ALSA is the basic electrical wiring, PulseAudio/PipeWire are the professional mixing boards, and your speakers are the final audience. Each layer adds capabilities—mixing, effects, routing—while maintaining the flow from source to destination.

**The Audio Stack Layers**:

```
┌─────────────────┐
│   Applications  │ ← Media players, games, VoIP
│   (JACK apps)   │   (Firefox, VLC, Discord)
└─────────┬───────┘
          │ Audio APIs
┌─────────▼───────┐
│   PipeWire      │ ← Modern audio server
│  (or PulseAudio)│   (mixing, routing, effects)
└─────────┬───────┘
          │ ALSA API
┌─────────▼───────┐
│      ALSA       │ ← Kernel audio subsystem
│   (Advanced     │   (hardware abstraction)
│ Linux Sound     │
│ Architecture)   │
└─────────┬───────┘
          │ Driver Interface
┌─────────▼───────┐
│  Audio Drivers  │ ← Hardware-specific drivers
│  (snd_hda_intel,│   (Intel HDA, USB Audio,
│   snd_usb_audio)│    Bluetooth, etc.)
└─────────┬───────┘
          │ Hardware Protocol
┌─────────▼───────┐
│ Audio Hardware  │ ← Physical devices
│ (Sound cards,   │   (Built-in audio, USB
│  USB devices,   │    headsets, Bluetooth
│  Bluetooth)     │    speakers, etc.)
└─────────────────┘
```

#### ALSA (Advanced Linux Sound Architecture)

**Definition**: *ALSA* is the kernel-level audio subsystem that provides direct hardware access and basic audio functionality. It's the foundation layer that all other audio systems build upon.

**Key Components**:

- **PCM (Pulse Code Modulation)**: Digital audio data format and API
- **Mixer**: Volume and audio routing controls
- **Sequencer**: MIDI event handling
- **Drivers**: Hardware-specific code for different audio devices

**ALSA Device Naming**:

```bash
# Hardware devices
/dev/snd/pcmC0D0p    # Card 0, Device 0, Playback
/dev/snd/pcmC0D0c    # Card 0, Device 0, Capture
/dev/snd/controlC0   # Card 0, Control interface
/dev/snd/mixer       # Global mixer interface

# ALSA device names
hw:0,0              # Hardware device, card 0, device 0
plughw:0,0          # Hardware device with format conversion
default             # System default device
```

#### PulseAudio: The User-Space Audio Server

**Definition**: *PulseAudio* is a user-space audio server that provides advanced features like per-application volume control, audio routing, network audio, and device hotplugging support.

**Key Features**:

- **Per-application mixing**: Each app gets its own volume slider
- **Network audio**: Stream audio over LAN
- **Device switching**: Move audio between devices seamlessly
- **Automatic device detection**: Handle USB and Bluetooth devices
- **Audio effects**: Equalizers, echo cancellation, noise reduction

**PulseAudio Architecture**:

```
Applications → libpulse → PulseAudio Daemon → ALSA → Hardware
```

#### PipeWire: The Modern Successor

**Definition**: *PipeWire* is the newest audio and video server, designed to replace both PulseAudio and JACK while maintaining compatibility with both. It provides professional-grade, low-latency audio with modern container support.

**Advantages over PulseAudio**:

- **Lower latency**: Better for real-time audio applications
- **Video support**: Handles both audio and video streams
- **Container-aware**: Works with Flatpak and other containers
- **Professional audio**: JACK compatibility for pro audio apps
- **Better Bluetooth**: Improved wireless audio support

### 2. Audio Data Formats and Processing

**Digital Audio Fundamentals**:

- **Sample Rate**: How many times per second audio is measured (e.g., 44.1kHz, 48kHz)
- **Bit Depth**: Resolution of each sample (e.g., 16-bit, 24-bit, 32-bit)
- **Channels**: Number of audio channels (mono=1, stereo=2, 5.1=6)
- **Frame**: One sample for each channel (stereo frame = 2 samples)
- **Buffer**: Collection of frames processed together

**Common Audio Formats**:

```kotlin
enum class AudioFormat(val bytesPerSample: Int, val description: String) {
    S16_LE(2, "16-bit signed little-endian"),
    S24_LE(3, "24-bit signed little-endian"), 
    S32_LE(4, "32-bit signed little-endian"),
    FLOAT_LE(4, "32-bit float little-endian")
}

data class AudioSpec(
    val sampleRate: Int,        // Samples per second (Hz)
    val format: AudioFormat,    // Bit depth and encoding
    val channels: Int,          // Number of channels
    val bufferSize: Int         // Frames per buffer
) {
    val frameSize: Int = format.bytesPerSample * channels
    val bufferBytes: Int = bufferSize * frameSize
}
```

**Audio Buffer Management**:

```kotlin
class AudioBuffer(private val spec: AudioSpec) {
    private val data = ByteArray(spec.bufferBytes)
    
    fun writeFrame(channelData: FloatArray, frameIndex: Int) {
        for (channel in 0 until spec.channels) {
            val sampleIndex = frameIndex * spec.channels + channel
            val byteIndex = sampleIndex * spec.format.bytesPerSample
            
            when (spec.format) {
                AudioFormat.S16_LE -> {
                    val sample = (channelData[channel] * 32767).toInt().toShort()
                    data[byteIndex] = (sample.toInt() and 0xFF).toByte()
                    data[byteIndex + 1] = ((sample.toInt() shr 8) and 0xFF).toByte()
                }
                AudioFormat.FLOAT_LE -> {
                    val bytes = channelData[channel].toBits()
                    data[byteIndex] = (bytes and 0xFF).toByte()
                    data[byteIndex + 1] = ((bytes shr 8) and 0xFF).toByte()
                    data[byteIndex + 2] = ((bytes shr 16) and 0xFF).toByte()
                    data[byteIndex + 3] = ((bytes shr 24) and 0xFF).toByte()
                }
            }
        }
    }
    
    fun readFrame(frameIndex: Int): FloatArray {
        val channelData = FloatArray(spec.channels)
        
        for (channel in 0 until spec.channels) {
            val sampleIndex = frameIndex * spec.channels + channel
            val byteIndex = sampleIndex * spec.format.bytesPerSample
            
            channelData[channel] = when (spec.format) {
                AudioFormat.S16_LE -> {
                    val low = data[byteIndex].toInt() and 0xFF
                    val high = data[byteIndex + 1].toInt() and 0xFF
                    val sample = (high shl 8) or low
                    sample.toShort() / 32767.0f
                }
                AudioFormat.FLOAT_LE -> {
                    val b0 = data[byteIndex].toInt() and 0xFF
                    val b1 = data[byteIndex + 1].toInt() and 0xFF
                    val b2 = data[byteIndex + 2].toInt() and 0xFF
                    val b3 = data[byteIndex + 3].toInt() and 0xFF
                    val bits = (b3 shl 24) or (b2 shl 16) or (b1 shl 8) or b0
                    Float.fromBits(bits)
                }
            }
        }
        
        return channelData
    }
}
```

### 3. Bluetooth Audio: Wireless Sound Engineering

**Definition**: *Bluetooth audio* uses short-range wireless communication to stream audio between devices, employing various profiles and codecs to balance quality, latency, and power consumption. It's like having a wireless bridge that carries your music across the air while maintaining quality and sync.

**Bluetooth Audio Profiles**:

| Profile | Purpose | Features | Use Cases |
|---------|---------|----------|-----------|
| **A2DP** | Advanced Audio Distribution | High-quality stereo streaming | Music, media playback |
| **HSP** | Headset Profile | Basic mono audio + control | Phone calls, simple headsets |
| **HFP** | Hands-Free Profile | Enhanced HSP with more features | Car systems, modern headsets |
| **AVRCP** | Audio/Video Remote Control | Media control (play/pause/skip) | Music player remote control |

#### A2DP (Advanced Audio Distribution Profile)

**Definition**: *A2DP* is the primary Bluetooth profile for streaming high-quality stereo audio from a source (phone, computer) to a sink (headphones, speakers).

**A2DP Architecture**:

```
Audio Source → A2DP → Codec → Bluetooth → Codec → A2DP → Audio Sink
    (Phone)                                              (Headphones)
```

**Audio Codecs in A2DP**:

| Codec | Quality | Latency | Bitrate | Description |
|-------|---------|---------|---------|-------------|
| **SBC** | Good | ~200ms | 328 kbps | Mandatory, universally supported |
| **AAC** | Better | ~150ms | 256 kbps | Apple devices, better efficiency |
| **aptX** | Better | ~120ms | 352 kbps | Qualcomm, lower latency |
| **aptX HD** | Excellent | ~120ms | 576 kbps | High-resolution audio |
| **LDAC** | Excellent | ~200ms | 990 kbps | Sony, highest quality |

#### Bluetooth Audio Pipeline

```kotlin
data class BluetoothAudioDevice(
    val address: String,        // MAC address (e.g., "AA:BB:CC:DD:EE:FF")
    val name: String,           // Human-readable name
    val profiles: List<String>, // Supported profiles (A2DP, HSP, HFP)
    val codecs: List<String>,   // Supported codecs (SBC, AAC, aptX)
    val isConnected: Boolean,
    val isPaired: Boolean,
    val signalStrength: Int     // RSSI in dBm
)

class BluetoothAudioManager {
    suspend fun discoverDevices(): Flow<BluetoothAudioDevice> = flow {
        // Scan for Bluetooth devices with audio capabilities
        // Parse bluetoothctl or use D-Bus BlueZ API
    }
    
    suspend fun connectA2DP(device: BluetoothAudioDevice): Boolean {
        // Establish A2DP connection
        // Configure audio codec
        // Set as audio output device
        return false // Implementation specific
    }
    
    suspend fun streamAudio(device: BluetoothAudioDevice, audioData: ByteArray): Boolean {
        // Encode audio with appropriate codec
        // Send via A2DP
        // Handle buffer underruns and reconnections
        return false // Implementation specific
    }
}
```

### 4. Real-Time Audio Processing Patterns

**Low-Latency Requirements**:

- **Latency budget**: Aim for <20ms total latency for real-time apps
- **Buffer sizing**: Smaller buffers = lower latency but more CPU usage
- **Priority scheduling**: Use real-time scheduling for audio threads
- **Memory allocation**: Avoid garbage collection in audio callbacks

**Audio Callback Pattern**:

```kotlin
interface AudioCallback {
    /**
     * Called by audio system when data is needed
     * @param outputBuffer Buffer to fill with audio data
     * @param inputBuffer Input audio data (for recording)
     * @param frameCount Number of frames to process
     */
    fun onAudioData(
        outputBuffer: AudioBuffer?,
        inputBuffer: AudioBuffer?,
        frameCount: Int
    ): AudioCallbackResult
}

enum class AudioCallbackResult {
    CONTINUE,    // Keep playing/recording
    STOP,        // Stop audio processing
    UNDERRUN     // Buffer underrun, insert silence
}

class AudioEngine(
    private val callback: AudioCallback,
    private val spec: AudioSpec
) {
    private var isRunning = false
    private val audioThread = Thread { audioLoop() }
    
    fun start() {
        isRunning = true
        audioThread.start()
    }
    
    private fun audioLoop() {
        val buffer = AudioBuffer(spec)
        
        while (isRunning) {
            val result = callback.onAudioData(buffer, null, spec.bufferSize)
            
            when (result) {
                AudioCallbackResult.CONTINUE -> {
                    // Write buffer to audio device
                    writeToDevice(buffer)
                }
                AudioCallbackResult.STOP -> break
                AudioCallbackResult.UNDERRUN -> {
                    // Insert silence and continue
                    writeToDevice(createSilence())
                }
            }
        }
    }
    
    private fun writeToDevice(buffer: AudioBuffer) {
        // Write to ALSA/PulseAudio device
        // Handle blocking/non-blocking I/O
    }
}
```

### 5. Audio Visualization and Analysis

**Waveform Visualization**:

```kotlin
class WaveformAnalyzer {
    fun analyzeBuffer(buffer: AudioBuffer): WaveformData {
        val frames = buffer.spec.bufferSize
        val peaks = mutableListOf<Float>()
        val rms = mutableListOf<Float>()
        
        for (frame in 0 until frames) {
            val channelData = buffer.readFrame(frame)
            
            // Calculate peak amplitude
            val peak = channelData.maxByOrNull { kotlin.math.abs(it) } ?: 0f
            peaks.add(kotlin.math.abs(peak))
            
            // Calculate RMS (Root Mean Square)
            val sumSquares = channelData.map { it * it }.sum()
            val rmsValue = kotlin.math.sqrt(sumSquares / channelData.size)
            rms.add(rmsValue)
        }
        
        return WaveformData(peaks, rms)
    }
    
    fun generateSpectrum(buffer: AudioBuffer): SpectrumData {
        // Implement FFT for frequency analysis
        // Return frequency bins and magnitudes
        return SpectrumData(emptyList(), emptyList())
    }
}

data class WaveformData(
    val peaks: List<Float>,
    val rms: List<Float>
)

data class SpectrumData(
    val frequencies: List<Float>,
    val magnitudes: List<Float>
)
```

## 🛠️ Complete Audio I/O and Bluetooth Application

Here's a comprehensive audio management application:

```kotlin
#!/usr/bin/env kotlin

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.*
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.*
import kotlinx.serialization.*
import kotlinx.serialization.json.*

/**
 * Advanced Audio I/O and Bluetooth Management System
 * 
 * Features:
 * - ALSA/PulseAudio integration
 * - Real-time audio capture and playback
 * - Bluetooth audio device management
 * - Audio analysis and visualization
 * - Low-latency audio processing
 * - Device hotplug handling
 */

@Serializable
data class AudioDevice(
    val id: String,
    val name: String,
    val type: String, // "playback", "capture", "duplex"
    val api: String,  // "alsa", "pulse", "bluetooth"
    val sampleRate: Int,
    val channels: Int,
    val format: String,
    val isDefault: Boolean = false,
    val isConnected: Boolean = true
)

@Serializable
data class BluetoothAudioDevice(
    val address: String,
    val name: String,
    val deviceClass: String,
    val profiles: List<String>,
    val codecs: List<String>,
    val isPaired: Boolean,
    val isConnected: Boolean,
    val signalStrength: Int = -1,
    val batteryLevel: Int = -1
)

@Serializable
data class AudioStats(
    val timestamp: String,
    val deviceId: String,
    val level: Float,         // Peak level (0.0 - 1.0)
    val rms: Float,           // RMS level (0.0 - 1.0)
    val clipping: Boolean,    // Whether clipping occurred
    val bufferUnderruns: Int, // Number of buffer underruns
    val latency: Float        // Measured latency in ms
)

enum class AudioFormat(val bytesPerSample: Int, val description: String) {
    S16_LE(2, "16-bit signed little-endian"),
    S24_LE(3, "24-bit signed little-endian"),
    S32_LE(4, "32-bit signed little-endian"),
    FLOAT_LE(4, "32-bit float little-endian")
}

data class AudioSpec(
    val sampleRate: Int = 44100,
    val format: AudioFormat = AudioFormat.S16_LE,
    val channels: Int = 2,
    val bufferSize: Int = 1024
) {
    val frameSize: Int = format.bytesPerSample * channels
    val bufferBytes: Int = bufferSize * frameSize
    val bufferDurationMs: Float = (bufferSize.toFloat() / sampleRate) * 1000
}

class AudioBuffer(val spec: AudioSpec) {
    private val data = ByteArray(spec.bufferBytes)
    
    fun writeFrame(channelData: FloatArray, frameIndex: Int) {
        require(channelData.size == spec.channels) { "Channel count mismatch" }
        require(frameIndex < spec.bufferSize) { "Frame index out of bounds" }
        
        for (channel in 0 until spec.channels) {
            val sampleIndex = frameIndex * spec.channels + channel
            val byteIndex = sampleIndex * spec.format.bytesPerSample
            val sample = channelData[channel].coerceIn(-1.0f, 1.0f)
            
            when (spec.format) {
                AudioFormat.S16_LE -> {
                    val intSample = (sample * 32767).toInt().toShort()
                    data[byteIndex] = (intSample.toInt() and 0xFF).toByte()
                    data[byteIndex + 1] = ((intSample.toInt() shr 8) and 0xFF).toByte()
                }
                AudioFormat.FLOAT_LE -> {
                    val bits = sample.toBits()
                    data[byteIndex] = (bits and 0xFF).toByte()
                    data[byteIndex + 1] = ((bits shr 8) and 0xFF).toByte()
                    data[byteIndex + 2] = ((bits shr 16) and 0xFF).toByte()
                    data[byteIndex + 3] = ((bits shr 24) and 0xFF).toByte()
                }
            }
        }
    }
    
    fun readFrame(frameIndex: Int): FloatArray {
        require(frameIndex < spec.bufferSize) { "Frame index out of bounds" }
        
        val channelData = FloatArray(spec.channels)
        
        for (channel in 0 until spec.channels) {
            val sampleIndex = frameIndex * spec.channels + channel
            val byteIndex = sampleIndex * spec.format.bytesPerSample
            
            channelData[channel] = when (spec.format) {
                AudioFormat.S16_LE -> {
                    val low = data[byteIndex].toInt() and 0xFF
                    val high = data[byteIndex + 1].toInt() and 0xFF
                    val sample = (high shl 8) or low
                    sample.toShort() / 32767.0f
                }
                AudioFormat.FLOAT_LE -> {
                    val b0 = data[byteIndex].toInt() and 0xFF
                    val b1 = data[byteIndex + 1].toInt() and 0xFF
                    val b2 = data[byteIndex + 2].toInt() and 0xFF
                    val b3 = data[byteIndex + 3].toInt() and 0xFF
                    val bits = (b3 shl 24) or (b2 shl 16) or (b1 shl 8) or b0
                    Float.fromBits(bits)
                }
            }
        }
        
        return channelData
    }
    
    fun getRawData(): ByteArray = data.copyOf()
    
    fun clear() {
        data.fill(0)
    }
    
    fun calculatePeak(): Float {
        var peak = 0.0f
        for (frame in 0 until spec.bufferSize) {
            val channelData = readFrame(frame)
            for (sample in channelData) {
                peak = maxOf(peak, abs(sample))
            }
        }
        return peak
    }
    
    fun calculateRMS(): Float {
        var sumSquares = 0.0
        var sampleCount = 0
        
        for (frame in 0 until spec.bufferSize) {
            val channelData = readFrame(frame)
            for (sample in channelData) {
                sumSquares += sample * sample
                sampleCount++
            }
        }
        
        return if (sampleCount > 0) sqrt(sumSquares / sampleCount).toFloat() else 0.0f
    }
}

class AudioDeviceManager {
    private val devices = ConcurrentHashMap<String, AudioDevice>()
    private val bluetoothDevices = ConcurrentHashMap<String, BluetoothAudioDevice>()
    
    suspend fun discoverAudioDevices(): List<AudioDevice> = withContext(Dispatchers.IO) {
        val discoveredDevices = mutableListOf<AudioDevice>()
        
        // Discover ALSA devices
        discoveredDevices.addAll(discoverALSADevices())
        
        // Discover PulseAudio devices
        discoveredDevices.addAll(discoverPulseAudioDevices())
        
        // Cache discovered devices
        discoveredDevices.forEach { device ->
            devices[device.id] = device
        }
        
        discoveredDevices
    }
    
    private suspend fun discoverALSADevices(): List<AudioDevice> = withContext(Dispatchers.IO) {
        val devices = mutableListOf<AudioDevice>()
        
        try {
            // List ALSA cards
            val cardsOutput = executeCommand("cat /proc/asound/cards")
            val cardRegex = "^\\s*(\\d+)\\s+\\[(.+?)\\s*\\]:\\s*(.+)$".toRegex(RegexOption.MULTILINE)
            
            cardRegex.findAll(cardsOutput).forEach { match ->
                val cardNum = match.groupValues[1]
                val cardId = match.groupValues[2]
                val cardName = match.groupValues[3]
                
                // Check for playback devices
                val playbackDevices = discoverALSACardDevices(cardNum, "p")
                devices.addAll(playbackDevices.map { deviceNum ->
                    AudioDevice(
                        id = "alsa:hw:$cardNum,$deviceNum:p",
                        name = "$cardName (ALSA Playback $deviceNum)",
                        type = "playback",
                        api = "alsa",
                        sampleRate = 44100, // Default, would query actual capabilities
                        channels = 2,
                        format = "S16_LE"
                    )
                })
                
                // Check for capture devices
                val captureDevices = discoverALSACardDevices(cardNum, "c")
                devices.addAll(captureDevices.map { deviceNum ->
                    AudioDevice(
                        id = "alsa:hw:$cardNum,$deviceNum:c",
                        name = "$cardName (ALSA Capture $deviceNum)",
                        type = "capture",
                        api = "alsa",
                        sampleRate = 44100,
                        channels = 2,
                        format = "S16_LE"
                    )
                })
            }
        } catch (e: Exception) {
            println("Error discovering ALSA devices: ${e.message}")
        }
        
        devices
    }
    
    private suspend fun discoverALSACardDevices(cardNum: String, direction: String): List<String> {
        return try {
            val deviceDir = "/proc/asound/card$cardNum"
            File(deviceDir).listFiles()?.mapNotNull { file ->
                if (file.name.matches("pcm\\d+${direction}".toRegex())) {
                    file.name.substring(3, file.name.length - 1) // Extract device number
                } else null
            } ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }
    
    private suspend fun discoverPulseAudioDevices(): List<AudioDevice> = withContext(Dispatchers.IO) {
        val devices = mutableListOf<AudioDevice>()
        
        try {
            // List PulseAudio sinks (playback devices)
            val sinksOutput = executeCommand("pactl list short sinks")
            devices.addAll(parsePulseAudioDevices(sinksOutput, "playback"))
            
            // List PulseAudio sources (capture devices)  
            val sourcesOutput = executeCommand("pactl list short sources")
            devices.addAll(parsePulseAudioDevices(sourcesOutput, "capture"))
            
        } catch (e: Exception) {
            println("Error discovering PulseAudio devices: ${e.message}")
        }
        
        devices
    }
    
    private fun parsePulseAudioDevices(output: String, type: String): List<AudioDevice> {
        return output.lines().mapNotNull { line ->
            val parts = line.trim().split("\\s+".toRegex())
            if (parts.size >= 4) {
                val id = parts[0]
                val name = parts[1]
                val driver = parts[2]
                val format = parts[3]
                
                AudioDevice(
                    id = "pulse:$id",
                    name = "$name (PulseAudio ${type.capitalize()})",
                    type = type,
                    api = "pulse",
                    sampleRate = 44100, // Would parse from format
                    channels = 2,
                    format = format
                )
            } else null
        }
    }
    
    suspend fun discoverBluetoothDevices(): List<BluetoothAudioDevice> = withContext(Dispatchers.IO) {
        val devices = mutableListOf<BluetoothAudioDevice>()
        
        try {
            // Scan for Bluetooth devices
            executeCommand("bluetoothctl scan on")
            delay(5000) // Allow time for scanning
            executeCommand("bluetoothctl scan off")
            
            // List discovered devices
            val devicesOutput = executeCommand("bluetoothctl devices")
            
            devicesOutput.lines().forEach { line ->
                if (line.startsWith("Device ")) {
                    val parts = line.split(" ", limit = 3)
                    if (parts.size >= 3) {
                        val address = parts[1]
                        val name = parts[2]
                        
                        // Get detailed info about the device
                        val deviceInfo = executeCommand("bluetoothctl info $address")
                        val device = parseBluetoothDeviceInfo(address, name, deviceInfo)
                        
                        // Only include devices with audio capabilities
                        if (device.profiles.any { it.contains("A2DP") || it.contains("HSP") || it.contains("HFP") }) {
                            devices.add(device)
                            bluetoothDevices[address] = device
                        }
                    }
                }
            }
        } catch (e: Exception) {
            println("Error discovering Bluetooth devices: ${e.message}")
        }
        
        devices
    }
    
    private fun parseBluetoothDeviceInfo(address: String, name: String, info: String): BluetoothAudioDevice {
        var isPaired = false
        var isConnected = false
        val profiles = mutableListOf<String>()
        val codecs = mutableListOf<String>()
        var deviceClass = "Unknown"
        
        info.lines().forEach { line ->
            val trimmed = line.trim()
            when {
                trimmed.startsWith("Paired: yes") -> isPaired = true
                trimmed.startsWith("Connected: yes") -> isConnected = true
                trimmed.startsWith("Class:") -> deviceClass = trimmed.substringAfter("Class: ")
                trimmed.contains("A2DP") -> profiles.add("A2DP")
                trimmed.contains("HSP") -> profiles.add("HSP")
                trimmed.contains("HFP") -> profiles.add("HFP")
                trimmed.contains("AVRCP") -> profiles.add("AVRCP")
            }
        }
        
        // Default codecs for Bluetooth audio
        if (profiles.contains("A2DP")) {
            codecs.addAll(listOf("SBC", "AAC"))
        }
        
        return BluetoothAudioDevice(
            address = address,
            name = name,
            deviceClass = deviceClass,
            profiles = profiles,
            codecs = codecs,
            isPaired = isPaired,
            isConnected = isConnected
        )
    }
    
    suspend fun connectBluetoothDevice(address: String): Boolean = withContext(Dispatchers.IO) {
        try {
            // Pair if not already paired
            val pairResult = executeCommand("bluetoothctl pair $address")
            if (pairResult.contains("Failed")) {
                println("Failed to pair with $address")
                return@withContext false
            }
            
            // Connect
            val connectResult = executeCommand("bluetoothctl connect $address")
            if (connectResult.contains("Failed")) {
                println("Failed to connect to $address")
                return@withContext false
            }
            
            // Update device status
            bluetoothDevices[address]?.let { device ->
                bluetoothDevices[address] = device.copy(isPaired = true, isConnected = true)
            }
            
            true
        } catch (e: Exception) {
            println("Error connecting to Bluetooth device: ${e.message}")
            false
        }
    }
    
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
    
    fun getDevice(id: String): AudioDevice? = devices[id]
    fun getBluetoothDevice(address: String): BluetoothAudioDevice? = bluetoothDevices[address]
    fun getAllDevices(): List<AudioDevice> = devices.values.toList()
    fun getAllBluetoothDevices(): List<BluetoothAudioDevice> = bluetoothDevices.values.toList()
}

class AudioRecorder(
    private val device: AudioDevice,
    private val spec: AudioSpec = AudioSpec()
) {
    private val isRecording = AtomicBoolean(false)
    private val audioData = mutableListOf<FloatArray>()
    
    fun startRecording(): Flow<AudioBuffer> = flow {
        isRecording.set(true)
        
        while (isRecording.get()) {
            try {
                // Simulate audio capture
                val buffer = AudioBuffer(spec)
                
                // In real implementation, this would read from ALSA/PulseAudio
                // For demo, generate some sample data
                for (frame in 0 until spec.bufferSize) {
                    val time = (audioData.size * spec.bufferSize + frame) / spec.sampleRate.toFloat()
                    val sample = sin(2 * PI * 440 * time).toFloat() * 0.1f // 440Hz sine wave
                    buffer.writeFrame(floatArrayOf(sample, sample), frame)
                }
                
                emit(buffer)
                
                // Store for analysis
                for (frame in 0 until spec.bufferSize) {
                    audioData.add(buffer.readFrame(frame))
                }
                
                delay(spec.bufferDurationMs.toLong())
            } catch (e: Exception) {
                println("Recording error: ${e.message}")
                break
            }
        }
    }.flowOn(Dispatchers.IO)
    
    fun stopRecording() {
        isRecording.set(false)
    }
    
    fun getRecordedData(): List<FloatArray> = audioData.toList()
    
    fun saveToWav(filename: String) {
        // Implementation would write WAV file format
        println("Saving ${audioData.size} frames to $filename")
    }
}

class AudioPlayer(
    private val device: AudioDevice,
    private val spec: AudioSpec = AudioSpec()
) {
    private val isPlaying = AtomicBoolean(false)
    private var audioSource: (() -> AudioBuffer?)? = null
    
    fun playFromSource(source: () -> AudioBuffer?) {
        audioSource = source
        isPlaying.set(true)
        
        // Start playback thread
        Thread {
            while (isPlaying.get()) {
                val buffer = source()
                if (buffer != null) {
                    // In real implementation, write to ALSA/PulseAudio device
                    playBuffer(buffer)
                    Thread.sleep(spec.bufferDurationMs.toLong())
                } else {
                    break
                }
            }
        }.start()
    }
    
    private fun playBuffer(buffer: AudioBuffer) {
        // This would write to the actual audio device
        // For demo, just analyze the buffer
        val peak = buffer.calculatePeak()
        val rms = buffer.calculateRMS()
        
        if (peak > 0.01f) { // Only print for non-silent audio
            println("Playing: Peak=${String.format("%.3f", peak)}, RMS=${String.format("%.3f", rms)}")
        }
    }
    
    fun stop() {
        isPlaying.set(false)
    }
}

class WaveformAnalyzer {
    fun analyzeBuffer(buffer: AudioBuffer): AudioStats {
        val peak = buffer.calculatePeak()
        val rms = buffer.calculateRMS()
        val clipping = peak >= 0.99f
        
        return AudioStats(
            timestamp = LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME),
            deviceId = "analyzer",
            level = peak,
            rms = rms,
            clipping = clipping,
            bufferUnderruns = 0, // Would be tracked by audio system
            latency = 0.0f      // Would be measured in real implementation
        )
    }
    
    fun generateWaveformDisplay(buffer: AudioBuffer, width: Int = 80): String {
        val display = StringBuilder()
        val samplesPerChar = buffer.spec.bufferSize / width
        
        for (i in 0 until width) {
            val startFrame = i * samplesPerChar
            val endFrame = minOf(startFrame + samplesPerChar, buffer.spec.bufferSize)
            
            var maxSample = 0.0f
            for (frame in startFrame until endFrame) {
                val channelData = buffer.readFrame(frame)
                maxSample = maxOf(maxSample, channelData.maxOf { abs(it) })
            }
            
            val barHeight = (maxSample * 10).toInt()
            val char = when {
                barHeight >= 8 -> '█'
                barHeight >= 6 -> '▆'
                barHeight >= 4 -> '▄'
                barHeight >= 2 -> '▂'
                barHeight >= 1 -> '▁'
                else -> ' '
            }
            display.append(char)
        }
        
        return display.toString()
    }
    
    fun calculateSpectrum(buffer: AudioBuffer): List<Float> {
        // Simplified spectrum analysis (would use FFT in real implementation)
        val spectrum = mutableListOf<Float>()
        val binCount = 32 // Number of frequency bins
        
        for (bin in 0 until binCount) {
            // Simulate frequency analysis
            val frequency = (bin + 1) * 1000.0 // 1kHz per bin
            var magnitude = 0.0f
            
            // Analyze buffer for this frequency range
            for (frame in 0 until buffer.spec.bufferSize) {
                val channelData = buffer.readFrame(frame)
                magnitude += channelData.sumOf { abs(it.toDouble()) }.toFloat()
            }
            
            spectrum.add(magnitude / buffer.spec.bufferSize)
        }
        
        return spectrum
    }
}

class AudioIODashboard {
    private val deviceManager = AudioDeviceManager()
    private val analyzer = WaveformAnalyzer()
    private var recorder: AudioRecorder? = null
    private var player: AudioPlayer? = null
    private val audioStats = mutableListOf<AudioStats>()
    
    suspend fun start() {
        println("🎵 Audio I/O and Bluetooth Management System")
        println("═══════════════════════════════════════════")
        
        // Discover all audio devices
        println("\n🔍 Discovering audio devices...")
        val audioDevices = deviceManager.discoverAudioDevices()
        val bluetoothDevices = deviceManager.discoverBluetoothDevices()
        
        println("✓ Found ${audioDevices.size} audio devices")
        println("✓ Found ${bluetoothDevices.size} Bluetooth audio devices")
        
        // Start main dashboard loop
        runDashboardLoop()
    }
    
    private suspend fun runDashboardLoop() {
        while (true) {
            displayDashboard()
            delay(1000) // Update every second
        }
    }
    
    private suspend fun displayDashboard() {
        print("\u001b[2J\u001b[H") // Clear screen
        
        println("╔════════════════════════════════════════════════════════════════════════════════╗")
        println("║                          Audio I/O Management Dashboard                        ║")
        println("╚════════════════════════════════════════════════════════════════════════════════╝")
        println()
        
        // Audio Devices Section
        println("🎧 Audio Devices:")
        println("┌─────────────────┬──────────────┬───────────┬──────────┬─────────┬───────────┐")
        println("│ Device          │ Type         │ API       │ Rate     │ Channels│ Status    │")
        println("├─────────────────┼──────────────┼───────────┼──────────┼─────────┼───────────┤")
        
        deviceManager.getAllDevices().take(5).forEach { device ->
            printf("│ %-15s │ %-12s │ %-9s │ %-8s │ %-7s │ %-9s │\n",
                device.name.take(15),
                device.type.take(12),
                device.api.take(9),
                "${device.sampleRate}Hz".take(8),
                device.channels.toString().take(7),
                if (device.isConnected) "Connected" else "Offline"
            )
        }
        println("└─────────────────┴──────────────┴───────────┴──────────┴─────────┴───────────┘")
        println()
        
        // Bluetooth Devices Section
        val bluetoothDevices = deviceManager.getAllBluetoothDevices()
        if (bluetoothDevices.isNotEmpty()) {
            println("📶 Bluetooth Audio Devices:")
            println("┌─────────────────┬─────────────────┬───────────┬─────────────┬──────────┐")
            println("│ Name            │ Address         │ Profiles  │ Codecs      │ Status   │")
            println("├─────────────────┼─────────────────┼───────────┼─────────────┼──────────┤")
            
            bluetoothDevices.take(3).forEach { device ->
                printf("│ %-15s │ %-15s │ %-9s │ %-11s │ %-8s │\n",
                    device.name.take(15),
                    device.address.take(15),
                    device.profiles.joinToString(",").take(9),
                    device.codecs.joinToString(",").take(11),
                    when {
                        device.isConnected -> "Connected"
                        device.isPaired -> "Paired"
                        else -> "Available"
                    }
                )
            }
            println("└─────────────────┴─────────────────┴───────────┴─────────────┴──────────┘")
            println()
        }
        
        // Audio Analysis Section
        if (audioStats.isNotEmpty()) {
            val latestStats = audioStats.last()
            println("📊 Audio Analysis:")
            println("┌─────────────┬───────────┬───────────┬─────────────┬──────────────┐")
            println("│ Level       │ RMS       │ Clipping  │ Underruns   │ Latency      │")
            println("├─────────────┼───────────┼───────────┼─────────────┼──────────────┤")
            printf("│ %-11s │ %-9s │ %-9s │ %-11s │ %-12s │\n",
                String.format("%.1f%%", latestStats.level * 100),
                String.format("%.3f", latestStats.rms),
                if (latestStats.clipping) "YES" else "No",
                latestStats.bufferUnderruns.toString(),
                String.format("%.1fms", latestStats.latency)
            )
            println("└─────────────┴───────────┴───────────┴─────────────┴──────────────┘")
            println()
        }
        
        // Controls
        println("🎛️  Controls:")
        println("  [R] Start Recording  [P] Start Playback  [S] Stop  [B] Scan Bluetooth")
        println("  [C] Connect Device   [Q] Quit")
        println()
        println("Recent activity: ${audioStats.size} audio buffers processed")
    }
    
    private fun printf(format: String, vararg args: Any) {
        print(String.format(format, *args))
    }
    
    suspend fun handleCommand(command: String) {
        when (command.uppercase()) {
            "R" -> startRecording()
            "P" -> startPlayback()
            "S" -> stopAudio()
            "B" -> scanBluetooth()
            "C" -> connectBluetoothDevice()
            "Q" -> {
                stopAudio()
                println("Goodbye!")
            }
        }
    }
    
    private suspend fun startRecording() {
        val devices = deviceManager.getAllDevices().filter { it.type == "capture" }
        if (devices.isEmpty()) {
            println("No capture devices available")
            return
        }
        
        val device = devices.first()
        recorder = AudioRecorder(device)
        
        println("🎤 Starting recording from ${device.name}...")
        
        // Start recording and analyze audio
        GlobalScope.launch {
            recorder?.startRecording()?.collect { buffer ->
                val stats = analyzer.analyzeBuffer(buffer)
                audioStats.add(stats)
                
                // Keep only last 100 stats
                if (audioStats.size > 100) {
                    audioStats.removeAt(0)
                }
                
                // Display waveform for interesting audio
                if (stats.level > 0.05f) {
                    val waveform = analyzer.generateWaveformDisplay(buffer)
                    println("🌊 $waveform")
                }
            }
        }
    }
    
    private suspend fun startPlayback() {
        val devices = deviceManager.getAllDevices().filter { it.type == "playback" }
        if (devices.isEmpty()) {
            println("No playback devices available")
            return
        }
        
        val device = devices.first()
        player = AudioPlayer(device)
        
        println("🔊 Starting playback to ${device.name}...")
        
        // Generate test audio
        val spec = AudioSpec()
        var frameCount = 0
        
        player?.playFromSource {
            val buffer = AudioBuffer(spec)
            
            // Generate a sine wave
            for (frame in 0 until spec.bufferSize) {
                val time = frameCount / spec.sampleRate.toFloat()
                val frequency = 440.0 // A4 note
                val sample = sin(2 * PI * frequency * time).toFloat() * 0.3f
                buffer.writeFrame(floatArrayOf(sample, sample), frame)
                frameCount++
            }
            
            // Stop after 5 seconds
            if (frameCount > spec.sampleRate * 5) {
                null
            } else {
                buffer
            }
        }
    }
    
    private fun stopAudio() {
        recorder?.stopRecording()
        player?.stop()
        recorder = null
        player = null
        println("🛑 Audio stopped")
    }
    
    private suspend fun scanBluetooth() {
        println("📡 Scanning for Bluetooth devices...")
        val devices = deviceManager.discoverBluetoothDevices()
        println("✓ Found ${devices.size} Bluetooth audio devices")
    }
    
    private suspend fun connectBluetoothDevice() {
        val devices = deviceManager.getAllBluetoothDevices()
            .filter { !it.isConnected }
        
        if (devices.isEmpty()) {
            println("No unconnected Bluetooth devices available")
            return
        }
        
        val device = devices.first()
        println("🔗 Connecting to ${device.name} (${device.address})...")
        
        val success = deviceManager.connectBluetoothDevice(device.address)
        if (success) {
            println("✓ Connected to ${device.name}")
        } else {
            println("✗ Failed to connect to ${device.name}")
        }
    }
}

/**
 * Main application entry point
 */
fun main() = runBlocking {
    val dashboard = AudioIODashboard()
    
    try {
        dashboard.start()
    } catch (e: Exception) {
        println("Error: ${e.message}")
        e.printStackTrace()
    }
}
```

## 📝 Advanced Challenges

### Challenge 1: Real-Time Audio Effects Processor

Build an audio effects processor that:

- Applies real-time effects (reverb, echo, distortion)
- Chains multiple effects together
- Provides parameter control via CLI
- Maintains low latency (<20ms)

### Challenge 2: Multi-Room Audio System

Create a distributed audio system that:

- Streams audio to multiple Bluetooth devices simultaneously
- Synchronizes playback across devices
- Handles device disconnections gracefully
- Provides zone-based audio control

### Challenge 3: Voice Activity Detection

Implement a voice activity detector that:

- Distinguishes speech from background noise
- Triggers recording only during speech
- Provides confidence levels
- Adapts to different noise environments

## 🎓 Quiz Questions

### Quiz 1: Audio Fundamentals

1. **What is the Nyquist frequency for a 44.1kHz sample rate?**
   - A) 22.05 kHz
   - B) 44.1 kHz
   - C) 88.2 kHz
   - **Answer**: A (Half the sample rate)

2. **Which audio format provides the highest dynamic range?**
   - A) 16-bit PCM
   - B) 24-bit PCM
   - C) 32-bit float
   - **Answer**: C

3. **What does ALSA stand for?**
   - A) Advanced Linux Sound Architecture
   - B) Audio Level Signal Amplifier
   - C) Automatic Level Sound Adjustment
   - **Answer**: A

### Quiz 2: Bluetooth Audio

1. **Which Bluetooth profile is used for high-quality stereo audio?**
   - A) HSP
   - B) HFP
   - C) A2DP
   - **Answer**: C

2. **What is the typical latency of SBC codec?**
   - A) ~50ms
   - B) ~200ms
   - C) ~500ms
   - **Answer**: B

3. **Which codec provides the highest audio quality?**
   - A) SBC
   - B) AAC
   - C) LDAC
   - **Answer**: C

## 🏁 Lesson Summary

You've built a comprehensive audio I/O and Bluetooth management system that demonstrates:

- **Audio architecture understanding**: ALSA, PulseAudio, and PipeWire integration
- **Real-time audio processing**: Low-latency buffer management and callback patterns
- **Bluetooth audio protocols**: A2DP, HSP, HFP profile handling
- **Audio analysis**: Waveform visualization and spectrum analysis
- **Device management**: Hot-plug detection and connection handling
- **Reactive programming**: Audio streams with Kotlin Coroutines and Flows

**Next Steps**: Apply these audio concepts to build multimedia applications, game audio engines, or professional audio tools. The patterns you've learned here form the foundation for any audio-intensive application.
