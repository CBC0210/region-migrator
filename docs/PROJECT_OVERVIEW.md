# Region Migrator – Project Overview

This document orients Copilot (and new contributors) to the repository: structure, goals, key implementation details, and how to build/run. It also covers the offline migration script that pairs with the mod.

## What this project does

- A server-side Fabric mod that shows bossbar guidance to players during a region migration from a legacy server to a main server.
- Commands for admins to mark/confirm/cancel the target region, toggle mode (MAIN/LEGACY), and show status. Players can toggle bossbar hints.
- Minimal, non-invasive: no force-loading chunks, no entity boxes, no server command shells; just bossbars and world-tick checks.
- A shell script (`region_migrator/migrate_region.sh`) that performs the offline migration of the selected region (with backups, optional force-upgrade of the legacy world, and copying poi/structures alongside the region file).

## Repo structure

```
region-migrator/
├─ mc1_21_x/                      # Fabric Loom subproject for Minecraft 1.21.x
│  └─ build.gradle                # Loom config (1.21.8 + Fabric API)
├─ mc1_20_1/                      # Fabric Loom subproject for Minecraft 1.20.1
│  └─ build.gradle                # Loom config (1.20.1 + Fabric API)
├─ src/main/java/dev/cbc/region/  # Shared Java sources used by subprojects
│  ├─ RegionMigratorMod.java      # Mod entrypoint (server-only)
│  ├─ RegionCommands.java         # /region and /hint commands
│  ├─ RegionTracker.java          # Tick hook; decides which bossbar to show
│  ├─ BossbarManager.java         # Three bossbars; rotating titles
│  ├─ RegionMath.java             # Region math helpers; Bounds class
│  ├─ Config.java                 # config/region-migrator/config.json
│  ├─ StateStore.java             # <storageDir>/<main|legacy>_region.json
│  ├─ NotificationPrefs.java      # <storageDir>/hints.json
│  ├─ Permissions.java            # Optional permissions API via reflection + OP fallback
│  └─ util/
│     ├─ CompatHooks.java         # Fabric API event wiring (v2 direct APIs)
│     ├─ DimUtil.java             # Cross-version world/dimension id lookup
│     ├─ TextCompat.java          # Text.literal wrapper
│     └─ TimeUtil.java            # Time parsing/formatting
├─ src/main/resources/fabric.mod.json
├─ region_migrator/
│  ├─ migrate_region.sh           # Offline migration utility (shell)
│  └─ rm.prompt.md                # The spec used to implement the shell tool
├─ settings.gradle.kts            # Includes subprojects; pluginManagement
├─ gradle/ (wrapper)
└─ README.md (may be present)
```

Notes
- The repository is multi-module: mc1_21_x and mc1_20_1 build their own jars and both consume the shared sources in `src/main/`.
- 1.14.4 support was explored but is currently excluded; the code includes compatibility hooks that made it easier to backport if needed later.

## Server-only mod

- `fabric.mod.json` has `"environment": "server"` and a single `main` entrypoint.
- Clients do not need to install the mod; vanilla clients see bossbars and can use commands.

## Core behaviors

- MAIN server: players inside the applied region see a red bossbar with rotating messages every 3 seconds:
  1) 「你已進入空間重疊區域」
  2) 「重疊區域範圍 <x1..x2, z1..z2>」 (when showCoords=true)
  3) 「使用 /hint 命令來開啟/關閉這個通知」
- LEGACY server:
  - Inside (green) rotates among:
    1) 「你在保留區」
    2) 「保留區範圍 <x1..x2, z1..z2>」 (when showCoords=true)
    3) 「使用 /hint 命令來開啟/關閉這個通知」
  - Outside (red) rotates among:
    1) 「你不在保留區」
    2) 「保留區範圍 <x1..x2, z1..z2>」 (when showCoords=true)
    3) 「使用 /hint 命令來開啟/關閉這個通知」
- Join message (when a region is applied):
  - Shows the current mode (MAIN/LEGACY), the target dim/region, bounds, and optional time; prompts /hint and /region show.

## Commands

