package com.theworld.transition.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.theworld.transition.data.TransitionSettings
import com.theworld.transition.effect.DefaultArtwork
import com.theworld.transition.effect.TimeStopRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Interactive phone-frame simulator allowing the user to swipe up directly inside the app
 * to preview the Lock-to-Home Time-Stop transition and sound effect.
 */
@Composable
fun SimulatorPreviewCard(
    settings: TransitionSettings,
    onTriggerSound: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val renderer = remember { TimeStopRenderer() }

    var backdrop by remember { mutableStateOf<Bitmap?>(null) }
    var dragProgress by remember { mutableFloatStateOf(0f) }
    var unlockedMode by remember { mutableStateOf(false) }
    val animProgress = remember { Animatable(0f) }

    LaunchedEffect(settings.customWallpaperUri) {
        val loaded = withContext(Dispatchers.IO) {
            DefaultArtwork.loadOrGenerateBackdrop(
                context = context,
                customUri = settings.customWallpaperUri,
                width = 540,
                height = 1080
            )
        }
        val old = backdrop
        backdrop = loaded
        if (old != null && old !== loaded) {
            old.recycle()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            backdrop?.recycle()
            backdrop = null
        }
    }

    val effectiveProgress = if (animProgress.isRunning || unlockedMode) {
        animProgress.value
    } else {
        dragProgress * 0.34f
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .width(220.dp)
                .aspectRatio(9f / 18.5f)
                .clip(RoundedCornerShape(32.dp))
                .border(3.dp, Color(0xFF475569), RoundedCornerShape(32.dp))
                .background(Color(0xFF070514))
                .pointerInput(settings) {
                    detectVerticalDragGestures(
                        onDragStart = {
                            if (unlockedMode) return@detectVerticalDragGestures
                            dragProgress = 0f
                        },
                        onVerticalDrag = { _, dragAmount ->
                            if (unlockedMode) return@detectVerticalDragGestures
                            val delta = -dragAmount / (size.height * 0.42f)
                            dragProgress = (dragProgress + delta).coerceIn(0f, 1f)
                        },
                        onDragEnd = {
                            if (unlockedMode) return@detectVerticalDragGestures
                            if (dragProgress >= 0.25f) {
                                scope.launch {
                                    unlockedMode = true
                                    onTriggerSound()
                                    val startP = (dragProgress * 0.34f).coerceAtLeast(0.14f)
                                    animProgress.snapTo(startP)
                                    animProgress.animateTo(
                                        targetValue = 1f,
                                        animationSpec = tween(
                                            durationMillis = (settings.durationMs * 0.85f)
                                                .toInt()
                                                .coerceIn(500, 2000),
                                            easing = LinearEasing
                                        )
                                    )
                                    delay(950)
                                    animProgress.snapTo(0f)
                                    dragProgress = 0f
                                    unlockedMode = false
                                }
                            } else {
                                dragProgress = 0f
                            }
                        },
                        onDragCancel = {
                            if (!unlockedMode) dragProgress = 0f
                        }
                    )
                }
        ) {
            val bmp = backdrop
            if (bmp != null) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    renderer.drawBackdropTransition(
                        canvas = drawContext.canvas.nativeCanvas,
                        width = size.width,
                        height = size.height,
                        backdrop = bmp,
                        progress = effectiveProgress,
                        settings = settings
                    )
                }
            }

            // Lock screen UI vs Home screen dock
            val lockUiAlpha = if (unlockedMode) {
                (1f - effectiveProgress * 3.5f).coerceIn(0f, 1f)
            } else {
                (1f - dragProgress * 1.4f).coerceIn(0f, 1f)
            }

            val homeUiAlpha = if (unlockedMode) {
                ((effectiveProgress - 0.16f) / 0.24f).coerceIn(0f, 1f)
            } else {
                0f
            }

            // Notch / Dynamic Island
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 10.dp)
                    .width(64.dp)
                    .height(16.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black)
            )

            // Simulated Lock Screen Clock & Icons
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 42.dp, bottom = 16.dp, start = 16.dp, end = 16.dp)
                    .alpha(lockUiAlpha),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Çar 14 Eki",
                        color = Color(0xFFE2E8F0),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "13:26",
                        color = Color.White,
                        fontSize = 42.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(0x66000000)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FlashlightOn,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(0x66000000)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CameraAlt,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Yukarı kaydır",
                        color = Color(0xDDE2E8F0),
                        fontSize = 10.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .width(72.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color.White)
                    )
                }
            }

            // Simulated Home Screen Dock when transition hits Home Screen
            if (homeUiAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 12.dp, vertical = 14.dp)
                        .fillMaxWidth()
                        .alpha(homeUiAlpha)
                        .clip(RoundedCornerShape(18.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color(0x881E293B), Color(0x88312E81))
                            )
                        )
                        .padding(vertical = 8.dp, horizontal = 10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        listOf(
                            Icons.Rounded.Phone to Color(0xFF22C55E),
                            Icons.Rounded.Public to Color(0xFF38BDF8),
                            Icons.Rounded.Home to Color(0xFFA855F7),
                            Icons.Rounded.MusicNote to Color(0xFFF43F5E)
                        ).forEach { (icon, tint) ->
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(tint),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Önizleme ekranını parmağınla yukarı kaydır",
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFF94A3B8)
        )
    }
}
