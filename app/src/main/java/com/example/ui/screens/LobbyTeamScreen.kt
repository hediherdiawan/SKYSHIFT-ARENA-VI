package com.example.ui.screens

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.DifficultyTier
import com.example.model.TeamColor
import com.example.ui.theme.AmberAlert
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.DeepSpaceNavy
import com.example.ui.theme.PanelBorder
import com.example.ui.theme.PanelGlass
import com.example.ui.theme.TacticalSlate
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.SkyshiftViewModel

@Composable
fun LobbyTeamScreen(
    viewModel: SkyshiftViewModel,
    onBack: () -> Unit,
    onLaunchMultiplayer: () -> Unit
) {
    val lobby by viewModel.lobbyState.collectAsStateWithLifecycle()
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val effectiveDiff = viewModel.computeEffectiveLobbyDifficulty()
    val personalDiff = DifficultyTier.fromName(profile?.personalMaxDifficulty)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DeepSpaceNavy)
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("lobby_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = CyanElectric)
                    }
                    Column {
                        Text("MULTIPLAYER LOBBY & TEAMS", style = MaterialTheme.typography.headlineMedium, color = CyanElectric)
                        Text(
                            text = "Arena: ${lobby.selectedArena.displayName} • Mode: ${lobby.selectedMode.displayName}",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                    }
                }
            }

            item {
                // Difficulty Normalization Card
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(TacticalSlate)
                        .border(1.dp, PanelBorder, RoundedCornerShape(14.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("DIFFICULTY NORMALIZATION", style = MaterialTheme.typography.titleMedium, color = AmberAlert)
                    Text(
                        text = "Your Personal Tier: ${personalDiff.displayName}  |  Room Effective Tier: ${effectiveDiff.displayName}",
                        style = MaterialTheme.typography.labelMedium,
                        color = CyanElectric,
                        modifier = Modifier.testTag("room_effective_difficulty_text")
                    )
                    Text(
                        text = "Multiplayer rooms automatically use the lowest difficulty tier among joined players without overwriting your Solo progression.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { viewModel.addSimulatedPeer(DifficultyTier.NORMAL, TeamColor.RED) },
                            modifier = Modifier.testTag("add_normal_peer_button")
                        ) { Text("+ Normal Pilot") }
                        OutlinedButton(
                            onClick = { viewModel.addSimulatedPeer(DifficultyTier.NIGHTMARE, TeamColor.GREEN) },
                            modifier = Modifier.testTag("add_nightmare_peer_button")
                        ) { Text("+ Nightmare Pilot") }
                    }
                    lobby.peers.forEach { peer ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("${peer.callsign} • ${peer.team.displayName}", style = MaterialTheme.typography.labelMedium)
                            OutlinedButton(onClick = { viewModel.removePeer(peer.id) }) { Text("Remove") }
                        }
                    }
                }
            }

            item {
                // Team Selection
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(PanelGlass)
                        .border(1.dp, PanelBorder, RoundedCornerShape(14.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("TEAM SELECTION", style = MaterialTheme.typography.titleMedium, color = CyanElectric)
                        OutlinedButton(
                            onClick = { viewModel.randomizeTeam() },
                            modifier = Modifier.testTag("random_team_button")
                        ) {
                            Icon(Icons.Default.Casino, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Random Team")
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TeamColor.selectableTeams.forEach { team ->
                            val selected = lobby.selectedTeam == team
                            val teamColor = Color(team.colorHex)
                            val count = (if (selected) 1 else 0) + lobby.peers.count { it.team == team }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) teamColor.copy(alpha = 0.25f) else Color(0xFF0B1320))
                                    .border(if (selected) 2.dp else 1.dp, teamColor, RoundedCornerShape(10.dp))
                                    .clickable { viewModel.selectTeam(team) }
                                    .padding(vertical = 12.dp, horizontal = 6.dp)
                                    .testTag("team_select_${team.name}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(team.name, style = MaterialTheme.typography.labelMedium, color = teamColor)
                                    Text("Players: $count", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Host Auto Balance", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = lobby.botConfig.autoBalance,
                            onCheckedChange = { checked -> viewModel.updateBotConfig { it.copy(autoBalance = checked) } }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Dynamic Bot Reduction on Late Join", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = lobby.botConfig.dynamicBotReduction,
                            onCheckedChange = { checked -> viewModel.updateBotConfig { it.copy(dynamicBotReduction = checked) } }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Friendly Fire (Default OFF)", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = lobby.botConfig.friendlyFire,
                            onCheckedChange = { checked -> viewModel.updateBotConfig { it.copy(friendlyFire = checked) } }
                        )
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = lobby.wsServerUrl,
                    onValueChange = { viewModel.updateWsUrl(it) },
                    label = { Text("WebSocket Server URL (Optional Cloud Run ws:// or wss://)") },
                    placeholder = { Text("Leave blank for built-in authoritative server") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            item {
                Button(
                    onClick = onLaunchMultiplayer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("launch_multiplayer_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = CyanElectric, contentColor = DeepSpaceNavy)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (lobby.isMatchRunningInRoom) "LATE JOIN ACTIVE MATCH" else "START MULTIPLAYER MATCH",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