Admin (requires `region_migrator.manage`, default OP level 2):
- `/region auto` — Auto-mark current player region as pending.
- `/region mark <dim> <rX> <rZ>` — Mark pending region explicitly.
- `/region confirm [<ISO-UTC>]` — Set state to applied (time is display-only).
- `/region cancel` — Cancel pending.
- `/region clear` — Clear applied.
- `/region show` — Show current state.
- `/region mode` — Show mode.
- `/region mode main` — Switch to MAIN and save to config.
- `/region mode legacy` — Switch to LEGACY and save to config.

Players:
- `/hint on` and `/hint off` — Toggle personal bossbar hints; defaults come from config per role.

## Configuration & state files

- Config (`config/region-migrator/config.json`):
  - `role`: "MAIN" | "LEGACY"
  - `storageDir`: string (default `config/region-migrator`)
  - `defaultHintMain`: boolean
  - `defaultHintLegacy`: boolean
  - `display.showCoords`: boolean (default true)
  - `timeFormat`: string
- State (`<storageDir>/<main|legacy>_region.json`): `{ dim, rx, rz, state, scheduleUtc, updatedAt, updatedBy }`
  - `state`: "none" | "pending" | "applied"
- Notification preferences (`<storageDir>/hints.json`): per-player booleans keyed by UUID.

## Implementation details that matter for Copilot

- Versioning and compatibility
  - Built with Fabric Loom 1.7.x, Gradle 8.10.2.
  - mc1_21_x uses: Minecraft 1.21.8, Yarn `1.21.8+build.1`, Fabric Loader `0.15.11`, Fabric API `0.110.5+1.21.4`.
  - mc1_20_1 uses: Minecraft 1.20.1, Yarn `1.20.1+build.10`, Fabric Loader `0.15.11`, Fabric API `0.92.0+1.20.1`.
  - CompatHooks now uses direct Fabric API v2 entrypoints:
    - CommandRegistrationCallback.EVENT
    - ServerTickEvents.END_WORLD_TICK
    - ServerPlayConnectionEvents.JOIN
- TextCompat uses `Text.literal` directly (no reflection) to avoid runtime remap pitfalls.
- DimUtil computes world dimension identifiers portably without relying on registry classes.
- BossbarManager uses 3 ServerBossBar instances and per-player text caches to avoid excessive updates.

## Build and run

Build all modules:
- `./gradlew --no-daemon build -x test`

Artifacts:
- mc1_21_x/build/libs/mc1_21_x-0.1.0-1.21.x.jar
- mc1_20_1/build/libs/mc1_20_1-0.1.0-1.20.1.jar

Run a dev server:
- `./gradlew :mc1_21_x:runServer`
- `./gradlew :mc1_20_1:runServer`

Server requirements:
- Fabric Loader and matching Fabric API for the target version; put the built jar into the server `mods/`.

## Offline migration script (region_migrator/migrate_region.sh)

- Implements the migration plan from `region_migrator/rm.prompt.md`.
- Key flags: `--dim`, `--from/--to` or `--auto-region`, `--legacy-world`, `--main-world`, `--main-server-dir`, `--backup-keep`, `--ram`, `--dry-run`, `--i-know-what-im-doing`.
- Creates backups under `region_migrator/backups/<dim>/<toX_toZ>-<timestamp>/`.
- Copies legacy world into `region_migrator/upgrade-tmp/`, accepts EULA, runs offline upgrade using the main server jar (`--forceUpgrade --eraseCache`).
- Copies region/poi/structures from legacy to main with appropriate renaming.

Quick usage example:
```
bash region_migrator/migrate_region.sh \
  --legacy-world /srv/legacy/world \
  --main-world   /srv/main/world \
  --main-server-dir /srv/main \
  --dim overworld \
  --from 1 1 \
  --to   3 3 \
  --backup-keep 10 \
  --ram 2G
```

## Known constraints / future work

- 1.14.4 support is currently excluded; compat utilities are in place to ease a future re-introduction.
- Scheduling is display-only; the mod does not perform migration automatically.
- If commands do not appear on startup, verify Fabric API presence and watch for RegionMigrator logs indicating registration.

## Pointers for contributors

- Start in `RegionMigratorMod` to trace initialization.
- Command flow: `RegionCommands` (registration) → `StateStore` mutations → `RegionTracker` tick/UI.
- Bossbars: `BossbarManager` for rotation and per-player caching.
- Config/state/prefs load/save: `Config`, `StateStore`, `NotificationPrefs`.
- If adding new events, prefer direct Fabric API v2 hooks in `CompatHooks`.
