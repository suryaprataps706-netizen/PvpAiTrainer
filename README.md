# PvpAiTrainer v2.0 — Human-Like Minecraft PvP AI Plugin + Player Styles (Paper 26.3)

A server-side Paper 26.3 plugin for solo PvP training against human-like AI opponents across **10 skill tiers (`LT5`–`HT1`)**, **4 combat modes (`Crystal UHC`, `Sword PvP`, `Spear PvP`, `Mace PvP`)**, and customizable **Player Style** presets — controlled completely in-game with zero external bot accounts required.

---

## Key Features Completed in v2.0

### 1. Real Server-Side Fake Player System (`BotServerPlayer` + `PaperFakePlayerBridge`)
- Genuine `BotServerPlayer extends ServerPlayer` running authentic Minecraft `LivingEntity.travel()` physics (gravity, block collision, ground/air friction, knockback integration, `fallDistance` accumulation for Mace smashes, sprinting/sneaking/item-use slowdowns, and `GameType.SURVIVAL`).
- Proper packet ordering (`ClientboundPlayerInfoUpdatePacket` before `level.addFreshEntity`), async public Mojang skin lookup (`SkinCache` via Paper `PlayerProfile.update()`), all 7 skin layers (`0x7F`), and `spawnInvulnerableTime = 0`.
- Per-tick packet synchronization: `ClientboundEntityPositionSyncPacket`, `ClientboundRotateHeadPacket`, `ClientboundSetEntityMotionPacket`, `ClientboundHurtAnimationPacket`, dirty `ClientboundSetEntityDataPacket` (shielding, eating, sneaking, spear charge), and `ClientboundSetEquipmentPacket` deltas.
- Viewer tracking for late-joining players (`PlayerJoinEvent`), world changes (`PlayerChangedWorldEvent`), range entry/exit, clean Netty `EmbeddedChannel` disposal, and full death-animation + auto-respawn lifecycle preserving `BotStats`.

### 2. Verified 10-Tier Human Movement & Aim (`LT5`–`HT1`)
- Discrete semi-implicit Euler spring-damper verified mathematically across all 10 tiers (no instant snapping, no ringing instability, monotonic flick settle times & tracking accuracy).
- Smoothly refreshed reaction delay queue, flick overshoot momentum, periodic undertracking stalls, AR(1) hand drift, CPS variance, i-frame awareness, and cooldown discipline.

### 3. Complete 4-Mode Combat Systems (Genuine Minecraft 26.3 Mechanics)
- **Sword PvP:** W-tapping, S-tapping, descent-only non-sprinting vanilla critical hits, adaptive counter-strafing, combo escape, shield flashing, Axe shield-break punish windows, and Golden Apple healing.
- **Crystal UHC:** Obsidian + End Crystal placement/detonation with 4-point `world.rayTraceBlocks()` blast exposure + Blast Protection estimation, hit-crystalling, Respawn Anchor + Glowstone with safe non-glowstone detonation, reaction-delayed offhand Totem swapping & double-handing backup totems, Golden Apple eating, and ballistic Ender Pearls.
- **Spear PvP:** Dynamic `*_SPEAR` material resolution, `minecraft:lunge` lookup via `RegistryAccess`, Spear **Charge attacks** (`setUsingMainHand` + `releaseUsingMainHand`), mid-range **Jab attacks**, Lunge-to-Sword combo chains, terrain/lava safety checks, and lateral dodging.
- **Mace PvP:** Straight-down (`>= 82°`) Wind Charge jump-launch, real `BotServerPlayer` `fallDistance` smash attacks, Wind Burst bounce chain tracking, Axe shield-break swaps during descent, and incoming smash dodging.

