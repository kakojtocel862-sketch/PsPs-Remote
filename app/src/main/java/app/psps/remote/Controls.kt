package app.psps.remote

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Кнопка пульта в стиле Material 3 Expressive: при нажатии «перетекает» из круга/пилюли
 * в более квадратную форму на пружине и окрашивается в акцентный цвет.
 * repeat = true — удержание повторяет нажатие (стрелки).
 */
@Composable
fun PressButton(
    onPress: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    repeat: Boolean = false,
    round: Boolean = false,
    container: Color = MaterialTheme.colorScheme.secondaryContainer,
    content: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    label: @Composable () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val action by rememberUpdatedState(onPress)
    var pressed by remember { mutableStateOf(false) }
    val pct by animateIntAsState(
        if (pressed) 28 else 50,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium), label = "shape",
    )
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val bg by animateColorAsState(if (pressed) primary else container, label = "bg")
    val fg by animateColorAsState(if (pressed) onPrimary else content, label = "fg")

    Box(
        modifier
            .then(if (round) Modifier.aspectRatio(1f) else Modifier.height(56.dp))
            .clip(RoundedCornerShape(pct))
            .background(bg)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onClick(label = description) { action(); true }
            }
            .pointerInput(repeat) {
                detectTapGestures(onPress = {
                    pressed = true
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    action()
                    val job = if (repeat) scope.launch {
                        delay(400)
                        while (true) { action(); delay(90) }
                    } else null
                    try { tryAwaitRelease() } finally { job?.cancel(); pressed = false }
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides fg) {
            ProvideTextStyle(MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)) { label() }
        }
    }
}

/** Крестовина 3×3: любая из пяти позиций может отсутствовать. */
@Composable
fun Pad3(
    modifier: Modifier = Modifier,
    up: (@Composable () -> Unit)? = null,
    left: (@Composable () -> Unit)? = null,
    center: (@Composable () -> Unit)? = null,
    right: (@Composable () -> Unit)? = null,
    down: (@Composable () -> Unit)? = null,
) {
    @Composable
    fun androidx.compose.foundation.layout.RowScope.Cell(c: (@Composable () -> Unit)?) {
        Box(Modifier.weight(1f).aspectRatio(1f).padding(3.dp)) { c?.invoke() }
    }
    Column(modifier) {
        Row { Cell(null); Cell(up); Cell(null) }
        Row { Cell(left); Cell(center); Cell(right) }
        Row { Cell(null); Cell(down); Cell(null) }
    }
}
