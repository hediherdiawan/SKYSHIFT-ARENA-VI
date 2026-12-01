# Skyshift Arena VI

Realistic 2D top-down aerial combat game for Android (Kotlin + Jetpack Compose) with an authoritative Node.js WebSocket multiplayer server and Firebase Firestore security architecture.

## Architecture & Modules

- **Procedural Terrain & Environment Engine** (`com.example.engine.terrain`):
  - Multi-octave FBM, ridged multifractal, warped noise, and crater field generation (`ProceduralNoise.kt`).
  - Cached heightmap + finite-difference surface normals + directional sunlight + valley Ambient Occlusion + cast shadow ray-marching + height-based biome blending (`TerrainGenerator.kt`).
  - **10 Distinct Arenas**: Mountain Warfare, Tropical Island, Dense Jungle, Urban Combat, Desert Canyon, Volcanic Hell, Arctic Storm, Industrial Ruins, Coastal Battlefield, Cosmic Anomaly.
- **2D Top-Down Fleet & Anomaly Renderer** (`com.example.ui.render`):
  - Classic fighters (`Valkyrie Interceptor`, `Raptor Striker`, `Titan Gunship`, `Phantom Delta`) and Anomaly ships (`Kapal Nampan MBG`, `Kapal Starship`, `Kapal BORG`, `Perahu Hitam`).
  - 360-degree top-down rotation, drop shadows, thruster trails, damage smoke, Divine golden energy wings, Evil black-red cosmic aura, and rotating `MBG TRAY - BOT CHAOS MAGNET`.
- **Authoritative Combat & AI Engine** (`com.example.engine.combat`):
  - Regenerative Health (3.2s delay) & Armor (2.2s delay) with damage interruption and HUD indicators.
  - Strict **4,000 ms** missile/ordnance cooldown across all 14 weapons & Auto Shoot.
  - **Auto Control Priority** (Auto Evade -> Auto Aim -> Auto Shoot -> Manual Control; Auto Roam completely removed).
  - **Divine Drop** (Human-only, 3,000 ms full AI overdrive).
  - **Evil Drop** (Human-only, 3,000 ms Cosmic Boss targeted by all humans & bots).
  - **MBG Tray – Bot Chaos Magnet** (Bot-only, magnetically chases nearest Bot, 4,000 ms Random Bot Boss war; all bots attack MBG Boss, MBG Boss attacks all bots and never targets/damages humans).
  - Match Upgrades (`Power`, `Speed`, `Armor`), progressive Difficulty Unlocking (`NORMAL` -> `HARD` -> `VERY HARD` -> `HELL` -> `NIGHTMARE`), Multiplayer Difficulty Normalization (lowest member tier), Team Selection (`BLUE`, `RED`, `GREEN`, `GOLD`, Random, Auto Balance, Friendly Fire OFF default), Late Join with Safe Spawn, Random Bot Reduction, and Continuous Play.
- **Bilingual Audio Director** (`com.example.audio.GameAudioDirector`):
  - Separate `en-US` and `id-ID` `TextToSpeech` routing plus procedural PCM SFX & ambient synth music with independent Voice, SFX, and Music sliders.
- **Multiplayer & Cloud Sync**:
  - Real WebSocket server (`/backend/server.js`, Cloud Run `Dockerfile`).
  - Hardened Firestore schema & security rules (`/firebase-blueprint.json`, `/firestore.rules`, `/firestore.test.js`).
  - Jetpack `CredentialManager` Google Sign-In + Firestore sync + Room offline fallback (`SkyshiftDatabase.kt`).

## Running Tests & Server

- **Android Unit & Robolectric Acceptance Tests**: `gradle :app:testDebugUnitTest`
- **Debug APK Build**: `gradle :app:assembleDebug`
- **Multiplayer Server**: `cd backend && npm start` (tests: `node --test backend/server.test.js`)
- **Firestore Security Rules Tests**: `FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node --test firestore.test.js`
