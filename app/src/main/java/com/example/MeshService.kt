package com.example

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.room.Room
import com.example.data.ChatMessage
import com.example.data.MeshDatabase
import com.example.data.MeshRepository
import com.example.data.MeshCrypto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MeshService : Service() {

    private val job = SupervisorJob()
    private val scope = CoroutineScope(Dispatchers.IO + job)

    private val db by lazy {
        MeshDatabase.getDatabase(applicationContext)
    }

    private val repository by lazy {
        MeshRepository(db.chatDao(), db.peerDao(), db.contactDao())
    }

    private var maxMessageId = 0
    private val notifiedContactIds = mutableSetOf<String>()

    companion object {
        const val ACTION_STOP_SERVICE = "com.example.action.STOP_SERVICE"
        private const val PERMANENT_CHANNEL_ID = "meshtalk_permanent_channel"
        private const val EVENT_CHANNEL_ID = "meshtalk_event_channel"
        private const val PERMANENT_NOTIFICATION_ID = 1001
        private const val MESSAGE_NOTIFICATION_ID = 1002
        private const val CONTACT_NOTIFICATION_ID = 1003
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                startForeground(PERMANENT_NOTIFICATION_ID, buildPermanentNotification(), android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
            } catch (e: Exception) {
                startForeground(PERMANENT_NOTIFICATION_ID, buildPermanentNotification())
            }
        } else {
            startForeground(PERMANENT_NOTIFICATION_ID, buildPermanentNotification())
        }
        observeDatabase()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_SERVICE) {
            stopForeground(true)
            stopSelf()
            return START_NOT_STICKY
        }
        // Run persistent
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val permanentChannel = NotificationChannel(
                PERMANENT_CHANNEL_ID,
                "Background Connection Status",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps walkie-talkie active in the background"
                setShowBadge(false)
            }

            val eventChannel = NotificationChannel(
                EVENT_CHANNEL_ID,
                "Walkie-Talkie Notifications",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts for new messages and contact requests"
                enableVibration(true)
                setShowBadge(true)
            }

            manager.createNotificationChannel(permanentChannel)
            manager.createNotificationChannel(eventChannel)
        }
    }

    private fun buildPermanentNotification(): Notification {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntentFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val pendingIntent = PendingIntent.getActivity(this, 0, intent, pendingIntentFlags)

        val stopIntent = Intent(this, MeshService::class.java).apply {
            action = ACTION_STOP_SERVICE
        }
        val stopPendingIntent = PendingIntent.getService(this, 1, stopIntent, pendingIntentFlags)

        return NotificationCompat.Builder(this, PERMANENT_CHANNEL_ID)
            .setContentTitle("Walkie-Talkie Active")
            .setContentText("Keeping mesh network active in the background.")
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setOngoing(true)
            .setContentIntent(pendingIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopPendingIntent)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    private fun observeDatabase() {
        // Collect current state first to ignore old events
        scope.launch {
            try {
                // Initialize maximum message id
                val currentMessages = repository.allMessages.first()
                if (currentMessages.isNotEmpty()) {
                    maxMessageId = currentMessages.maxOf { it.id }
                }

                // Initialize contacts we already have to prevent notifying on startup
                val currentContacts = repository.allContacts.first()
                currentContacts.forEach {
                    if (it.status == "REQUEST_RECEIVED") {
                        notifiedContactIds.add(it.contactId)
                    }
                }
            } catch (e: Exception) {
                // Handle initial flow fetch errors gracefully
            }

            // Start active observation for new messages
            launch {
                repository.allMessages.collect { messagesList ->
                    val myId = repository.myId.value
                    val newMessages = messagesList.filter { it.id > maxMessageId }
                    
                    if (newMessages.isNotEmpty()) {
                        maxMessageId = messagesList.maxOf { it.id }
                        // Filter for incoming messages from other peers
                        val incoming = newMessages.filter { it.senderId != myId }
                        if (incoming.isNotEmpty()) {
                            val latest = incoming.last()
                            showNewMessageNotification(latest)
                        }
                    }
                }
            }

            // Start active observation for contact requests
            launch {
                repository.allContacts.collect { contactsList ->
                    val pendingIncoming = contactsList.filter { it.status == "REQUEST_RECEIVED" }
                    pendingIncoming.forEach { contact ->
                        if (!notifiedContactIds.contains(contact.contactId)) {
                            notifiedContactIds.add(contact.contactId)
                            showContactRequestNotification(contact.username)
                        }
                    }
                }
            }
        }
    }

    private fun showNewMessageNotification(message: ChatMessage) {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntentFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val pendingIntent = PendingIntent.getActivity(this, 1, intent, pendingIntentFlags)

        val decryptedText = MeshCrypto.decrypt(message.payloadEncrypted, repository.groupKey.value)
        val text = if (message.isVoice) "Sent a voice message" else decryptedText

        val notification = NotificationCompat.Builder(this, EVENT_CHANNEL_ID)
            .setContentTitle("New message from ${message.senderName}")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setContentIntent(pendingIntent)
            .build()

        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(MESSAGE_NOTIFICATION_ID, notification)
    }

    private fun showContactRequestNotification(senderName: String) {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntentFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val pendingIntent = PendingIntent.getActivity(this, 2, intent, pendingIntentFlags)

        val notification = NotificationCompat.Builder(this, EVENT_CHANNEL_ID)
            .setContentTitle("New Contact Request")
            .setContentText("$senderName wants to connect with you.")
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setContentIntent(pendingIntent)
            .build()

        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(CONTACT_NOTIFICATION_ID, notification)
    }
}