### 4. Real Player Style Presets (Honest Two-Method System)
Pair **any Tier (`LT5`–`HT1`)** with **any Player Style** (e.g., `ItzRealMe Style + HT1`, `Swight Style + LT2`, `Coldified Style + LT1`).
- **Tier** controls overall skill ceiling, aim speed ceiling, reaction floor, and mistake rate.
- **Player Style** controls all 11 combat tendencies: movement spacing & crit-jump bias, strafe frequency & side bias, CPS rhythm, aim smoothness (flicky vs. smooth tracking), reaction bias, crystal vs. anchor preference & self-damage aggression, totem priority, W-tap vs. S-tap & combo commitment, weapon switching eagerness, aggression offset, and defensive tendency.
- **Spawn by Player Name GUI:** Enter any Minecraft username (e.g. `ItzRealMe`, `Swight`, `Coldified`), pick Combat Mode, Tier, Player Style, Kit, and click **SPAWN BOT**.
- **Transparency:** Entering a username only applies the bot's name and public skin (if reachable); it **never** pretends to retrieve private player gameplay data. Create styles honestly via:
  - **Method A (Manual Profile):** Use the in-game **Player Style Editor GUI** (or `/pvpbot style create <name>`) to configure, edit, duplicate, and delete profiles saved to `plugins/PvpAiTrainer/styles.yml`.
  - **Method B (Gameplay Profile Import):**
    1. **In-Game Live Recording:** Run `/pvpbot style record <ProfileName> [seconds] [player]` (or click **Record Live Gameplay** in GUI) to record real PvP movement, strafing, aim smoothness, CPS, weapon switches, crystals, anchors, shields, and totems directly into a custom profile.
    2. **Public Gameplay Footage / Telemetry Import:** Run the included Python analyzer:
       ```bash
       # From recorded CSV gameplay telemetry:
       python tools/analyze_footage.py --telemetry tools/sample_telemetry.csv --name "ItzRealMe Style" --out itzrealme_style.json

       # Or from a publicly available gameplay video clip (requires opencv-python & numpy):
       python tools/analyze_footage.py --video clip.mp4 --name "Swight Style" --out swight_style.json
       ```
       Drop the `.json` (or `.csv`) file into `plugins/PvpAiTrainer/imports/` and run:
       ```text
       /pvpbot style import itzrealme_style.json ItzRealMe Style
       ```

### 5. Lossless Kit Copying (`kits.yml`)
- Copies full 36-slot inventory, exact hotbar order, 4 armor slots, offhand, all Minecraft 26.3 enchantments/Data Components (via Paper's `ItemStack.serializeAsBytes()` Base64 encoding), and active potion effects.
- Includes 4 pre-enchanted starter kits (`default_sword`, `default_crystal`, `default_mace`, `default_spear`).

---

## Building on Windows (JDK 25 + Paper 26.3)

### Option 1: Local Windows Build
1. Install **Eclipse Temurin JDK 25** (https://adoptium.net/temurin/releases/?version=25) with `JAVA_HOME` and `PATH` enabled.
2. Extract `PvpAiTrainer-Paper26.3-v2-complete.zip` (e.g., to `C:\Dev\PvpAiTrainer`).
3. Open Command Prompt inside `PvpAiTrainer` and run:
   ```cmd
   gradlew.bat build
   ```
4. Copy `build\libs\PvpAiTrainer-2.0.0.jar` into your Paper 26.3 server's `plugins\` folder.

### Option 2: 1-Click Cloud Build via GitHub Actions
Push this folder to a GitHub repository — `.github/workflows/build.yml` automatically builds the plugin on **Temurin JDK 25** and uploads `PvpAiTrainer-2.0.0.jar` as a downloadable build artifact.

---

## In-Game Commands
- `/pvpbot` or `/pvpbot gui` — Opens the main PvP AI Trainer GUI.
- `/pvpbot spawn [playerName]` — Spawns your configured bot (optionally setting the Minecraft username).
- `/pvpbot respawn` — Immediately respawns your active bot with full HP and fresh kit.
- `/pvpbot remove` — Despawns your active bot.
- `/pvpbot stats` — Opens live statistics GUI.
- `/pvpbot kit <copy <name>|list|give <name>|delete <name>>` — Manage lossless kits.
- `/pvpbot style <list|create <name>|edit [id]|duplicate <id> <newName>|delete <id>|record <name> [sec] [player]|stoprecord|import <file> <name>>` — Manage Player Style presets.

---

## Verification & Known Limitations
- **Verified Statically & Mathematically:** Full 29-class Java syntax/import/cross-reference check, 10-tier spring-damper aim & Tier+Style behavioral simulation, and end-to-end execution of `tools/analyze_footage.py`.
- **Not Yet Compiled or Live-Server Tested:** This archive was prepared in an offline sandbox without JDK 25 or Paper 26.3 Maven access. Run `gradlew.bat build` on JDK 25 (or via the included GitHub Actions workflow) to verify final Paper 26.3 NMS signatures (`BotServerPlayer`, `PaperFakePlayerBridge`) and playtest live combat feel.
