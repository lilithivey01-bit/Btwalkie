package com.example

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.room.Room
import com.example.data.MeshDatabase
import com.example.data.MeshRepository
import com.example.ui.MeshViewModel
import com.example.ui.MeshViewModelFactory
import com.example.ui.screens.MeshTalkApp
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {

    private val db by lazy {
        Room.databaseBuilder(
            applicationContext,
            MeshDatabase::class.java, "meshtalk_database"
        ).fallbackToDestructiveMigration().build()
    }

    private val repository by lazy {
        MeshRepository(db.chatDao(), db.peerDao(), db.contactDao())
    }

    private val viewModel: MeshViewModel by viewModels {
        MeshViewModelFactory(applicationContext, repository)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        // Request notification permissions for Android 13+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 101)
        }

        // Start the MeshService foreground service to maintain connection and receive notifications
        val serviceIntent = Intent(this, MeshService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent)
        } else {
            startService(serviceIntent)
        }

        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                MeshTalkApp(viewModel = viewModel)
            }
        }
    }
}
