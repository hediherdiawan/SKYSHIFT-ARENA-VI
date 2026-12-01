package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.engine.combat.CombatUnit
import com.example.model.AircraftCategory
import com.example.model.AircraftType
import com.example.model.ArenaType
import com.example.model.DifficultyTier
import com.example.model.GameMode
import com.example.model.PerformanceQuality
import com.example.model.TeamColor
import com.example.ui.render.AircraftRenderer.drawCombatUnit
import com.example.ui.theme.AmberAlert
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.DeepSpaceNavy
import com.example.ui.theme.EmeraldShield
import com.example.ui.theme.PanelBorder
import com.example.ui.theme.PanelGlass
import com.example.ui.theme.TacticalSlate
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.SkyshiftViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeHangarScreen(
    viewModel: SkyshiftViewModel,
    onLaunchSolo: () -> Unit,
    onOpenMultiplayerLobby: () -> Unit
) {
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val lobby by viewModel.lobbyState.collectAsStateWithLifecycle()
    val previewTerrain by viewModel.previewTerrain.collectAsStateWithLifecycle()
    val audio by viewModel.audioSettings.collectAsStateWithLifecycle()
    val quality by viewModel.quality.collectAsStateWithLifecycle()
    val matchHistory by viewModel.matchHistory.collectAsStateWithLifecycle()
    val authMessage by viewModel.authDisplayMessage.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var showSettings by remember { mutableStateOf(false) }
    var showProfile by remember { mutableStateOf(false) }
    val personalDiff = DifficultyTier.fromName(profile?.personalMaxDifficulty)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(DeepSpaceNavy, TacticalSlate, DeepSpaceNavy)
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 860.dp)
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                // Top Header Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "SKYSHIFT ARENA VI",
                            style = MaterialTheme.typography.headlineMedium,
                            color = CyanElectric
                        )
                        Text(
                            text = "Pilot: ${profile?.callsign ?: "Commander"} • Solo Tier: ${personalDiff.displayName}",
                            style = MaterialTheme.typography.labelMedium,
                            color = AmberAlert
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        IconButton(
                            onClick = { showProfile = true },
                            modifier = Modifier.testTag("profile_button")
                        ) {
                            Icon(Icons.Default.Leaderboard, contentDescription = "Pilot Profile & History", tint = CyanElectric)
                        }
                        IconButton(
                            onClick = { showSettings = true },
                            modifier = Modifier.testTag("settings_button")
                        ) {
                            Icon(Icons.Default.Settings, contentDescription = "Audio & Graphics Settings", tint = TextPrimary)
                        }
                    }
                }
            }

            item {
                // Live Procedural Aerial Terrain Preview Card
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .border(1.5.dp, PanelBorder, RoundedCornerShape(18.dp))
                ) {
                    val bmp = previewTerrain?.bitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Procedural aerial terrain preview for ${lobby.selectedArena.displayName}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color(0xD9070D17))
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(14.dp)
                    ) {
                        Text(
                            text = "ARENA ${lobby.selectedArena.ordinal + 1}/10 • ${lobby.selectedArena.displayName.uppercase()}",
                            style = MaterialTheme.typography.titleMedium,
                            color = CyanElectric
                        )
                        Text(
                            text = lobby.selectedArena.subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary
                        )
                    }
                }
            }

            item {
                Text(
                    text = "BATTLEFIELD ARENAS (10 PROCEDURAL BIOMES)",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ArenaType.entries) { arena ->
                        val selected = lobby.selectedArena == arena
                        FilterChip(
                            selected = selected,
                            onClick = { viewModel.selectArena(arena) },
                            modifier = Modifier.testTag("arena_chip_${arena.id}"),
                            label = { Text(arena.displayName, style = MaterialTheme.typography.labelMedium) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CyanElectric.copy(alpha = 0.22f),
                                selectedLabelColor = CyanElectric
                            )
                        )
                    }
                }
            }

            item {
                Text(
                    text = "FLEET & ANOMALY AIRCRAFT",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(AircraftType.entries) { craft ->
                        val selected = lobby.selectedAircraft == craft
                        val isAnomaly = craft.category == AircraftCategory.ANOMALY
                        Column(
                            modifier = Modifier
                                .width(156.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (selected) Color(0xFF13263E) else PanelGlass)
                                .border(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) CyanElectric else PanelBorder,
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable { viewModel.selectAircraft(craft) }
                                .padding(10.dp)
                                .testTag("aircraft_card_${craft.id}"),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(modifier = Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val previewUnit = CombatUnit(
                                        id = "prev",
                                        callsign = craft.displayName,
                                        isBot = false,
                                        aircraft = craft,
                                        team = TeamColor.NONE,
                                        x = 0f,
                                        y = 0f,
                                        angleDeg = -90f,
                                        hp = craft.baseMaxHp,
                                        maxHp = craft.baseMaxHp,
                                        armor = craft.baseMaxArmor,
                                        maxArmor = craft.baseMaxArmor
                                    )
                                    drawCombatUnit(previewUnit, size.width / 2f, size.height / 2f, 1000L, false)
                                }
                            }
                            Text(
                                text = craft.displayName,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isAnomaly) AmberAlert else TextPrimary,
                                maxLines = 1
                            )
                            Text(
                                text = if (isAnomaly) "ANOMALY" else "CLASSIC",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isAnomaly) Color(0xFFE040FB) else TextSecondary
                            )
                            Spacer(Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                Icon(Icons.Default.Shield, contentDescription = null, tint = CyanElectric, modifier = Modifier.size(13.dp))
                                Text("${craft.baseMaxArmor.toInt()}", style = MaterialTheme.typography.labelSmall)
                                Icon(Icons.Default.Speed, contentDescription = null, tint = EmeraldShield, modifier = Modifier.size(13.dp))
                                Text("${craft.baseSpeed.toInt()}", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    text = "COMBAT MODE",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(GameMode.entries) { mode ->
                        FilterChip(
                            selected = lobby.selectedMode == mode,
                            onClick = { viewModel.selectMode(mode) },
                            modifier = Modifier.testTag("mode_chip_${mode.name}"),
                            label = { Text(mode.displayName, style = MaterialTheme.typography.labelMedium) }
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onLaunchSolo,
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp)
                            .testTag("launch_solo_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = CyanElectric, contentColor = DeepSpaceNavy)
                    ) {
                        Icon(Icons.Default.FlightTakeoff, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("SOLO / CONTINUOUS", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = onOpenMultiplayerLobby,
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp)
                            .testTag("open_lobby_button")
                    ) {
                        Icon(Icons.Default.Groups, contentDescription = null, tint = CyanElectric)
                        Spacer(Modifier.width(8.dp))
                        Text("TEAM & MULTIPLAYER", color = CyanElectric)
                    }
                }
            }
        }
    }

    if (showSettings) {
        ModalBottomSheet(onDismissRequest = { showSettings = false }, containerColor = TacticalSlate) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("PERFORMANCE & AUDIO", style = MaterialTheme.typography.titleMedium, color = CyanElectric)
                Text("Graphics Preset: ${quality.displayName}", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PerformanceQuality.entries.forEach { q ->
                        FilterChip(
                            selected = quality == q,
                            onClick = { viewModel.updateQuality(q) },
                            modifier = Modifier.testTag("quality_${q.name}"),
                            label = { Text(q.displayName) }
                        )
                    }
                }
                Text("Voice Volume (EN & ID): ${(audio.voiceVolume * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = audio.voiceVolume,
                    onValueChange = { viewModel.updateAudioSettings(audio.copy(voiceVolume = it)) }
                )
                Text("SFX Volume: ${(audio.sfxVolume * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = audio.sfxVolume,
                    onValueChange = { viewModel.updateAudioSettings(audio.copy(sfxVolume = it)) }
                )
                Text("Music Volume: ${(audio.musicVolume * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = audio.musicVolume,
                    onValueChange = { viewModel.updateAudioSettings(audio.copy(musicVolume = it)) }
                )
            }
        }
    }

    if (showProfile) {
        ModalBottomSheet(onDismissRequest = { showProfile = false }, containerColor = TacticalSlate) {
            var editCallsign by remember(profile) { mutableStateOf(profile?.callsign ?: "Commander") }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("PILOT PROFILE & CLOUD SYNC", style = MaterialTheme.typography.titleMedium, color = CyanElectric)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = editCallsign,
                        onValueChange = { editCallsign = it },
                        label = { Text("Callsign") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(onClick = { viewModel.updateCallsign(editCallsign) }) {
                        Text("Save")
                    }
                }
                Surface(color = PanelGlass, shape = RoundedCornerShape(10.dp)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = if (viewModel.isFirebaseProvisioned) "Firebase Cloud Active" else "Local Room Storage Active (Firebase awaiting project permission)",
                            style = MaterialTheme.typography.labelMedium,
                            color = AmberAlert
                        )
                        Text(
                            text = "Kills: ${profile?.totalKills ?: 0} • Score: ${profile?.totalScore ?: 0} • Matches: ${profile?.matchesPlayed ?: 0}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        if (authMessage != null) {
                            Text(authMessage ?: "", style = MaterialTheme.typography.labelSmall, color = CyanElectric)
                        }
                        Spacer(Modifier.height(4.dp))
                        Button(
                            onClick = { viewModel.signInWithGoogle(context) },
                            modifier = Modifier.testTag("google_sign_in_button")
                        ) {
                            Text("Sign in with Google")
                        }
                    }
                }
                Text("RECENT SORTIES (${matchHistory.size})", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                matchHistory.take(4).forEach { rec ->
                    Text(
                        text = "${rec.arena} • ${rec.aircraft} • ${rec.kills}K/${rec.deaths}D • ${rec.score} pts (${rec.difficulty})",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
    }
}
