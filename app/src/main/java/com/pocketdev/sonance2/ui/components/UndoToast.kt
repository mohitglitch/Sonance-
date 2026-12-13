package com.pocketdev.sonance2.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketdev.sonance2.ui.theme.SonanceTheme
import com.pocketdev.sonance2.util.LocalHaptics
import kotlinx.coroutines.delay

@Stable
class UndoToastState {

    var isVisible by mutableStateOf(false)
        private set

    var message by mutableStateOf("")
        private set

    private var onUndoCallback: (() -> Unit)? = null

    var durationMs by mutableLongStateOf(5000L)
        private set

    var triggerId by mutableLongStateOf(0L)
        private set

    fun show(message: String, onUndo: () -> Unit, durationMs: Long = 5000L) {
        this.message = message
        this.onUndoCallback = onUndo
        this.durationMs = durationMs
        this.triggerId++
        this.isVisible = true
    }

    fun performUndo() {
        onUndoCallback?.invoke()
        dismiss()
    }

    fun dismiss() {
        isVisible = false
        onUndoCallback = null
    }
}

@Composable
fun rememberUndoToastState(): UndoToastState {
    return remember { UndoToastState() }
}

@Composable
fun UndoToastHost(
    state: UndoToastState,
    modifier: Modifier = Modifier,
) {
    val colors = SonanceTheme.colors
    val haptics = LocalHaptics.current

    LaunchedEffect(state.isVisible, state.triggerId, state.durationMs) {
        if (state.isVisible) {
            delay(state.durationMs)
            state.dismiss()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(bottom = 96.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        AnimatedVisibility(
            visible = state.isVisible,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
        ) {
            val shape = RoundedCornerShape(16.dp)

            Surface(
                modifier = Modifier
                    .padding(horizontal = 20.dp)
                    .fillMaxWidth()
                    .frostedGlassSurface(
                        shape = shape,
                        elevated = true,
                        elevation = 6.dp
                    ),
                shape = shape,
                color = Color.Transparent,
                shadowElevation = 0.dp,
            ) {
                Row(
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = state.message,
                        color = colors.textPrimary,
                        fontSize = 14.sp,
                        modifier = Modifier.weight(1f),
                    )

                    TextButton(
                        onClick = {
                            haptics.medium()
                            state.performUndo()
                        },
                        modifier = Modifier.semantics { role = Role.Button },
                    ) {
                        Text(
                            text = "Undo",
                            color = colors.accent,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                        )
                    }
                }
            }
        }
    }
}
