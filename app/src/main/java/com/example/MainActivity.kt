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
        MeshDatabase.getDatabase(applicationContext)
    }

    private val repository by lazy {
        MeshRepository(db.chatDao(), db.peerDao(), db.contactDao())
    }

    private val viewModel: MeshViewModel by viewModels {
        MeshViewModelFactory(applicationContext, repository)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        val permissions = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(android.Manifest.permission.POST_NOTIFICATIONS)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permissions.add(android.Manifest.permission.BLUETOOTH_SCAN)
            permissions.add(android.Manifest.permission.BLUETOOTH_ADVERTISE)
            permissions.add(android.Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            permissions.add(android.Manifest.permission.ACCESS_FINE_LOCATION)
            permissions.add(android.Manifest.permission.ACCESS_COARSE_LOCATION)
        }
        permissions.add(android.Manifest.permission.RECORD_AUDIO)

        if (permissions.isNotEmpty()) {
            requestPermissions(permissions.toTypedArray(), 101)
        }

        // Start the MeshService
        val serviceIntent = Intent(this, MeshService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                startForegroundService(serviceIntent)
            } catch (e: Exception) {
                // Ignore if we lack permissions to start foreground service right away
            }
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
