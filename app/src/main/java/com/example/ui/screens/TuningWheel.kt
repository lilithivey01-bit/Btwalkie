package com.example.ui.screens

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowLeft
import androidx.compose.material.icons.filled.ArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun TuningWheel(
    currentFrequency: Float,
    onFrequencyChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var dragAccumulator by remember { mutableFloatStateOf(0f) }
    var localFrequency by remember { mutableFloatStateOf(currentFrequency) }
    
    // Sync local state when external state changes, but only if we're not actively dragging
    LaunchedEffect(currentFrequency) {
        if (dragAccumulator == 0f) {
            localFrequency = currentFrequency
        }
    }

    val view = LocalView.current
    
    // Sensitivity
    val dragSensitivity = 3f // pixels per 0.05 step

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(100.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(TacticalDark)
            .border(2.dp, TacticalBorder, RoundedCornerShape(8.dp))
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { 
                        localFrequency = currentFrequency
                        dragAccumulator = 0f
                    },
                    onDragEnd = { dragAccumulator = 0f },
                    onDragCancel = { dragAccumulator = 0f },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        dragAccumulator += dragAmount
                        
                        if (Math.abs(dragAccumulator) >= dragSensitivity) {
                            val steps = (dragAccumulator / dragSensitivity).toInt()
                            dragAccumulator -= steps * dragSensitivity
                            
                            // we want dragging right to increase, dragging left to decrease
                            var newFreq = localFrequency + (steps * 0.05f)
                            newFreq = (newFreq * 100f).roundToInt() / 100f // round to 2 decimals
                            
                            // Clamp frequency to standard VHF range, e.g., 144.00 to 148.00
                            if (newFreq < 144.00f) newFreq = 144.00f
                            if (newFreq > 148.00f) newFreq = 148.00f
                            
                            if (newFreq != localFrequency) {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                localFrequency = newFreq
                                onFrequencyChange(newFreq)
                            }
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        // Ticks visualization
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.ArrowLeft, contentDescription = null, tint = TacticalGreen.copy(alpha = 0.5f), modifier = Modifier.size(40.dp))
            
            // Frequency Display
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = String.format("%.2f", localFrequency),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 36.sp,
                    color = TacticalGreen
                )
                Text(
                    text = "MHz",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = TacticalGreen.copy(alpha = 0.7f)
                )
            }
            
            Icon(Icons.Default.ArrowRight, contentDescription = null, tint = TacticalGreen.copy(alpha = 0.5f), modifier = Modifier.size(40.dp))
        }
        
        // Reticle
        Box(
            modifier = Modifier
                .width(2.dp)
                .height(80.dp)
                .background(Color.Red.copy(alpha = 0.7f))
        )
    }
}
