package com.example.data

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.util.Log
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

class BluetoothMeshEngine(
    private val context: Context,
    private val repository: MeshRepository,
    private val externalScope: CoroutineScope
) {
    private val TAG = "MeshTalkBLE"
    
    // Core Service UUID for our Custom encrypted Walkie-Talkie Mesh Network
    private val MESH_SERVICE_UUID = UUID.fromString("00001337-0000-1000-8000-00805F9B34FB")
    private val MESH_CHARACTERISTIC_UUID = UUID.fromString("00001338-0000-1000-8000-00805F9B34FB")

    // The BLE scan response holds at most 31 bytes, so the service data
    // can't carry the whole group key — "myId|fullKey" gets truncated and
    // the other phone's frequency check can never match. Advertise only a
    // short tag of the key instead. The full key still does the message
    // crypto; the tag is only for matching peers on the same channel.
    private val GROUP_TAG_LENGTH = 8

    // Bluetooth system adaptors
    private var bluetoothAdapter: BluetoothAdapter? = null
    private var bleScanner: BluetoothLeScanner? = null
    private var bleAdvertiser: BluetoothLeAdvertiser? = null
    private var gattServer: android.bluetooth.BluetoothGattServer? = null
    private var bluetoothManager: BluetoothManager? = null

    private val discoveredDevices = ConcurrentHashMap<String, android.bluetooth.BluetoothDevice>()

    // Engine States
    private val _isBluetoothSupported = MutableStateFlow(false)
    val isBluetoothSupported = _isBluetoothSupported.asStateFlow()

    private val _isBluetoothEnabled = MutableStateFlow(false)
    val isBluetoothEnabled = _isBluetoothEnabled.asStateFlow()

    private val _isPhysicalMeshRunning = MutableStateFlow(false)
    val isPhysicalMeshRunning = _isPhysicalMeshRunning.asStateFlow()

    private val _lowPowerMode = MutableStateFlow(false)
    val lowPowerMode = _lowPowerMode.asStateFlow()

    private val _batteryProjectionHours = MutableStateFlow(14.5f)
    val batteryProjectionHours = _batteryProjectionHours.asStateFlow()

    private val _meshRadioFrequency = MutableStateFlow("2.4 GHz (BLE Channels)")
    val meshRadioFrequency = _meshRadioFrequency.asStateFlow()

    // Last BLE failure, in plain words for the screen. Null when healthy.
    // Advertising failures only arrive in a callback, so without this the
    // UI keeps saying ACTIVE while no other phone can see this one.
    private val _bleError = MutableStateFlow<String?>(null)
    val bleError = _bleError.asStateFlow()

    private val relayedMessageIds = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

    private var realBleJob: Job? = null

    init {
        bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        bluetoothAdapter = bluetoothManager?.adapter
        _isBluetoothSupported.value = bluetoothAdapter != null
        _isBluetoothEnabled.value = bluetoothAdapter?.isEnabled ?: false
    }

    fun refreshBluetoothState() {
        _isBluetoothSupported.value = bluetoothAdapter != null
        _isBluetoothEnabled.value = bluetoothAdapter?.isEnabled ?: false
    }

    fun toggleLowPowerMode(active: Boolean) {
        _lowPowerMode.value = active
        // Adjust simulated battery life projection
        _batteryProjectionHours.value = if (active) 48.0f else 14.5f
        
        // In a real device, we would restart advertising and scanning with low power cycles
        if (_isPhysicalMeshRunning.value) {
            restartRealBleMesh()
        }
    }

    // --- REAL BLE MESH API IMPLEMENTATION ---

    fun startRealBleMesh(): Boolean {
        refreshBluetoothState()
        if (_isPhysicalMeshRunning.value) {
            Log.d(TAG, "Physical BLE Mesh already running.")
            return true
        }
        if (bluetoothAdapter == null || bluetoothAdapter?.isEnabled != true) {
            _bleError.value = "Bluetooth is off. Turn it on to use the mesh."
            Log.w(TAG, "Bluetooth not available or disabled.")
            return false
        }

        try {
            bleScanner = bluetoothAdapter?.bluetoothLeScanner
            bleAdvertiser = bluetoothAdapter?.bluetoothLeAdvertiser

            if (bleScanner == null || bleAdvertiser == null) {
                _bleError.value = "This phone's Bluetooth hardware doesn't support BLE advertising or scanning."
                Log.w(TAG, "BLE Scanner or Advertiser is null. Hardware may not support BLE.")
                return false
            }

            // Define scan settings based on power saving mode
            val scanMode = if (_lowPowerMode.value) {
                ScanSettings.SCAN_MODE_LOW_POWER
            } else {
                ScanSettings.SCAN_MODE_LOW_LATENCY
            }

            val scanSettings = ScanSettings.Builder()
                .setScanMode(scanMode)
                .build()

            // Initialize GATT Server
            gattServer = bluetoothManager?.openGattServer(context, gattServerCallback)
            val service = android.bluetooth.BluetoothGattService(MESH_SERVICE_UUID, android.bluetooth.BluetoothGattService.SERVICE_TYPE_PRIMARY)
            val characteristic = android.bluetooth.BluetoothGattCharacteristic(
                MESH_CHARACTERISTIC_UUID,
                android.bluetooth.BluetoothGattCharacteristic.PROPERTY_READ or
                        android.bluetooth.BluetoothGattCharacteristic.PROPERTY_WRITE or
                        android.bluetooth.BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE,
                android.bluetooth.BluetoothGattCharacteristic.PERMISSION_READ or
                        android.bluetooth.BluetoothGattCharacteristic.PERMISSION_WRITE
            )
            service.addCharacteristic(characteristic)
            if (gattServer?.addService(service) != true) {
                Log.e(TAG, "GATT server failed to add the mesh service.")
            }

            // No hardware scan filter: a 16-bit service UUID on the air does
            // not always match a 128-bit filter UUID in the controller, so a
            // filtered scan can silently return nothing on some phones. Scan
            // unfiltered and let scanCallback drop anything that isn't our
            // mesh (it already checks for the service UUID / service data).
            bleScanner?.startScan(null, scanSettings, scanCallback)

            // Define advertise settings based on power mode
            val advMode = if (_lowPowerMode.value) {
                AdvertiseSettings.ADVERTISE_MODE_LOW_POWER
            } else {
                AdvertiseSettings.ADVERTISE_MODE_BALANCED
            }

            val advertiseSettings = AdvertiseSettings.Builder()
                .setAdvertiseMode(advMode)
                .setConnectable(true)
                .setTimeout(0)
                .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
                .build()

            // Short group tag, not the full key — see GROUP_TAG_LENGTH.
            val groupTag = repository.groupKey.value.take(GROUP_TAG_LENGTH)
            val combinedPayload = "${repository.myId.value}|$groupTag".toByteArray(Charsets.UTF_8)

            val advertiseData = AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .addServiceUuid(ParcelUuid(MESH_SERVICE_UUID))
                .build()

            val scanResponseData = AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .addServiceData(ParcelUuid(MESH_SERVICE_UUID), combinedPayload)
                .build()

            // Start Advertising. This is async: success or failure arrives in
            // advertiseCallback, which owns _isPhysicalMeshRunning from here.
            // Setting it true here would lie — the screen would say ACTIVE
            // while nothing is on the air.
            bleAdvertiser?.startAdvertising(advertiseSettings, advertiseData, scanResponseData, advertiseCallback)
            Log.i(TAG, "Physical BLE Mesh advertising requested; waiting for callback.")
            return true
        } catch (e: SecurityException) {
            _isPhysicalMeshRunning.value = false
            _bleError.value = "Missing Bluetooth permissions to run the mesh."
            Log.e(TAG, "Missing Bluetooth permissions to run physical BLE operations: ${e.message}")
            return false
        } catch (e: Exception) {
            _isPhysicalMeshRunning.value = false
            _bleError.value = "Failed to start BLE: ${e.message}"
            Log.e(TAG, "Failed to start BLE: ${e.message}")
            return false
        }
    }

    fun stopRealBleMesh() {
        try {
            bleScanner?.stopScan(scanCallback)
            bleAdvertiser?.stopAdvertising(advertiseCallback)
            gattServer?.close()
            gattServer = null
        } catch (e: SecurityException) {
            Log.e(TAG, "Missing Bluetooth permissions to stop BLE: ${e.message}")
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping BLE: ${e.message}")
        } finally {
            _isPhysicalMeshRunning.value = false
            Log.i(TAG, "Physical BLE Mesh stopped.")
        }
    }

    private fun restartRealBleMesh() {
        stopRealBleMesh()
        startRealBleMesh()
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult?) {
            super.onScanResult(callbackType, result)
            result?.let {
                val scanRecord = it.scanRecord ?: return@let
                val serviceData = scanRecord.getServiceData(ParcelUuid(MESH_SERVICE_UUID))
                val hasServiceUuid = scanRecord.serviceUuids?.contains(ParcelUuid(MESH_SERVICE_UUID)) == true
                
                if (!hasServiceUuid && serviceData == null) {
                    return@let
                }

                val device = it.device
                val rssi = it.rssi
                val mac = device.address

                var parsedId = mac
                var parsedFreq = ""
                
                if (serviceData != null && serviceData.isNotEmpty()) {
                    val str = String(serviceData, Charsets.UTF_8).trim()
                    val parts = str.split("|")
                    if (parts.isNotEmpty() && parts[0].isNotBlank()) parsedId = parts[0]
                    if (parts.size > 1) parsedFreq = parts[1]
                }
                
                val name = if (parsedId != mac) "Peer-$parsedId" else (device.name ?: "Peer-$mac")

                discoveredDevices[mac] = device
                discoveredDevices[parsedId] = device

                // Update peer list reactively based on BLE Advertisement
                externalScope.launch(Dispatchers.IO) {
                    val peer = MeshPeer(
                        peerId = parsedId,
                        callSign = name,
                        signalStrength = rssi,
                        hopCount = 1, // Direct discovery
                        lastSeen = System.currentTimeMillis(),
                        isDirect = true,
                        status = "ACTIVE",
                        currentFrequency = parsedFreq
                    )
                    repository.savePeer(peer)
                }
            }
        }
    }

    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
            super.onStartSuccess(settingsInEffect)
            _bleError.value = null
            _isPhysicalMeshRunning.value = true
            Log.d(TAG, "BLE advertising successfully started.")
        }

        override fun onStartFailure(errorCode: Int) {
            super.onStartFailure(errorCode)
            // This is the only signal that advertising actually failed — if
            // we only log it, the screen keeps saying ACTIVE while no other
            // phone can ever see this one.
            _isPhysicalMeshRunning.value = false
            _bleError.value = "Bluetooth advertising failed (code $errorCode). " +
                "Other phones can't see this one."
            Log.e(TAG, "BLE advertising failed with code $errorCode")
        }
    }

    // Store chunks: msgId -> map(chunkIndex -> data)
    private val incomingMessageChunks = ConcurrentHashMap<String, ConcurrentHashMap<Int, ByteArray>>()

    private val gattServerCallback = object : android.bluetooth.BluetoothGattServerCallback() {
        override fun onConnectionStateChange(device: android.bluetooth.BluetoothDevice?, status: Int, newState: Int) {
            super.onConnectionStateChange(device, status, newState)
            Log.d(TAG, "GATT Server connection state changed: $newState")
        }

        override fun onCharacteristicWriteRequest(
            device: android.bluetooth.BluetoothDevice?,
            requestId: Int,
            characteristic: android.bluetooth.BluetoothGattCharacteristic?,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray?
        ) {
            super.onCharacteristicWriteRequest(device, requestId, characteristic, preparedWrite, responseNeeded, offset, value)
            if (responseNeeded) {
                try {
                    gattServer?.sendResponse(device, requestId, android.bluetooth.BluetoothGatt.GATT_SUCCESS, offset, value)
                } catch (e: SecurityException) {
                    Log.e(TAG, "Missing BLUETOOTH_CONNECT permission to send GATT response")
                }
            }
            if (value != null && value.isNotEmpty()) {
                externalScope.launch(Dispatchers.IO) {
                    try {
                        val payloadStr = String(value, Charsets.UTF_8)
                        if (payloadStr.startsWith("C|")) {
                            // C|msgId|chunkIndex|totalChunks|data
                            val firstPipe = payloadStr.indexOf('|')
                            val secondPipe = payloadStr.indexOf('|', firstPipe + 1)
                            val thirdPipe = payloadStr.indexOf('|', secondPipe + 1)
                            val fourthPipe = payloadStr.indexOf('|', thirdPipe + 1)
                            
                            if (firstPipe != -1 && secondPipe != -1 && thirdPipe != -1 && fourthPipe != -1) {
                                val msgId = payloadStr.substring(firstPipe + 1, secondPipe)
                                val chunkIdx = payloadStr.substring(secondPipe + 1, thirdPipe).toInt()
                                val totalChunks = payloadStr.substring(thirdPipe + 1, fourthPipe).toInt()
                                
                                val headerLength = fourthPipe + 1
                                val chunkData = value.copyOfRange(headerLength, value.size)
                                
                                val msgChunks = incomingMessageChunks.getOrPut(msgId) { ConcurrentHashMap() }
                                msgChunks[chunkIdx] = chunkData
                                
                                if (msgChunks.size == totalChunks) {
                                    val fullData = java.io.ByteArrayOutputStream()
                                    for (i in 0 until totalChunks) {
                                        fullData.write(msgChunks[i] ?: ByteArray(0))
                                    }
                                    incomingMessageChunks.remove(msgId)
                                    processReassembledPayload(String(fullData.toByteArray(), Charsets.UTF_8))
                                }
                            }
                        } else {
                            // Legacy single-write payload
                            processReassembledPayload(payloadStr)
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Error parsing incoming message: ${e.message}")
                    }
                }
            }
        }
    }

    private suspend fun processReassembledPayload(payloadStr: String) {
        val parts = payloadStr.split("|")
        
        var parsedMsgId = "UNKNOWN"
        var parsedSenderId = "UNKNOWN"

        if (parts[0] == "V" && parts.size >= 8) {
            parsedMsgId = parts[1]
            parsedSenderId = parts[2]
        } else if (parts[0] == "T" && parts.size >= 7) {
            parsedMsgId = parts[1]
            parsedSenderId = parts[2]
        } else if (parts.size >= 6) { // legacy
            parsedMsgId = "LEGACY"
            parsedSenderId = parts[1]
        }
        
        val msgSignature = "$parsedMsgId|$parsedSenderId"
        
        // MESH ROUTING: Deduplicate to prevent broadcast storms
        if (relayedMessageIds.contains(msgSignature)) {
            Log.d(TAG, "Mesh Routing: Dropping duplicate payload $msgSignature")
            return
        }
        
        Log.d(TAG, "Mesh Routing: Received new payload $msgSignature, processing and relaying to peers...")
        relayedMessageIds.add(msgSignature)

        if (parts[0] == "V") {
            // V|msgId|senderId|senderName|groupKey|durationSec|timestamp|base64Audio
            if (parts.size >= 8) {
                val msgId = parts[1]
                val senderId = parts[2]
                val senderName = parts[3]
                val groupKey = parts[4]
                val durationSec = parts[5].toIntOrNull() ?: 0
                val timestamp = parts[6].toLongOrNull() ?: System.currentTimeMillis()
                val base64Audio = parts[7]
                
                try {
                    val audioBytes = android.util.Base64.decode(base64Audio, android.util.Base64.DEFAULT)
                    val audioFile = java.io.File(context.cacheDir, "mesh_audio_$msgId.m4a")
                    java.io.FileOutputStream(audioFile).use { it.write(audioBytes) }
                    
                    val msg = ChatMessage(
                        senderName = senderName,
                        senderId = senderId,
                        payloadEncrypted = MeshCrypto.encrypt("Voice Memo [${durationSec}s]", groupKey),
                        timestamp = timestamp,
                        isVoice = true,
                        audioPath = audioFile.absolutePath,
                        durationSec = durationSec,
                        encryptionKeyName = groupKey
                    )
                    repository.insertMessage(msg)
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to decode/save audio: ${e.message}")
                }
            }
        } else if (parts[0] == "T") {
            // T|msgId|senderId|senderName|groupKey|encryptedPayload|timestamp
            if (parts.size >= 7) {
                val msg = ChatMessage(
                    senderName = parts[3],
                    senderId = parts[2],
                    payloadEncrypted = parts[5],
                    timestamp = parts[6].toLongOrNull() ?: System.currentTimeMillis(),
                    encryptionKeyName = parts[4]
                )
                repository.insertMessage(msg)
            }
        } else {
            // Legacy format fallback
            if (parts.size >= 6) {
                val msg = ChatMessage(
                    senderName = parts[2],
                    senderId = parts[1],
                    payloadEncrypted = parts[4],
                    timestamp = parts[5].toLongOrNull() ?: System.currentTimeMillis(),
                    encryptionKeyName = parts[3]
                )
                repository.insertMessage(msg)
            }
        }
        
        // MESH ROUTING: Relay payload to other peers
        if (parsedMsgId != "LEGACY") {
            broadcastRawPayload(payloadStr, parsedMsgId)
        }
    }

    // --- REAL MESH BROADCAST ENGINE ---

    suspend fun broadcastRealMessage(msg: ChatMessage) {
        val payloadStr = if (msg.isVoice && msg.audioPath != null) {
            try {
                val audioBytes = java.io.File(msg.audioPath).readBytes()
                val audioBase64 = android.util.Base64.encodeToString(audioBytes, android.util.Base64.NO_WRAP)
                "V|${msg.id}|${msg.senderId}|${msg.senderName}|${msg.encryptionKeyName}|${msg.durationSec}|${msg.timestamp}|$audioBase64"
            } catch (e: Exception) {
                Log.e(TAG, "Failed to read audio for broadcast: ${e.message}")
                "T|${msg.id}|${msg.senderId}|${msg.senderName}|${msg.encryptionKeyName}|${msg.payloadEncrypted}|${msg.timestamp}"
            }
        } else {
            "T|${msg.id}|${msg.senderId}|${msg.senderName}|${msg.encryptionKeyName}|${msg.payloadEncrypted}|${msg.timestamp}"
        }
        
        // Track locally to prevent bouncing our own msg
        val msgSignature = "${msg.id}|${msg.senderId}"
        relayedMessageIds.add(msgSignature)

        broadcastRawPayload(payloadStr, msg.id.toString())
    }
    
    private fun broadcastRawPayload(payloadStr: String, chunkMsgId: String) {
        val payloadBytes = payloadStr.toByteArray(Charsets.UTF_8)
        val devices = discoveredDevices.values.distinctBy { it.address }
        
        for (device in devices) {
            try {
                val gattCallback = object : android.bluetooth.BluetoothGattCallback() {
                    var currentChunk = 0
                    var negotiatedMtu = 23 // Default BLE MTU
                    var deviceChunks: List<ByteArray> = emptyList()
                    var totalDeviceChunks = 0
                    
                    override fun onConnectionStateChange(gatt: android.bluetooth.BluetoothGatt?, status: Int, newState: Int) {
                        if (newState == android.bluetooth.BluetoothProfile.STATE_CONNECTED) {
                            var mtuRequested = false
                            try {
                                mtuRequested = gatt?.requestMtu(512) == true
                            } catch (e: SecurityException) {
                                Log.e(TAG, "Missing connect permission for requestMtu")
                            }
                            if (!mtuRequested) {
                                try {
                                    gatt?.discoverServices()
                                } catch (e: SecurityException) {
                                    Log.e(TAG, "Missing connect permission for discoverServices")
                                }
                            }
                        } else if (newState == android.bluetooth.BluetoothProfile.STATE_DISCONNECTED) {
                            try {
                                gatt?.close()
                            } catch (e: SecurityException) {}
                        }
                    }

                    override fun onMtuChanged(gatt: android.bluetooth.BluetoothGatt?, mtu: Int, status: Int) {
                        negotiatedMtu = mtu
                        try {
                            gatt?.discoverServices()
                        } catch (e: SecurityException) {
                            Log.e(TAG, "Missing connect permission for discoverServices")
                        }
                    }

                    override fun onServicesDiscovered(gatt: android.bluetooth.BluetoothGatt?, status: Int) {
                        if (status == android.bluetooth.BluetoothGatt.GATT_SUCCESS) {
                            // Calculate safe chunk size based on MTU
                            val maxAttSize = if (negotiatedMtu > 23) negotiatedMtu - 3 else 20
                            val estimatedHeader = "C|$chunkMsgId|999|999|".length
                            val safeChunkSize = if (maxAttSize > estimatedHeader) maxAttSize - estimatedHeader else 2
                            deviceChunks = payloadBytes.toList().chunked(safeChunkSize).map { it.toByteArray() }
                            totalDeviceChunks = deviceChunks.size
                            sendNextChunk(gatt)
                        } else {
                            try {
                                gatt?.disconnect()
                                gatt?.close()
                            } catch (e: SecurityException) {}
                        }
                    }
                    
                    private fun sendNextChunk(gatt: android.bluetooth.BluetoothGatt?) {
                        if (currentChunk < totalDeviceChunks) {
                            val chunkData = deviceChunks[currentChunk]
                            val header = "C|$chunkMsgId|$currentChunk|$totalDeviceChunks|".toByteArray(Charsets.UTF_8)
                            val packet = header + chunkData
                            
                            val service = gatt?.getService(MESH_SERVICE_UUID)
                            val characteristic = service?.getCharacteristic(MESH_CHARACTERISTIC_UUID)
                            if (characteristic != null) {
                                try {
                                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                                        gatt.writeCharacteristic(
                                            characteristic,
                                            packet,
                                            android.bluetooth.BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                                        )
                                    } else {
                                        @Suppress("DEPRECATION")
                                        characteristic.value = packet
                                        characteristic.writeType = android.bluetooth.BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                                        @Suppress("DEPRECATION")
                                        gatt.writeCharacteristic(characteristic)
                                    }
                                } catch (e: SecurityException) {
                                    Log.e(TAG, "Missing connect permission for writeCharacteristic")
                                }
                            } else {
                                try {
                                    gatt?.disconnect()
                                    gatt?.close()
                                } catch (e: SecurityException) {}
                            }
                        } else {
                            try {
                                gatt?.disconnect()
                                gatt?.close()
                            } catch (e: SecurityException) {}
                        }
                    }

                    override fun onCharacteristicWrite(gatt: android.bluetooth.BluetoothGatt?, characteristic: android.bluetooth.BluetoothGattCharacteristic?, status: Int) {
                        if (status == android.bluetooth.BluetoothGatt.GATT_SUCCESS) {
                            currentChunk++
                            sendNextChunk(gatt)
                        } else {
                            try {
                                gatt?.disconnect()
                                gatt?.close()
                            } catch (e: SecurityException) {}
                        }
                    }
                }
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                    device.connectGatt(context, false, gattCallback, android.bluetooth.BluetoothDevice.TRANSPORT_LE)
                } else {
                    device.connectGatt(context, false, gattCallback)
                }
            } catch (e: SecurityException) {
                Log.e(TAG, "SecurityException in connectGatt: ${e.message}")
            } catch (e: Exception) {
                Log.e(TAG, "Exception connecting: ${e.message}")
            }
        }
    }
}
