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
    private val MESH_SERVICE_UUID = UUID.fromString("f03e12a4-bc32-4d22-8df2-ef0218b829cc")
    private val MESH_CHARACTERISTIC_UUID = UUID.fromString("f03e12a5-bc32-4d22-8df2-ef0218b829cc")

    // Bluetooth system adaptors
    private var bluetoothAdapter: BluetoothAdapter? = null
    private var bleScanner: BluetoothLeScanner? = null
    private var bleAdvertiser: BluetoothLeAdvertiser? = null
    private var gattServer: android.bluetooth.BluetoothGattServer? = null
    private var bluetoothManager: BluetoothManager? = null

    private val discoveredDevices = mutableMapOf<String, android.bluetooth.BluetoothDevice>()

    // Engine States
    private val _isBluetoothSupported = MutableStateFlow(false)
    val isBluetoothSupported = _isBluetoothSupported.asStateFlow()

    private val _isBluetoothEnabled = MutableStateFlow(false)
    val isBluetoothEnabled = _isBluetoothEnabled.asStateFlow()

    private val _isPhysicalMeshRunning = MutableStateFlow(false)
    val isPhysicalMeshRunning = _isPhysicalMeshRunning.asStateFlow()

    // Simulation Configs
    private val _isSimulationActive = MutableStateFlow(true)
    val isSimulationActive = _isSimulationActive.asStateFlow()

    private val _lowPowerMode = MutableStateFlow(false)
    val lowPowerMode = _lowPowerMode.asStateFlow()

    private val _batteryProjectionHours = MutableStateFlow(14.5f)
    val batteryProjectionHours = _batteryProjectionHours.asStateFlow()

    private val _meshRadioFrequency = MutableStateFlow("2.4 GHz (BLE Channels)")
    val meshRadioFrequency = _meshRadioFrequency.asStateFlow()

    private var simulationJob: Job? = null
    private var realBleJob: Job? = null

    init {
        bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        bluetoothAdapter = bluetoothManager?.adapter
        _isBluetoothSupported.value = bluetoothAdapter != null
        _isBluetoothEnabled.value = bluetoothAdapter?.isEnabled ?: false
        
        // Start simulation by default so it immediately functions in the web emulator
        startSimulation()
    }

    fun toggleSimulation(active: Boolean) {
        _isSimulationActive.value = active
        if (active) {
            startSimulation()
        } else {
            stopSimulation()
        }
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
        if (bluetoothAdapter == null || bluetoothAdapter?.isEnabled != true) {
            Log.w(TAG, "Bluetooth not available or disabled.")
            return false
        }

        try {
            bleScanner = bluetoothAdapter?.bluetoothLeScanner
            bleAdvertiser = bluetoothAdapter?.bluetoothLeAdvertiser

            if (bleScanner == null || bleAdvertiser == null) {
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

            val scanFilter = android.bluetooth.le.ScanFilter.Builder()
                .setServiceUuid(ParcelUuid(MESH_SERVICE_UUID))
                .build()

            // Initialize GATT Server
            gattServer = bluetoothManager?.openGattServer(context, gattServerCallback)
            val service = android.bluetooth.BluetoothGattService(MESH_SERVICE_UUID, android.bluetooth.BluetoothGattService.SERVICE_TYPE_PRIMARY)
            val characteristic = android.bluetooth.BluetoothGattCharacteristic(
                MESH_CHARACTERISTIC_UUID,
                android.bluetooth.BluetoothGattCharacteristic.PROPERTY_READ or android.bluetooth.BluetoothGattCharacteristic.PROPERTY_WRITE,
                android.bluetooth.BluetoothGattCharacteristic.PERMISSION_READ or android.bluetooth.BluetoothGattCharacteristic.PERMISSION_WRITE
            )
            service.addCharacteristic(characteristic)
            gattServer?.addService(service)

            // In real code, we start BLE Scanning
            bleScanner?.startScan(listOf(scanFilter), scanSettings, scanCallback)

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

            val advertiseData = AdvertiseData.Builder()
                .setIncludeDeviceName(true)
                .addServiceUuid(ParcelUuid(MESH_SERVICE_UUID))
                .build()

            // Start Advertising
            bleAdvertiser?.startAdvertising(advertiseSettings, advertiseData, advertiseCallback)
            _isPhysicalMeshRunning.value = true
            Log.i(TAG, "Physical BLE Mesh advertising and scanning started successfully.")
            return true
        } catch (e: SecurityException) {
            Log.e(TAG, "Missing Bluetooth permissions to run physical BLE operations: ${e.message}")
            return false
        } catch (e: Exception) {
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
                val device = it.device
                val rssi = it.rssi
                val name = try { device.name ?: "Unknown Peer" } catch (e: SecurityException) { "Secured Peer" }
                val mac = device.address

                discoveredDevices[mac] = device

                // Update peer list reactively based on BLE Advertisement
                externalScope.launch(Dispatchers.IO) {
                    val peer = MeshPeer(
                        peerId = mac,
                        callSign = name,
                        signalStrength = rssi,
                        hopCount = 1, // Direct discovery
                        lastSeen = System.currentTimeMillis(),
                        isDirect = true,
                        status = "ACTIVE"
                    )
                    repository.savePeer(peer)
                }
            }
        }
    }

    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
            super.onStartSuccess(settingsInEffect)
            Log.d(TAG, "BLE advertising successfully started.")
        }

        override fun onStartFailure(errorCode: Int) {
            super.onStartFailure(errorCode)
            Log.e(TAG, "BLE advertising failed with code $errorCode")
        }
    }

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
                        val parts = payloadStr.split("|")
                        if (parts.size == 5) {
                            val msg = ChatMessage(
                                senderName = parts[1],
                                senderId = parts[1],
                                payloadEncrypted = parts[3],
                                timestamp = parts[4].toLong(),
                                encryptionKeyName = parts[2]
                            )
                            repository.insertMessage(msg)
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Error parsing incoming message: ${e.message}")
                    }
                }
            }
        }
    }

    // --- MESH SIMULATOR ENGINE ---

    suspend fun broadcastRealMessage(msg: ChatMessage) {
        val payloadStr = "${msg.id}|${msg.senderId}|${msg.encryptionKeyName}|${msg.payloadEncrypted}|${msg.timestamp}"
        val payloadBytes = payloadStr.toByteArray(Charsets.UTF_8)

        val devices = discoveredDevices.values.toList()
        for (device in devices) {
            try {
                val gattCallback = object : android.bluetooth.BluetoothGattCallback() {
                    override fun onConnectionStateChange(gatt: android.bluetooth.BluetoothGatt?, status: Int, newState: Int) {
                        if (newState == android.bluetooth.BluetoothProfile.STATE_CONNECTED) {
                            try {
                                gatt?.requestMtu(512)
                            } catch (e: SecurityException) {
                                Log.e(TAG, "Missing connect permission for requestMtu")
                            }
                        } else if (newState == android.bluetooth.BluetoothProfile.STATE_DISCONNECTED) {
                            try {
                                gatt?.close()
                            } catch (e: SecurityException) {}
                        }
                    }

                    override fun onMtuChanged(gatt: android.bluetooth.BluetoothGatt?, mtu: Int, status: Int) {
                        try {
                            gatt?.discoverServices()
                        } catch (e: SecurityException) {
                            Log.e(TAG, "Missing connect permission for discoverServices")
                        }
                    }

                    override fun onServicesDiscovered(gatt: android.bluetooth.BluetoothGatt?, status: Int) {
                        if (status == android.bluetooth.BluetoothGatt.GATT_SUCCESS) {
                            val service = gatt?.getService(MESH_SERVICE_UUID)
                            val characteristic = service?.getCharacteristic(MESH_CHARACTERISTIC_UUID)
                            if (characteristic != null) {
                                characteristic.value = payloadBytes
                                try {
                                    gatt.writeCharacteristic(characteristic)
                                } catch (e: SecurityException) {
                                    Log.e(TAG, "Missing connect permission for writeCharacteristic")
                                }
                            } else {
                                try { gatt?.close() } catch (e: SecurityException) {}
                            }
                        } else {
                            try { gatt?.close() } catch (e: SecurityException) {}
                        }
                    }

                    override fun onCharacteristicWrite(gatt: android.bluetooth.BluetoothGatt?, characteristic: android.bluetooth.BluetoothGattCharacteristic?, status: Int) {
                        try { gatt?.close() } catch (e: SecurityException) {}
                    }
                }
                device.connectGatt(context, false, gattCallback)
            } catch (e: SecurityException) {
                Log.e(TAG, "SecurityException in connectGatt: ${e.message}")
            } catch (e: Exception) {
                Log.e(TAG, "Exception connecting: ${e.message}")
            }
        }
    }

    private fun startSimulation() {
        simulationJob?.cancel()
        simulationJob = externalScope.launch(Dispatchers.IO) {
            Log.i(TAG, "Walkie-Talkie Mesh Network Simulator activated.")
            
            // Seed peer database
            val seedPeers = listOf(
                MeshPeer("ALICE-01", "Alice (Ridge Trail)", -68, 1, System.currentTimeMillis(), 85, true, "ACTIVE"),
                MeshPeer("BOB-02", "Bob (Canyon Peak)", -84, 2, System.currentTimeMillis() - 5000, 48, false, "ACTIVE"),
                MeshPeer("CHARLIE-03", "Charlie (Solar Cabin)", -93, 3, System.currentTimeMillis() - 15000, 99, false, "ECO")
            )
            repository.savePeers(seedPeers)

            var cycleCount = 0
            while (_isSimulationActive.value) {
                // Simulate periodic background activity (e.g. heartbeat packet broadcasts)
                delay(12000)
                cycleCount++

                // Retrieve peer list to fluctuate values
                val rssiDiff1 = (-5..5).random()
                val rssiDiff2 = (-8..8).random()
                val rssiDiff3 = (-4..4).random()

                val updatedPeers = listOf(
                    MeshPeer("ALICE-01", "Alice (Ridge Trail)", (-70 + rssiDiff1).coerceIn(-100, -30), 1, System.currentTimeMillis(), (85 - cycleCount / 10).coerceAtLeast(10), true, "ACTIVE"),
                    MeshPeer("BOB-02", "Bob (Canyon Peak)", (-84 + rssiDiff2).coerceIn(-100, -30), 2, System.currentTimeMillis(), (48 - cycleCount / 15).coerceAtLeast(10), false, "ACTIVE"),
                    MeshPeer("CHARLIE-03", "Charlie (Solar Cabin)", (-93 + rssiDiff3).coerceIn(-100, -30), 3, System.currentTimeMillis(), 99, false, "ECO")
                )
                repository.savePeers(updatedPeers)

                // Simulate incoming encrypted messages at certain intervals
                if (cycleCount == 1) {
                    repository.receiveSimulatedMessage(
                        senderName = "Alice",
                        senderId = "ALICE-01",
                        text = "Alice online. Connection is steady."
                    )
                } else if (cycleCount == 3) {
                    repository.receiveSimulatedMessage(
                        senderName = "Bob",
                        senderId = "BOB-02",
                        text = "Hiking around the peaks now. Audio sounds clear."
                    )
                } else if (cycleCount == 5) {
                    repository.receiveSimulatedMessage(
                        senderName = "Charlie",
                        senderId = "CHARLIE-03",
                        text = "Charlie here: Solar power working nicely, battery looks good."
                    )
                } else if (cycleCount == 7) {
                    // Send a simulated voice note message!
                    repository.receiveSimulatedMessage(
                        senderName = "Alice",
                        senderId = "ALICE-01",
                        text = "Simulated Voice Memo [5s]",
                        isVoice = true,
                        audioPath = "SIMULATED_ALICE_AUDIO",
                        durationSec = 5
                    )
                }
            }
        }
    }

    private fun stopSimulation() {
        simulationJob?.cancel()
        simulationJob = null
        externalScope.launch(Dispatchers.IO) {
            repository.clearPeers()
        }
        Log.i(TAG, "Walkie-Talkie Mesh Network Simulator deactivated.")
    }

    fun triggerSimulatedPing() {
        externalScope.launch(Dispatchers.IO) {
            val randomSender = listOf(
                Pair("Alice", "Alice here. Winds are picking up but signal is intact."),
                Pair("Bob", "Bob checking in. No cell coverage whatsoever down here."),
                Pair("Charlie", "Charlie: Transmission received. E2E encryption is functioning.")
            ).random()

            repository.receiveSimulatedMessage(
                senderName = randomSender.first,
                senderId = if (randomSender.first == "Alice") "ALICE-01" else if (randomSender.first == "Bob") "BOB-02" else "CHARLIE-03",
                text = randomSender.second
            )
        }
    }

    fun triggerSimulatedVoicePing() {
        externalScope.launch(Dispatchers.IO) {
            val randomPeer = listOf(Pair("Alice", "ALICE-01"), Pair("Bob", "BOB-02"), Pair("Charlie", "CHARLIE-03")).random()
            val duration = (3..8).random()
            repository.receiveSimulatedMessage(
                senderName = randomPeer.first,
                senderId = randomPeer.second,
                text = "Simulated Voice Memo [${duration}s]",
                isVoice = true,
                audioPath = "SIMULATED_PEER_AUDIO_${randomPeer.second}",
                durationSec = duration
            )
        }
    }
}
