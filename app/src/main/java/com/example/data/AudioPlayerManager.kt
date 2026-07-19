package com.example.data

import android.content.Context
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.ToneGenerator
import android.net.Uri
import android.util.Log
import java.io.File
import kotlin.concurrent.thread

class AudioPlayerManager(private val context: Context) {
    private val TAG = "MeshPlayer"
    private var mediaPlayer: MediaPlayer? = null
    private var toneGenerator: ToneGenerator? = null

    fun startPlayback(audioPath: String, onComplete: () -> Unit) {
        stopPlayback()

        // Check if this is a simulated audio note
        if (audioPath.startsWith("SIMULATED_")) {
            // Synthesize a cool walkie-talkie chirp & static tone!
            thread {
                try {
                    val tg = ToneGenerator(AudioManager.STREAM_MUSIC, 100)
                    toneGenerator = tg
                    // Start squeal chirp
                    tg.startTone(ToneGenerator.TONE_PROP_BEEP2, 180)
                    Thread.sleep(200)
                    // Static buzz / sequence
                    tg.startTone(ToneGenerator.TONE_SUP_DIAL, 400)
                    Thread.sleep(450)
                    tg.startTone(ToneGenerator.TONE_PROP_ACK, 250)
                    Thread.sleep(300)
                    tg.release()
                } catch (e: Exception) {
                    Log.e(TAG, "Error generating simulated audio: ${e.message}")
                } finally {
                    onComplete()
                }
            }
            return
        }

        // Real file playback
        try {
            val file = File(audioPath)
            if (!file.exists()) {
                Log.w(TAG, "File does not exist: $audioPath")
                onComplete()
                return
            }

            mediaPlayer = MediaPlayer().apply {
                setDataSource(context, Uri.fromFile(file))
                prepare()
                start()
                setOnCompletionListener {
                    stopPlayback()
                    onComplete()
                }
            }
            Log.i(TAG, "Real audio playback started: $audioPath")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to play audio: ${e.message}")
            onComplete()
        }
    }

    fun stopPlayback() {
        try {
            mediaPlayer?.apply {
                if (isPlaying) {
                    stop()
                }
                release()
            }
            mediaPlayer = null
            toneGenerator?.release()
            toneGenerator = null
        } catch (e: Exception) {
            Log.e(TAG, "Error releasing audio players: ${e.message}")
        }
    }
}
