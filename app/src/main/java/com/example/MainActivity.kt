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
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                MeshTalkApp(viewModel = viewModel)
            }
        }
    }
}
