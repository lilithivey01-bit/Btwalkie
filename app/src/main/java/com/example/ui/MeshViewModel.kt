package com.example.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.AudioPlayerManager
import com.example.data.AudioRecorderManager
import com.example.data.BluetoothMeshEngine
import com.example.data.ChatMessage
import com.example.data.MeshPeer
import com.example.data.MeshContact
import com.example.data.LocalProfile
import com.example.data.MeshRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

class MeshViewModel(
    private val context: Context,
    private val repository: MeshRepository
) : ViewModel() {

    val bleEngine = BluetoothMeshEngine(context, repository, viewModelScope)
    private val recorderManager = AudioRecorderManager(context)
    private val playerManager = AudioPlayerManager(context)

    // Data streams from Room
    val messages: StateFlow<List<ChatMessage>> = repository.allMessages
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val peers: StateFlow<List<MeshPeer>> = repository.allPeers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Profile & Contacts streams
    val localProfile: StateFlow<LocalProfile> = repository.localProfile
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LocalProfile())

    val contacts: StateFlow<List<MeshContact>> = repository.allContacts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Search Query for message history
    private val _messageSearchQuery = MutableStateFlow("")
    val messageSearchQuery = _messageSearchQuery.asStateFlow()

    fun updateMessageSearchQuery(query: String) {
        _messageSearchQuery.value = query
    }

    // Detector for running in the Android Emulator
    val isRunningInEmulator: Boolean by lazy {
        val fingerprint = android.os.Build.FINGERPRINT ?: ""
        val model = android.os.Build.MODEL ?: ""
        val manufacturer = android.os.Build.MANUFACTURER ?: ""
        val brand = android.os.Build.BRAND ?: ""
        val device = android.os.Build.DEVICE ?: ""
        val product = android.os.Build.PRODUCT ?: ""
        val hardware = android.os.Build.HARDWARE ?: ""
        
        fingerprint.startsWith("generic")
                || fingerprint.startsWith("unknown")
                || model.contains("google_sdk")
                || model.contains("Emulator")
                || model.contains("Android SDK built for x86")
                || manufacturer.contains("Genymotion")
                || (brand.startsWith("generic") && device.startsWith("generic"))
                || product == "google_sdk"
                || product.contains("sdk_gphone")
                || hardware == "goldfish"
                || hardware == "ranchu"
                || hardware == "vbox86"
                || android.os.Build.PRODUCT.startsWith("sdk_google")
    }

    init {
        // Collect localProfile and update repository CallSign and MyId
        viewModelScope.launch {
            repository.localProfile.collect { profile ->
                repository.updateCallSign(profile.username)
                repository.updateMyId(profile.deviceId)
            }
        }
        // No auto-start here: MeshTalkApp starts the mesh once, after the
        // Bluetooth permissions are granted. Starting here too runs before
        // permissions exist (SecurityException) and starts the mesh twice.
    }

    fun updateLocalProfile(username: String, avatar: String, isPrivate: Boolean) {
        viewModelScope.launch {
            repository.saveLocalProfile(username, avatar, isPrivate)
        }
    }

    fun addContact(peerId: String, username: String, avatar: String, status: String) {
        viewModelScope.launch {
            repository.addContact(peerId, username, avatar, status)
        }
    }

    fun removeContact(peerId: String) {
        viewModelScope.launch {
            repository.removeContact(peerId)
        }
    }

    // Config streams
    val tuningFrequency: StateFlow<Float> = repository.groupKey.map { key ->
        key.toFloatOrNull() ?: 144.00f
    }.stateIn(viewModelScope, SharingStarted.Eagerly, 144.00f)

    val groupKey: StateFlow<String> = repository.groupKey

    val callSign: StateFlow<String> = repository.callSign
    val myId: StateFlow<String> = repository.myId

    // UI Interactive States
    private val _isRecording = MutableStateFlow(false)
    val isRecording = _isRecording.asStateFlow()

    private val _recordingSeconds = MutableStateFlow(0)
    val recordingSeconds = _recordingSeconds.asStateFlow()

    private val _playingMessageId = MutableStateFlow<Int?>(null)
    val playingMessageId = _playingMessageId.asStateFlow()

    private var currentRecordingFile: File? = null
    private var recordingTimerJob: Job? = null

    // Pass-through engine streams
    val lowPowerMode = bleEngine.lowPowerMode
    val isPhysicalMeshRunning = bleEngine.isPhysicalMeshRunning
    val isBluetoothSupported = bleEngine.isBluetoothSupported
    val isBluetoothEnabled = bleEngine.isBluetoothEnabled
    val bleError = bleEngine.bleError
    val batteryProjectionHours = bleEngine.batteryProjectionHours
    val meshRadioFrequency = bleEngine.meshRadioFrequency

    fun refreshBluetoothState() {
        bleEngine.refreshBluetoothState()
    }

    fun sendText(text: String) {
        if (text.isBlank()) return
        viewModelScope.launch {
            val msg = repository.sendTextMessage(text)
            if (isPhysicalMeshRunning.value) {
                bleEngine.broadcastRealMessage(msg)
            }
        }
    }

    fun startRecordingAudio() {
        if (_isRecording.value) return
        
        val cacheFile = File(context.cacheDir, "mesh_voice_${System.currentTimeMillis()}.mp4")
        if (recorderManager.startRecording(cacheFile)) {
            currentRecordingFile = cacheFile
            _isRecording.value = true
            _recordingSeconds.value = 0
            
            // Start local coroutine timer
            recordingTimerJob?.cancel()
            recordingTimerJob = viewModelScope.launch {
                while (_isRecording.value) {
                    delay(1000)
                    _recordingSeconds.value += 1
                }
            }
        }
    }

    fun stopRecordingAudioAndSend() {
        if (!_isRecording.value) return
        _isRecording.value = false
        recordingTimerJob?.cancel()
        recordingTimerJob = null

        val finalFile = recorderManager.stopRecording()
        val duration = _recordingSeconds.value
        
        if (finalFile != null && finalFile.exists() && duration > 0) {
            viewModelScope.launch {
                val msg = repository.sendVoiceMessage(finalFile.absolutePath, duration)
                if (isPhysicalMeshRunning.value) {
                    bleEngine.broadcastRealMessage(msg)
                }
            }
        }
        currentRecordingFile = null
    }

    fun cancelRecordingAudio() {
        if (!_isRecording.value) return
        _isRecording.value = false
        recordingTimerJob?.cancel()
        recordingTimerJob = null
        
        recorderManager.stopRecording()
        currentRecordingFile?.delete()
        currentRecordingFile = null
    }

    fun playAudio(message: ChatMessage) {
        val audioPath = message.audioPath ?: return
        
        _playingMessageId.value = message.id
        playerManager.startPlayback(audioPath) {
            _playingMessageId.value = null
        }
    }

    fun stopPlayback() {
        playerManager.stopPlayback()
        _playingMessageId.value = null
    }

    fun toggleLowPowerMode(active: Boolean) {
        bleEngine.toggleLowPowerMode(active)
    }

    fun togglePhysicalMesh(active: Boolean) {
        if (active) {
            bleEngine.startRealBleMesh()
        } else {
            bleEngine.stopRealBleMesh()
        }
    }

    private var restartBleJob: kotlinx.coroutines.Job? = null

    fun updateGroupKey(newKey: String) {
        val oldKey = repository.groupKey.value
        repository.updateGroupKey(newKey)
        if (oldKey != newKey && bleEngine.isPhysicalMeshRunning.value) {
            restartBleJob?.cancel()
            restartBleJob = viewModelScope.launch {
                kotlinx.coroutines.delay(500)
                bleEngine.stopRealBleMesh()
                bleEngine.startRealBleMesh()
            }
        }
    }

    fun updateCallSign(newSign: String) {
        repository.updateCallSign(newSign)
    }

    fun clearAllData() {
        viewModelScope.launch {
            repository.clearHistory()
        }
    }

    override fun onCleared() {
        super.onCleared()
        playerManager.stopPlayback()
        recorderManager.stopRecording()
        bleEngine.stopRealBleMesh()
    }
}

class MeshViewModelFactory(
    private val context: Context,
    private val repository: MeshRepository
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(MeshViewModel::class.java)) {
            return MeshViewModel(context, repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
