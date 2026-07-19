package com.example.data

import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map

class MeshRepository(
    private val chatDao: ChatDao,
    private val peerDao: PeerDao,
    private val contactDao: ContactDao
) {
    private val _groupKey = MutableStateFlow("SIERRA-DELTA-MESH-9")
    val groupKey: StateFlow<String> = _groupKey.asStateFlow()

    private val _callSign = MutableStateFlow("UNKNOWN")
    val callSign: StateFlow<String> = _callSign.asStateFlow()

    private val _myId = MutableStateFlow("UNKNOWN")
    val myId: StateFlow<String> = _myId.asStateFlow()

    init {
        // Load initial profile data
        kotlinx.coroutines.GlobalScope.launch {
            val profile = contactDao.getLocalProfile()
            if (profile != null) {
                _callSign.value = profile.username
                _myId.value = profile.deviceId
            } else {
                val dId = generateRandomDeviceId()
                _myId.value = dId
            }
        }
    }

    val localProfile: Flow<LocalProfile> = contactDao.getLocalProfileFlow()
        .map { it ?: LocalProfile() }

    val allContacts: Flow<List<MeshContact>> = contactDao.getAllContacts()

    fun updateGroupKey(newKey: String) {
        _groupKey.value = newKey
    }

    fun updateCallSign(newSign: String) {
        _callSign.value = newSign
    }

    fun updateMyId(newId: String) {
        _myId.value = newId
    }

    suspend fun saveLocalProfile(username: String, avatar: String, isPrivate: Boolean) {
        _callSign.value = username
        val existing = contactDao.getLocalProfile()
        val dId = existing?.deviceId ?: _myId.value
        _myId.value = dId
        val profile = LocalProfile(username = username, avatarEmoji = avatar, isPrivate = isPrivate, deviceId = dId)
        contactDao.insertLocalProfile(profile)
    }

    suspend fun addContact(peerId: String, username: String, avatar: String, status: String) {
        val contact = MeshContact(
            contactId = peerId,
            username = username,
            avatarEmoji = avatar,
            status = status,
            lastSeen = System.currentTimeMillis()
        )
        contactDao.insertContact(contact)
    }

    suspend fun removeContact(peerId: String) {
        contactDao.deleteContact(peerId)
    }

    suspend fun clearContacts() {
        contactDao.clearAllContacts()
    }

    val allMessages: Flow<List<ChatMessage>> = chatDao.getAllMessages()
    val allPeers: Flow<List<MeshPeer>> = peerDao.getAllPeers()

    suspend fun sendTextMessage(text: String): ChatMessage {
        val encrypted = MeshCrypto.encrypt(text, _groupKey.value)
        val msg = ChatMessage(
            senderName = _callSign.value,
            senderId = _myId.value,
            payloadEncrypted = encrypted,
            isVoice = false,
            encryptionKeyName = _groupKey.value
        )
        chatDao.insertMessage(msg)
        return msg
    }

    suspend fun sendVoiceMessage(audioPath: String, durationSec: Int): ChatMessage {
        val transcript = "Voice Memo [${durationSec}s]"
        val encrypted = MeshCrypto.encrypt(transcript, _groupKey.value)
        val msg = ChatMessage(
            senderName = _callSign.value,
            senderId = _myId.value,
            payloadEncrypted = encrypted,
            isVoice = true,
            audioPath = audioPath,
            durationSec = durationSec,
            encryptionKeyName = _groupKey.value
        )
        chatDao.insertMessage(msg)
        return msg
    }

    suspend fun receiveSimulatedMessage(senderName: String, senderId: String, text: String, isVoice: Boolean = false, audioPath: String? = null, durationSec: Int = 0) {
        val encrypted = MeshCrypto.encrypt(text, _groupKey.value)
        val msg = ChatMessage(
            senderName = senderName,
            senderId = senderId,
            payloadEncrypted = encrypted,
            isVoice = isVoice,
            audioPath = audioPath,
            durationSec = durationSec,
            encryptionKeyName = _groupKey.value
        )
        chatDao.insertMessage(msg)
    }

    suspend fun insertMessage(msg: ChatMessage) {
        chatDao.insertMessage(msg)
    }

    suspend fun savePeer(peer: MeshPeer) {
        peerDao.insertPeer(peer)
    }

    suspend fun savePeers(peers: List<MeshPeer>) {
        peerDao.insertPeers(peers)
    }

    suspend fun clearHistory() {
        chatDao.clearAllMessages()
        peerDao.clearAllPeers()
        contactDao.clearAllContacts()
    }

    suspend fun clearPeers() {
        peerDao.clearAllPeers()
    }
}
