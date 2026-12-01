package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.AudioSettings
import com.example.audio.GameAudioDirector
import com.example.audio.SoundFx
import com.example.audio.VoiceLang
import com.example.data.CloudLeaderboardEntry
import com.example.data.CloudMatchRoom
import com.example.data.ConnectionStatus
import com.example.data.FirebaseAuthManager
import com.example.data.FirebaseEnvironmentConfig
import com.example.data.FirestoreSyncRepository
import com.example.data.LocalMatchRecordEntity
import com.example.data.LocalPilotProfileEntity
import com.example.data.MultiplayerWebSocketClient
import com.example.data.SkyshiftDatabase
import com.example.engine.combat.ArenaHudSnapshot
import com.example.engine.combat.AuthoritativeArenaEngine
import com.example.engine.combat.CombatAudioCallback
import com.example.engine.combat.ManualInputState
import com.example.engine.combat.RenderFrameSnapshot
import com.example.engine.combat.UpgradeStat
import com.example.engine.terrain.TerrainBundle
import com.example.engine.terrain.TerrainGenerator
import com.example.model.AircraftType
import com.example.model.ArenaType
import com.example.model.AutoControlConfig
import com.example.model.DifficultyTier
import com.example.model.DropItemType
import com.example.model.GameMode
import com.example.model.PerformanceQuality
import com.example.model.RoomBotConfig
import com.example.model.TeamColor
import com.example.model.WeaponType
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class LobbyPeer(
    val id: String,
    val callsign: String,
    val team: TeamColor,
    val personalDifficulty: DifficultyTier,
    val aircraft: AircraftType
)

data class LobbyConfigState(
    val selectedArena: ArenaType = ArenaType.MOUNTAIN_WARFARE,
    val selectedAircraft: AircraftType = AircraftType.STARSHIP_ENTERPRISE,
    val selectedMode: GameMode = GameMode.TEAM_DEATHMATCH,
    val selectedTeam: TeamColor = TeamColor.BLUE,
    val botConfig: RoomBotConfig = RoomBotConfig(),
    val peers: List<LobbyPeer> = emptyList(),
    val isMatchRunningInRoom: Boolean = false,
    val wsServerUrl: String = ""
)

