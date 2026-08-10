package com.example.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

fun generateRandomDeviceId(): String {
    val num = (100..999).random()
    val let1 = ('A'..'Z').random()
    val let2 = ('A'..'Z').random()
    return "ME-$num$let1$let2"
}

@Entity(tableName = "chat_messages")
data class ChatMessage(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val senderName: String,
    val senderId: String,
    val payloadEncrypted: String,
    val timestamp: Long = System.currentTimeMillis(),
    val isVoice: Boolean = false,
    val audioPath: String? = null,
    val durationSec: Int = 0,
    val encryptionKeyName: String = "SIERRA-DELTA-MESH-9"
)

@Entity(tableName = "mesh_peers")
data class MeshPeer(
    @PrimaryKey val peerId: String,
    val callSign: String,
    val signalStrength: Int, // RSSI in dBm
    val hopCount: Int,
    val lastSeen: Long = System.currentTimeMillis(),
    val batteryPercent: Int = 100,
    val isDirect: Boolean = true,
    val status: String = "ACTIVE", // "ACTIVE", "ECO", "OFFLINE"
    val currentFrequency: String = ""
)

@Entity(tableName = "local_profile")
data class LocalProfile(
    @PrimaryKey val id: Int = 1,
    val username: String = "ECHO-LEADER",
    val avatarEmoji: String = "🛡️",
    val isPrivate: Boolean = false,
    val deviceId: String = generateRandomDeviceId()
)

@Entity(tableName = "mesh_contacts")
data class MeshContact(
    @PrimaryKey val contactId: String,
    val username: String,
    val avatarEmoji: String = "📡",
    val status: String, // "DISCOVERED", "REQUEST_SENT", "REQUEST_RECEIVED", "ACCEPTED"
    val isPrivate: Boolean = false,
    val lastSeen: Long = System.currentTimeMillis()
)

@Dao
interface ChatDao {
    @Query("SELECT * FROM chat_messages ORDER BY timestamp ASC")
    fun getAllMessages(): Flow<List<ChatMessage>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessage)

    @Query("DELETE FROM chat_messages")
    suspend fun clearAllMessages()
}

@Dao
interface PeerDao {
    @Query("SELECT * FROM mesh_peers ORDER BY lastSeen DESC")
    fun getAllPeers(): Flow<List<MeshPeer>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPeer(peer: MeshPeer)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPeers(peers: List<MeshPeer>)

    @Query("DELETE FROM mesh_peers WHERE peerId = :peerId")
    suspend fun deletePeer(peerId: String)

    @Query("DELETE FROM mesh_peers")
    suspend fun clearAllPeers()
}

@Dao
interface ContactDao {
    @Query("SELECT * FROM mesh_contacts ORDER BY lastSeen DESC")
    fun getAllContacts(): Flow<List<MeshContact>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertContact(contact: MeshContact)

    @Query("DELETE FROM mesh_contacts WHERE contactId = :contactId")
    suspend fun deleteContact(contactId: String)

    @Query("SELECT * FROM local_profile WHERE id = 1")
    fun getLocalProfileFlow(): Flow<LocalProfile?>

    @Query("SELECT * FROM local_profile WHERE id = 1")
    suspend fun getLocalProfile(): LocalProfile?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLocalProfile(profile: LocalProfile)

    @Query("DELETE FROM mesh_contacts")
    suspend fun clearAllContacts()
}

@Database(entities = [ChatMessage::class, MeshPeer::class, MeshContact::class, LocalProfile::class], version = 4, exportSchema = false)
abstract class MeshDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao
    abstract fun peerDao(): PeerDao
    abstract fun contactDao(): ContactDao

    companion object {
        @Volatile
        private var INSTANCE: MeshDatabase? = null

        fun getDatabase(context: Context): MeshDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    MeshDatabase::class.java,
                    "meshtalk_database"
                )
                .fallbackToDestructiveMigration()
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}

