package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.service.JannatVoiceState

@Composable
fun JannatVoiceOrb(
    assistantName: String,
    voiceState: JannatVoiceState,
    rmsLevel: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    orbSize: Dp = 148.dp
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary

    val infiniteTransition = rememberInfiniteTransition(label = "jannat_orb_anim")
    val pulseProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse"
    )
    val rotationAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (voiceState == JannatVoiceState.THINKING) 2200 else 9000,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "rotation"
    )

    val rmsScale by animateFloatAsState(
        targetValue = when (voiceState) {
            JannatVoiceState.LISTENING -> 1f + (rmsLevel * 0.14f)
            JannatVoiceState.SPEAKING -> 1.05f + (pulseProgress * 0.06f)
            JannatVoiceState.THINKING -> 0.96f
            JannatVoiceState.IDLE -> 1f
        },
        animationSpec = spring(stiffness = 380f),
        label = "orb_scale"
    )

    val ringColor = when (voiceState) {
        JannatVoiceState.LISTENING -> primary
        JannatVoiceState.THINKING -> secondary
        JannatVoiceState.SPEAKING -> tertiary
        JannatVoiceState.IDLE -> primary.copy(alpha = 0.55f)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(orbSize + 44.dp)
    ) {
        Canvas(modifier = Modifier.size(orbSize + 44.dp)) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseRadius = (orbSize.toPx() / 2f)

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        ringColor.copy(alpha = if (voiceState == JannatVoiceState.IDLE) 0.16f else 0.36f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = size.minDimension / 2f
                ),
                radius = size.minDimension / 2f,
                center = center
            )

            if (voiceState == JannatVoiceState.LISTENING || voiceState == JannatVoiceState.SPEAKING) {
                val expand1 = baseRadius + (pulseProgress * 20.dp.toPx()) + (rmsLevel * 8.dp.toPx())
                val alpha1 = (1f - pulseProgress) * 0.65f
                drawCircle(
                    color = ringColor.copy(alpha = alpha1),
                    radius = expand1,
                    center = center,
                    style = Stroke(width = 2.5.dp.toPx())
                )

                val offsetProgress = (pulseProgress + 0.5f) % 1f
                val expand2 = baseRadius + (offsetProgress * 20.dp.toPx())
                val alpha2 = (1f - offsetProgress) * 0.45f
                drawCircle(
                    color = secondary.copy(alpha = alpha2),
                    radius = expand2,
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx())
                )
            }

            rotate(degrees = rotationAngle, pivot = center) {
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            primary,
                            secondary,
                            Color.Transparent,
                            primary.copy(alpha = 0.5f)
                        )
                    ),
                    startAngle = 0f,
                    sweepAngle = if (voiceState == JannatVoiceState.THINKING) 260f else 150f,
                    useCenter = false,
                    style = Stroke(
                        width = if (voiceState == JannatVoiceState.THINKING) 3.5.dp.toPx() else 2.2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                )
            }
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(orbSize)
                .scale(rmsScale)
                .minimumInteractiveComponentSize()
                .clip(CircleShape)
                .border(
                    width = 2.dp,
                    brush = Brush.linearGradient(listOf(primary, secondary)),
                    shape = CircleShape
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = androidx.compose.material3.ripple(bounded = true, color = primary),
                    role = Role.Button,
                    onClick = onClick
                )
                .testTag("jannat_orb_button")
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_jannat_girl_avatar),
                contentDescription = "$assistantName AI assistant avatar",
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(orbSize)
            )
        }
    }
}
