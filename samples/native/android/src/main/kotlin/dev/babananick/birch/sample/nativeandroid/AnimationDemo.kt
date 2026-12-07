package dev.babananick.birch.sample.nativeandroid

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun AnimationDemo() {
    var scale by remember { mutableStateOf(1f) }
    var panel by remember { mutableStateOf(0) }
    var visible by remember { mutableStateOf(true) }

    val animatedScale by animateFloatAsState(
        targetValue = scale,
        animationSpec = spring(stiffness = 400f),
        label = "scale",
    )
    val animatedGap by animateDpAsState(
        targetValue = if (visible) 16.dp else 0.dp,
        animationSpec = tween(durationMillis = 200),
        label = "gap",
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Animation demo", fontWeight = FontWeight.SemiBold)
        Text("scale: " + display(animatedScale))

        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(onClick = { scale *= 1.25f }) { Text("grow") }
            Button(onClick = { scale /= 1.25f }) { Text("shrink") }
        }

        Box(
            modifier = Modifier
                .width((animatedScale * 100).dp)
                .height((animatedScale * 60).dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(100.dp, 60.dp)
                    .graphicsLayer {
                        scaleX = animatedScale
                        scaleY = animatedScale
                    }
                    .background(Color(0xFF3D5AFE), RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "size",
                    fontSize = 12.sp,
                    color = Color.White,
                )
            }
        }

        Row {
            Button(onClick = { panel = 0 }) { Text("one") }
            Button(onClick = { panel = 1 }) { Text("two") }
        }
        Crossfade(
            targetState = panel,
            animationSpec = tween(durationMillis = 300),
            label = "panel",
        ) { state ->
            Text(
                text = if (state == 0) "panel one" else "panel two",
                fontSize = 20.sp,
            )
        }

        Button(onClick = { visible = !visible }) {
            Text(if (visible) "hide" else "show")
        }
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Text("now you see me")
        }
        Spacer(Modifier.height(animatedGap))
    }
}

private fun display(value: Float): String {
    val hundredths = (value * 100).toInt()
    val sign = if (hundredths < 0) "-" else ""
    val abs = if (hundredths < 0) -hundredths else hundredths
    return sign + (abs / 100) + "." + ((abs % 100) / 10) + (abs % 10)
}
