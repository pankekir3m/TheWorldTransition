package com.theworld.transition

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwipeUp
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.theworld.transition.audio.TimeStopAudioPlayer
import com.theworld.transition.data.PaletteStyle
import com.theworld.transition.data.TransitionPreferences
import com.theworld.transition.data.TransitionSettings
import com.theworld.transition.service.ServiceDiagnostics
import com.theworld.transition.service.UnlockTransitionService
import com.theworld.transition.ui.SimulatorPreviewCard
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private lateinit var preferences: TransitionPreferences
    private lateinit var audioPlayer: TimeStopAudioPlayer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        preferences = TransitionPreferences(applicationContext)
        audioPlayer = TimeStopAudioPlayer(applicationContext)

        setContent {
            val scheme = darkColorScheme(
                primary = Color(0xFFD946EF),
                secondary = Color(0xFF38BDF8),
                background = Color(0xFF070514),
                surface = Color(0xFF120E29)
            )
            MaterialTheme(colorScheme = scheme) {
                TheWorldAppScreen(
                    preferences = preferences,
                    onPlayPreviewSound = { settings -> audioPlayer.play(settings) }
                )
            }
        }
    }

    override fun onDestroy() {
        audioPlayer.release()
        super.onDestroy()
    }
}

@Composable
private fun TheWorldAppScreen(
    preferences: TransitionPreferences,
    onPlayPreviewSound: (TransitionSettings) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val settings by preferences.settingsFlow.collectAsState(initial = TransitionSettings())
    val diagnostics by ServiceDiagnostics.state.collectAsState()

    var hasOverlayPermission by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var isBatteryExempt by remember { mutableStateOf(isIgnoringBatteryOptimizations(context)) }
    var hasNotificationPermission by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        )
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasOverlayPermission = Settings.canDrawOverlays(context)
                isBatteryExempt = isIgnoringBatteryOptimizations(context)
                hasNotificationPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
                } else {
                    true
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Keep foreground service synchronized when permissions and toggle are enabled
    LaunchedEffect(settings.serviceEnabled, hasOverlayPermission) {
        if (settings.serviceEnabled && hasOverlayPermission) {
            UnlockTransitionService.start(context)
        } else {
            UnlockTransitionService.stop(context)
        }
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationPermission = granted
    }

    val soundPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            scope.launch {
                preferences.update { it.copy(customSoundUri = uri.toString()) }
            }
        }
    }

    val wallpaperPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            scope.launch {
                preferences.update { it.copy(customWallpaperUri = uri.toString()) }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF070514), Color(0xFF130D2E), Color(0xFF09061A))
                )
            )
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "THE WORLD TRANSITION",
                    color = Color(0xFFF8FAFC),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.sp
                )
                Text(
                    text = "Kilit ekranından ana ekrana zaman durdurma geçişi",
                    color = Color(0xFF94A3B8),
                    fontSize = 12.sp
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (settings.serviceEnabled && hasOverlayPermission) {
                            Color(0x3322C55E)
                        } else {
                            Color(0x33F59E0B)
                        }
                    )
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(
                    text = if (settings.serviceEnabled && hasOverlayPermission) "AKTİF" else "KURULUM",
                    color = if (settings.serviceEnabled && hasOverlayPermission) {
                        Color(0xFF4ADE80)
                    } else {
                        Color(0xFFFBBF24)
                    },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Interactive Simulator Card
        SectionCard(title = "Canlı Kaydırma Önizlemesi") {
            SimulatorPreviewCard(
                settings = settings,
                onTriggerSound = { onPlayPreviewSound(settings) }
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        if (!hasOverlayPermission) {
                            openOverlaySettings(context)
                        } else if (settings.useSwipeLockScreen) {
                            UnlockTransitionService.triggerTestSwipeLock(context)
                        } else {
                            UnlockTransitionService.triggerTestOverlay(context)
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD946EF))
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Gerçek Ekranda Test Et", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Permissions & Service Activation
        SectionCard(title = "İzinler ve Servis Kontrolü") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Kilit Açma Geçişini Etkinleştir",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    )
                    Text(
                        text = "Canlı duvar kağıdı değildir; mevcut duvar kağıdınız korunur.",
                        color = Color(0xFF94A3B8),
                        fontSize = 12.sp
                    )
                }
                Switch(
                    checked = settings.serviceEnabled,
                    onCheckedChange = { enabled ->
                        scope.launch { preferences.update { it.copy(serviceEnabled = enabled) } }
                    },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = Color(0xFFD946EF))
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            PermissionRow(
                title = "Diğer Uygulamaların Üzerinde Göster",
                subtitle = if (hasOverlayPermission) "İzin verildi — ana ekran üzerinde oynatılabilir" else "Geçiş animasyonu için zorunlu izin",
                granted = hasOverlayPermission,
                onClick = { openOverlaySettings(context) }
            )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Spacer(modifier = Modifier.height(8.dp))
                PermissionRow(
                    title = "Bildirim İzni (Arka Plan Servisi)",
                    subtitle = if (hasNotificationPermission) "İzin verildi" else "Servisin kesintisiz çalışması için izin ver",
                    granted = hasNotificationPermission,
                    onClick = { notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            PermissionRow(
                title = "Pil Optimizasyonu Muafiyeti",
                subtitle = if (isBatteryExempt) "Kısıtlama yok — arka planda kapatılmaz" else "Xiaomi/Samsung cihazlarda arka plan kesilmesini önlemek için aç",
                granted = isBatteryExempt,
                onClick = { openBatteryOptimizationSettings(context) }
            )

            Spacer(modifier = Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF0B081B))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = if (diagnostics.serviceRunning) "Arka Plan Servisi: ÇALIŞIYOR" else "Arka Plan Servisi: BEKLEMEDE",
                    color = if (diagnostics.serviceRunning) Color(0xFF4ADE80) else Color(0xFFFBBF24),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Son olay: ${diagnostics.lastEvent}",
                    color = Color(0xFF94A3B8),
                    fontSize = 11.sp
                )
                if (diagnostics.lastError != null) {
                    Text(
                        text = "Hata: ${diagnostics.lastError}",
                        color = Color(0xFFF87171),
                        fontSize = 11.sp
                    )
                }
            }
        }

        // Transition Trigger Mode
        SectionCard(title = "Geçiş Çalışma Modu") {
            ModeChoiceCard(
                selected = !settings.useSwipeLockScreen,
                icon = Icons.Rounded.LockOpen,
                title = "Sistem Kilidi Açılışında Üst Katman",
                description = "Kendi kilit ekranını kaydırıp ana ekrana geçtiğin anda şok dalgası + ses efekti doğrudan ana ekranın üzerinde patlar.",
                onClick = {
                    scope.launch { preferences.update { it.copy(useSwipeLockScreen = false) } }
                }
            )
            Spacer(modifier = Modifier.height(8.dp))
            ModeChoiceCard(
                selected = settings.useSwipeLockScreen,
                icon = Icons.Rounded.SwipeUp,
                title = "İnteraktif Kaydırmalı Kilit Ekranı",
                description = "Ekran açıldığında parmağını yukarı kaydırırken birebir senkronize piksel negatifleşmesi + şok dalgası ile ana ekrana geçer.",
                onClick = {
                    scope.launch { preferences.update { it.copy(useSwipeLockScreen = true) } }
                }
            )
        }

        // Visual & Sound Customization
        SectionCard(title = "Efekt, Ses ve Görsel Ayarları") {
            // Palette Picker
            Text("Renk Paleti", color = Color(0xFFE2E8F0), fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Spacer(modifier = Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PaletteStyle.entries.forEach { style ->
                    val selected = settings.paletteStyle == style
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) Color(0x2AD946EF) else Color(0xFF1A1438))
                            .border(
                                1.dp,
                                if (selected) Color(0xFFD946EF) else Color(0xFF2D2554),
                                RoundedCornerShape(12.dp)
                            )
                            .clickable {
                                scope.launch { preferences.update { it.copy(paletteStyle = style) } }
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(Color(style.accentHex))
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(Color(style.secondaryHex))
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = style.label,
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Duration Slider
            Text(
                text = "Animasyon Süresi: ${settings.durationMs} ms",
                color = Color(0xFFE2E8F0),
                fontSize = 13.sp
            )
            Slider(
                value = settings.durationMs.toFloat(),
                onValueChange = { v ->
                    scope.launch { preferences.update { it.copy(durationMs = v.toInt()) } }
                },
                valueRange = 450f..1600f,
                colors = SliderDefaults.colors(thumbColor = Color(0xFFD946EF), activeTrackColor = Color(0xFFD946EF))
            )

            // Intensity Slider
            Text(
                text = "Negatif & Şok Dalgası Yoğunluğu: ${(settings.intensity * 100).toInt()}%",
                color = Color(0xFFE2E8F0),
                fontSize = 13.sp
            )
            Slider(
                value = settings.intensity,
                onValueChange = { v ->
                    scope.launch { preferences.update { it.copy(intensity = v) } }
                },
                valueRange = 0.35f..1f,
                colors = SliderDefaults.colors(thumbColor = Color(0xFF38BDF8), activeTrackColor = Color(0xFF38BDF8))
            )

            ToggleRow(
                label = "Roma Rakamlı Saat Halkası",
                checked = settings.showClockRing,
                onCheckedChange = { c -> scope.launch { preferences.update { it.copy(showClockRing = c) } } }
            )
            ToggleRow(
                label = "Merkez Mercek Kabarcıkları (Yumruk Dalgası)",
                checked = settings.showBubbleCluster,
                onCheckedChange = { c -> scope.launch { preferences.update { it.copy(showBubbleCluster = c) } } }
            )
            ToggleRow(
                label = "Time-Stop Ses Efekti",
                checked = settings.soundEnabled,
                onCheckedChange = { c -> scope.launch { preferences.update { it.copy(soundEnabled = c) } } }
            )

            if (settings.soundEnabled) {
                Text(
                    text = "Ses Seviyesi: ${(settings.soundVolume * 100).toInt()}%",
                    color = Color(0xFFE2E8F0),
                    fontSize = 13.sp
                )
                Slider(
                    value = settings.soundVolume,
                    onValueChange = { v ->
                        scope.launch { preferences.update { it.copy(soundVolume = v) } }
                    },
                    valueRange = 0.1f..1f,
                    colors = SliderDefaults.colors(thumbColor = Color(0xFFD946EF), activeTrackColor = Color(0xFFD946EF))
                )
                ToggleRow(
                    label = "Sessiz / Titreşim Modunda Çalma",
                    checked = settings.respectSilentMode,
                    onCheckedChange = { c -> scope.launch { preferences.update { it.copy(respectSilentMode = c) } } }
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { soundPickerLauncher.launch(arrayOf("audio/*")) },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.MusicNote, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Özel Ses Seç", fontSize = 12.sp)
                }
                if (settings.customSoundUri != null) {
                    OutlinedButton(
                        onClick = {
                            scope.launch { preferences.update { it.copy(customSoundUri = null) } }
                        }
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { wallpaperPickerLauncher.launch(arrayOf("image/*")) },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Kilit Görseli Seç (Mod 2 / Önizleme)", fontSize = 12.sp)
                }
                if (settings.customWallpaperUri != null) {
                    OutlinedButton(
                        onClick = {
                            scope.launch { preferences.update { it.copy(customWallpaperUri = null) } }
                        }
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF120E29))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = Color(0xFFD946EF),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    subtitle: String,
    granted: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF1A1438))
            .clickable(enabled = !granted, onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
            contentDescription = null,
            tint = if (granted) Color(0xFF4ADE80) else Color(0xFFFBBF24),
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(text = subtitle, color = Color(0xFF94A3B8), fontSize = 11.sp)
        }
        if (!granted) {
            Text(
                text = "İZİN VER",
                color = Color(0xFF38BDF8),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun ModeChoiceCard(
    selected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) Color(0x2838BDF8) else Color(0xFF1A1438))
            .border(
                1.dp,
                if (selected) Color(0xFF38BDF8) else Color(0xFF2D2554),
                RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) Color(0xFF38BDF8) else Color(0xFF94A3B8),
            modifier = Modifier.padding(top = 2.dp).size(20.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = description,
                color = Color(0xFF94A3B8),
                fontSize = 11.5.sp,
                lineHeight = 16.sp
            )
        }
    }
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, color = Color(0xFFE2E8F0), fontSize = 13.sp, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = Color(0xFF38BDF8))
        )
    }
}

private fun openOverlaySettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
        Uri.parse("package:${context.packageName}")
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
}

private fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

private fun openBatteryOptimizationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
}
