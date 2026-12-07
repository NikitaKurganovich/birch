package dev.babananick.birch.example.samples

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.babananick.birch.animation.AnimatedVisibility
import dev.babananick.birch.animation.Crossfade
import dev.babananick.birch.animation.animateDpAsState
import dev.babananick.birch.animation.animateFloatAsState
import dev.babananick.birch.animation.fadeIn
import dev.babananick.birch.animation.fadeOut
import dev.babananick.birch.animation.spring
import dev.babananick.birch.animation.tween
import dev.babananick.birch.core.style.SolidColor
import dev.babananick.birch.core.style.style
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Alignment2D
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.FontWeight
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.height
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.ui.scale
import dev.babananick.birch.core.ui.size
import dev.babananick.birch.core.ui.width
import dev.babananick.birch.core.widgets.Box
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.Row
import dev.babananick.birch.core.widgets.Spacer
import dev.babananick.birch.core.widgets.Text

/**
 * Phase-E acceptance screen (ROADMAP §5): animated counter (spring), a
 * crossfading panel, and a fade visibility toggle — the same composition runs
 * on web, GTK4, and Android.
 */
@Composable
public fun AnimationDemo() {
    var scale by remember { mutableStateOf(1f) }
    var panel by remember { mutableStateOf(0) }
    var visible by remember { mutableStateOf(true) }

    val animatedScale by animateFloatAsState(scale, spring(stiffness = 400f))
    val animatedGap by animateDpAsState(if (visible) 16.dp else 0.dp, tween(durationMillis = 200))

    Column(
        modifier = Modifier.padding(16.dp),
        arrangement = Arrangement.spacedBy(12.dp),
        alignment = Alignment.Center,
    ) {
        Text("Animation demo", textStyle = TextStyle(fontWeight = FontWeight.SemiBold))

        // Animated value: each tap retargets the spring mid-flight.
        Text("scale: " + display(animatedScale))
        Row(
            arrangement = Arrangement.spacedBy(12.dp, Alignment.Center)
        ) {
            Button(onClick = { scale *= 1.25f }) { Text("grow") }
            Button(onClick = { scale /= 1.25f }) { Text("shrink") }
        }

        // Transform-based scale (Modifier.scale): the inner box is a fixed
        // 100x60 that paints scaled around its center. The outer box reserves
        // layout room matching the animated size, so the visual scale never
        // overlaps the elements above/below it.
        Box(
            modifier = Modifier
                .width((animatedScale * 100).dp)
                .height((animatedScale * 60).dp),
            alignment = Alignment2D.Center,
        ) {
            Box(
                modifier = Modifier.size(100.dp, 60.dp).scale(animatedScale),
                alignment = Alignment2D.Center,
                style = style {
                    background = SolidColor(Color(0xFF3D5AFEu))
                    cornerRadius = 8.dp
                },
            ) {
                Text(
                    "size",
                    textStyle = TextStyle(fontSize = 12.dp, color = Color.White),
                )
            }
        }

        // Crossfade between two panels.
        Row {
            Button(onClick = { panel = 0 }) { Text("one") }
            Button(onClick = { panel = 1 }) { Text("two") }
        }
        Crossfade(panel, animationSpec = tween(durationMillis = 300)) { state ->
            Text(if (state == 0) "panel one" else "panel two", textStyle = TextStyle(fontSize = 20.dp))
        }

        // Fade visibility with animated spacing.
        Button(onClick = { visible = !visible }) { Text(if (visible) "hide" else "show") }
        AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut()) {
            Text("now you see me")
        }
        Spacer(Modifier.height(animatedGap))
    }
}

/** Common-stdlib-safe two-decimal display (no String.format). */
private fun display(value: Float): String {
    val hundredths = (value * 100).toInt()
    val sign = if (hundredths < 0) "-" else ""
    val abs = if (hundredths < 0) -hundredths else hundredths
    return sign + (abs / 100) + "." + ((abs % 100) / 10) + (abs % 10)
}