class SkyshiftViewModel @JvmOverloads constructor(
    application: Application
) : AndroidViewModel(application) {

    private val db = SkyshiftDatabase.getInstance(application)
    private val pilotDao = db.pilotDao()
    val audioDirector = GameAudioDirector(application)
    val authManager = FirebaseAuthManager(application)
    private val firestoreRepo = FirestoreSyncRepository.create(application)
    val wsClient = MultiplayerWebSocketClient()

    val isFirebaseProvisioned: Boolean = FirebaseEnvironmentConfig.isFirebaseConfigured(application)

    val profile: StateFlow<LocalPilotProfileEntity?> = pilotDao.observeProfile()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val matchHistory: StateFlow<List<LocalMatchRecordEntity>> = pilotDao.observeMatches()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _lobbyState = MutableStateFlow(LobbyConfigState())
    val lobbyState: StateFlow<LobbyConfigState> = _lobbyState.asStateFlow()

    private val _autoControl = MutableStateFlow(AutoControlConfig())
    val autoControl: StateFlow<AutoControlConfig> = _autoControl.asStateFlow()

    private val _audioSettings = MutableStateFlow(AudioSettings())
    val audioSettings: StateFlow<AudioSettings> = _audioSettings.asStateFlow()

    private val _quality = MutableStateFlow(PerformanceQuality.HIGH)
    val quality: StateFlow<PerformanceQuality> = _quality.asStateFlow()

    private val _hudSnapshot = MutableStateFlow<ArenaHudSnapshot?>(null)
    val hudSnapshot: StateFlow<ArenaHudSnapshot?> = _hudSnapshot.asStateFlow()

    private val _renderFrame = MutableStateFlow<RenderFrameSnapshot?>(null)
    val renderFrame: StateFlow<RenderFrameSnapshot?> = _renderFrame.asStateFlow()

    private val _renderTick = MutableStateFlow(0L)
    val renderTick: StateFlow<Long> = _renderTick.asStateFlow()

    private val _previewTerrain = MutableStateFlow<TerrainBundle?>(null)
    val previewTerrain: StateFlow<TerrainBundle?> = _previewTerrain.asStateFlow()

    private val _authDisplayMessage = MutableStateFlow<String?>(null)
    val authDisplayMessage: StateFlow<String?> = _authDisplayMessage.asStateFlow()

    private val _cloudRooms = MutableStateFlow<List<CloudMatchRoom>>(emptyList())
    val cloudRooms: StateFlow<List<CloudMatchRoom>> = _cloudRooms.asStateFlow()

    private val _cloudLeaderboard = MutableStateFlow<List<CloudLeaderboardEntry>>(emptyList())
    val cloudLeaderboard: StateFlow<List<CloudLeaderboardEntry>> = _cloudLeaderboard.asStateFlow()

    val wsStatus: StateFlow<ConnectionStatus> = wsClient.status

    var activeEngine: AuthoritativeArenaEngine? = null
        private set

    private var simJob: Job? = null
    private var lastPeerCounter = 0

    init {
        viewModelScope.launch {
            val existing = pilotDao.getProfileOnce()
            if (existing == null) {
                pilotDao.upsertProfile(LocalPilotProfileEntity())
            } else {
                _quality.value = PerformanceQuality.entries.firstOrNull { it.name == existing.performanceQuality } ?: PerformanceQuality.HIGH
                val audio = AudioSettings(existing.voiceVolume, existing.sfxVolume, existing.musicVolume)
                _audioSettings.value = audio
                audioDirector.settings = audio
                _lobbyState.value = _lobbyState.value.copy(
                    selectedAircraft = AircraftType.fromId(existing.selectedAircraft)
                )
            }
            refreshTerrainPreview(_lobbyState.value.selectedArena, _quality.value)
        }
    }

    fun refreshTerrainPreview(arena: ArenaType, qual: PerformanceQuality) {
        viewModelScope.launch(Dispatchers.Default) {
            val bundle = TerrainGenerator.getOrGenerate(arena, qual)
            _previewTerrain.value = bundle
        }
    }

    fun selectArena(arena: ArenaType) {
        _lobbyState.value = _lobbyState.value.copy(selectedArena = arena)
        refreshTerrainPreview(arena, _quality.value)
    }

    fun selectAircraft(aircraft: AircraftType) {
        _lobbyState.value = _lobbyState.value.copy(selectedAircraft = aircraft)
        viewModelScope.launch {
            val curr = pilotDao.getProfileOnce() ?: LocalPilotProfileEntity()
            pilotDao.upsertProfile(curr.copy(selectedAircraft = aircraft.id))
        }
    }

    fun selectMode(mode: GameMode) {
        _lobbyState.value = _lobbyState.value.copy(selectedMode = mode)
    }

    fun selectTeam(team: TeamColor) {
        _lobbyState.value = _lobbyState.value.copy(selectedTeam = team)
    }

    fun randomizeTeam() {
        val randomTeam = TeamColor.selectableTeams.random()
        selectTeam(randomTeam)
    }

    fun updateBotConfig(transform: (RoomBotConfig) -> RoomBotConfig) {
        _lobbyState.value = _lobbyState.value.copy(botConfig = transform(_lobbyState.value.botConfig))
    }

    fun updateWsUrl(url: String) {
        _lobbyState.value = _lobbyState.value.copy(wsServerUrl = url)
    }

    fun updateCallsign(name: String) {
        val clean = name.trim().take(24)
        if (clean.length < 3) return
        viewModelScope.launch {
            val curr = pilotDao.getProfileOnce() ?: LocalPilotProfileEntity()
            pilotDao.upsertProfile(curr.copy(callsign = clean))
        }
    }

    fun updateQuality(newQuality: PerformanceQuality) {
        _quality.value = newQuality
        refreshTerrainPreview(_lobbyState.value.selectedArena, newQuality)
        viewModelScope.launch {
            val curr = pilotDao.getProfileOnce() ?: LocalPilotProfileEntity()
            pilotDao.upsertProfile(curr.copy(performanceQuality = newQuality.name))
        }
    }

    fun updateAudioSettings(newSettings: AudioSettings) {
        _audioSettings.value = newSettings
        audioDirector.settings = newSettings
        viewModelScope.launch {
            val curr = pilotDao.getProfileOnce() ?: LocalPilotProfileEntity()
            pilotDao.upsertProfile(
                curr.copy(
                    voiceVolume = newSettings.voiceVolume,
                    sfxVolume = newSettings.sfxVolume,
                    musicVolume = newSettings.musicVolume
                )
            )
        }
    }

    fun updateAutoControl(transform: (AutoControlConfig) -> AutoControlConfig) {
        val updated = transform(_autoControl.value)
        _autoControl.value = updated
        activeEngine?.autoControl = updated
    }

    fun addSimulatedPeer(difficulty: DifficultyTier, team: TeamColor = TeamColor.RED) {
        lastPeerCounter++
        val peer = LobbyPeer(
            id = "peer_$lastPeerCounter",
            callsign = "Pilot-$lastPeerCounter (${difficulty.displayName})",
            team = team,
            personalDifficulty = difficulty,
            aircraft = AircraftType.entries[lastPeerCounter % AircraftType.entries.size]
        )
        _lobbyState.value = _lobbyState.value.copy(peers = _lobbyState.value.peers + peer)
        activeEngine?.joinHumanLate(
            playerId = peer.id,
            callsign = peer.callsign,
            aircraft = peer.aircraft,
            requestedTeam = peer.team,
            personalDifficulty = peer.personalDifficulty
        )
    }

    fun removePeer(peerId: String) {
        _lobbyState.value = _lobbyState.value.copy(peers = _lobbyState.value.peers.filterNot { it.id == peerId })
        activeEngine?.leaveHuman(peerId)
    }

    fun computeEffectiveLobbyDifficulty(): DifficultyTier {
        val personal = DifficultyTier.fromName(profile.value?.personalMaxDifficulty)
        val peers = _lobbyState.value.peers
        return if (peers.isEmpty()) {
            personal
        } else {
            DifficultyTier.normalizeLowest(listOf(personal) + peers.map { it.personalDifficulty })
        }
    }

    fun startOrLateJoinMatch(isMultiplayer: Boolean) {
        val currentLobby = _lobbyState.value
        val currProfile = profile.value ?: LocalPilotProfileEntity()
        val personalDiff = DifficultyTier.fromName(currProfile.personalMaxDifficulty)

        viewModelScope.launch {
            val callback = object : CombatAudioCallback {
                override fun onSpeakEn(phrase: String, urgent: Boolean) {
                    audioDirector.speak(phrase, VoiceLang.EN, urgent)
                }

                override fun onSpeakId(phrase: String, urgent: Boolean) {
                    audioDirector.speak(phrase, VoiceLang.ID, urgent)
                }

                override fun onPlayFx(fxName: String) {
                    val fx = SoundFx.entries.firstOrNull { it.name == fxName } ?: SoundFx.GUNFIRE
                    audioDirector.playFx(fx)
                }
            }

            val engine = withContext(Dispatchers.Default) {
                val existing = activeEngine
                if (isMultiplayer && currentLobby.isMatchRunningInRoom && existing != null) {
                    existing.joinHumanLate(
                        playerId = "human_local",
                        callsign = currProfile.callsign,
                        aircraft = currentLobby.selectedAircraft,
                        requestedTeam = currentLobby.selectedTeam,
                        personalDifficulty = personalDiff
                    )
                    existing
                } else {
                    AuthoritativeArenaEngine(
                        arenaType = currentLobby.selectedArena,
                        gameMode = currentLobby.selectedMode,
                        botConfig = currentLobby.botConfig,
                        quality = _quality.value,
                        audioCallback = callback
                    ).apply {
                        initializeMatch(
                            humanPlayerId = "human_local",
                            callsign = currProfile.callsign,
                            aircraft = currentLobby.selectedAircraft,
                            preferredTeam = currentLobby.selectedTeam,
                            personalDifficulty = personalDiff
                        )
                        if (isMultiplayer) {
                            currentLobby.peers.forEach { p ->
                                joinHumanLate(p.id, p.callsign, p.aircraft, p.team, p.personalDifficulty)
                            }
                        }
                    }
                }
            }

            engine.autoControl = _autoControl.value
            activeEngine = engine
            _hudSnapshot.value = engine.buildHudSnapshot()
            _renderFrame.value = engine.buildRenderSnapshot()
            _lobbyState.value = _lobbyState.value.copy(isMatchRunningInRoom = true)

            if (isMultiplayer && currentLobby.wsServerUrl.isNotBlank()) {
                wsClient.connect(
                    wsUrl = currentLobby.wsServerUrl,
                    roomId = "skyshift_${currentLobby.selectedArena.id}",
                    playerId = "human_local",
                    callsign = currProfile.callsign,
                    aircraftId = currentLobby.selectedAircraft.id,
                    personalDifficulty = personalDiff.name,
                    requestedTeam = currentLobby.selectedTeam.name
                )
            }

            audioDirector.startAmbientMusic()
            startSimulationLoop(engine)
        }
    }

    private fun startSimulationLoop(engine: AuthoritativeArenaEngine) {
        simJob?.cancel()
        simJob = viewModelScope.launch(Dispatchers.Default) {
            var lastTimeNs = System.nanoTime()
            while (isActive) {
                val nowNs = System.nanoTime()
                val dtMs = ((nowNs - lastTimeNs) / 1_000_000L).coerceIn(8L, 33L)
                lastTimeNs = nowNs

                engine.step(dtMs)
                _hudSnapshot.value = engine.buildHudSnapshot()
                _renderFrame.value = engine.buildRenderSnapshot()
                _renderTick.value = _renderTick.value + 1L
                delay(16L)
            }
        }
    }

    fun updateManualInput(input: ManualInputState) {
        activeEngine?.manualInput = input
    }

    fun firePrimary() {
        activeEngine?.firePrimary("human_local")
    }

    fun fireMissile() {
        val engine = activeEngine ?: return
        if (engine.fireMissileOrOrdnance("human_local")) {
            val u = engine.getUnitSnapshot("human_local") ?: return
            wsClient.sendFireMissile()
            if (u.selectedOrdnance == WeaponType.HOMING_MISSILE) {
                audioDirector.speak("TARGET LOCKED!", VoiceLang.EN)
            }
        }
    }

    fun activateShield() {
        activeEngine?.activateShield("human_local")
    }

    fun activateSpecial() {
        activeEngine?.activateSpecial("human_local")
    }

    fun activateTransform() {
        activeEngine?.activateTransform("human_local")
    }

    fun cyclePrimaryWeapon() {
        activeEngine?.cyclePrimaryWeapon("human_local")
    }

    fun cycleOrdnance() {
        activeEngine?.cycleOrdnance("human_local")
    }

    fun upgradeStat(stat: UpgradeStat) {
        val engine = activeEngine ?: return
        if (engine.upgradeUnitStat("human_local", stat)) {
            val unlocked = engine.unlockedNewDifficulty
            if (unlocked != null) {
                viewModelScope.launch {
                    val curr = pilotDao.getProfileOnce() ?: LocalPilotProfileEntity()
                    val currentRank = DifficultyTier.fromName(curr.personalMaxDifficulty).rank
                    if (unlocked.rank > currentRank) {
                        pilotDao.upsertProfile(curr.copy(personalMaxDifficulty = unlocked.name))
                    }
                }
            }
        }
    }

    fun triggerSpecialDropTest(type: DropItemType) {
        activeEngine?.spawnSpecialDropForTest(type, "human_local")
    }

    fun exitMatchAndRecordStats() {
        simJob?.cancel()
        simJob = null
        audioDirector.stopAmbientMusic()
        wsClient.disconnect()

        val engine = activeEngine
        val player = engine?.getUnitSnapshot("human_local")
        if (engine != null && player != null) {
            viewModelScope.launch {
                val curr = pilotDao.getProfileOnce() ?: LocalPilotProfileEntity()
                val bestDiff = if (player.personalDifficulty.rank > DifficultyTier.fromName(curr.personalMaxDifficulty).rank) {
                    player.personalDifficulty.name
                } else {
                    curr.personalMaxDifficulty
                }
                pilotDao.upsertProfile(
                    curr.copy(
                        personalMaxDifficulty = bestDiff,
                        totalKills = curr.totalKills + player.kills,
                        totalScore = curr.totalScore + player.score,
                        matchesPlayed = curr.matchesPlayed + 1
                    )
                )
                pilotDao.insertMatch(
                    LocalMatchRecordEntity(
                        arena = engine.arenaType.displayName,
                        mode = engine.gameMode.displayName,
                        aircraft = player.aircraft.displayName,
                        team = player.team.displayName,
                        kills = player.kills,
                        deaths = player.deaths,
                        score = player.score,
                        difficulty = engine.effectiveDifficulty.displayName
                    )
                )
                if (isFirebaseProvisioned && Firebase.auth.currentUser != null) {
                    firestoreRepo.syncMatchOutcome(
                        callsign = curr.callsign,
                        arena = engine.arenaType.id,
                        mode = engine.gameMode.name,
                        aircraft = player.aircraft.id,
                        team = player.team.name,
                        kills = player.kills,
                        deaths = player.deaths,
                        score = player.score,
                        difficulty = engine.effectiveDifficulty.name,
                        personalMaxDifficulty = bestDiff
                    )
                }
            }
        }
    }

    fun signInWithGoogle(activityContext: android.content.Context) {
        authManager.signInWithGoogleInteractive(
            activityContext = activityContext,
            scope = viewModelScope,
            onAuthSuccess = { _authDisplayMessage.value = "Signed in with Google" },
            onAuthCancelled = { _authDisplayMessage.value = "Sign-in cancelled" },
            onAuthError = { msg -> _authDisplayMessage.value = msg }
        )
    }

    fun signOut() {
        authManager.signOut(viewModelScope) {
            _authDisplayMessage.value = "Signed out"
        }
    }

    override fun onCleared() {
        super.onCleared()
        simJob?.cancel()
        wsClient.disconnect()
        audioDirector.release()
    }
}
