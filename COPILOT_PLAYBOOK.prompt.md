# 目標（適用 1.14～1.21+）

* **同一 Jar**，以 `config/region-migrator/config.json` 的 `role: MAIN | LEGACY` 決定行為。
* 只用 **ServerBossBar + 伺服端 Tick** 顯示提示；**不**呼叫 `server.execute(...)`、**不**畫實體框、**不**forceload。
* 管理一個「目標 region」的**本機狀態**（dim/rX/rZ），並提供玩家層級的 `/hint on|off`。
* 指令：

  * `/region mark <dim> <rX> <rZ>`、`/region auto`、`/region confirm [--time "YYYY-MM-DD HH:MM"]`、`/region cancel`、`/region clear`、`/region show`
  * `/hint on|off`（人人可用；其餘 `/region*` 需 OP≥2 或權限節點）
* Bossbar 行為：

  * **Main**：玩家在目標 region 內 → 顯示**紅色**（「之後將被覆蓋」）；不在 → 不顯示。
  * **Legacy**：在內 → **綠色**（「將複製到主服」）；不在 → **紅色**（「不會被保留」）。
  * 可選顯示「剩餘倒數」或「指定時間」字樣（僅**顯示**，不觸發自動流程）。

---

# 檔案大綱

## 1) `dev/cbc/region/RegionMath.java`

**責任**

* region 計算：512×512 區域，32×32 chunk。
  **重點 API**
* `int regionXOfBlock(int bx)`, `int regionZOfBlock(int bz)`
* `int minX(int rx)`, `int maxX(int rx)`, `int minZ(int rz)`, `int maxZ(int rz)`
* `int centerX(int rx)`, `int centerZ(int rz)`
* `boolean inside(int rx,int rz,int bx,int bz)`
* `record Bounds(int xL,int xR,int zN,int zS)`（給文字顯示座標範圍用）

## 2) `dev/cbc/region/Permissions.java`

**責任**

* 權限判定：有 `fabric-permissions-api` 就用，否則 fallback `hasPermissionLevel(2)`。
  **重點 API**
* `static boolean check(ServerCommandSource src, String node, int opLevel)`

## 3) `dev/cbc/region/Config.java`

**責任**

* 讀寫 `config/region-migrator/config.json`；僅含 Bossbar 方案必要欄位。
  **欄位**
* `role: MAIN | LEGACY`
* `storageDir: Path`（預設 `config/region-migrator`）
* `defaultHintMain=true`, `defaultHintLegacy=true`
* `display.showCoords=true`（是否在文字顯示座標範圍）
* `timeFormat="yyyy-MM-dd HH:mm"`
  **重點 API**
* `static Config loadOrCreate()`
* `static void save(Config c)`

## 4) `dev/cbc/region/StateStore.java`

**責任**

* 持久化本機「目標 region」的**最小狀態**到 `<storageDir>/<main|legacy>_region.json`。
  **欄位**
* `dim: "overworld|nether|end"`, `rx:int`, `rz:int`
* `state: "none"|"pending"|"applied"`
* `scheduleUtc: String|null`（僅顯示用）
* `updatedAt: String|null`, `updatedBy: String|null`
  **重點 API**
* `static Path filePath(Config)`
* `static StateStore load(Config)`
* `static void save(Config, StateStore)`

## 5) `dev/cbc/region/NotificationPrefs.java`

**責任**

* 玩家 `/hint on|off` 的偏好設定。
  **資料儲存**
* `<storageDir>/hints.json` → `Map<UUID, Boolean>`
  **重點 API**
* `static NotificationPrefs load(Config)`
* `boolean isEnabled(UUID, Config.Role)`
* `void set(UUID, boolean)`
* `void ensureDefault(UUID, Config.Role)`（第一次見到玩家時套預設）
* `void save(Config)`

## 6) `dev/cbc/region/BossbarManager.java`

**責任**

* 建立與管理 3 條 `ServerBossBar`，並依範圍/倒數更新文字。
  **Bossbar**
* `mainRed`：Main 內顯示「你已進入空間重疊區域，將在 {T} 被覆蓋。/hint off」
* `legacyGreen`：Legacy 內顯示「你在保留區\[(x1,z1),(x2,z2)]，將在 {T} 複製到主服。/hint off」
* `legacyRed`：Legacy 外顯示「你不在保留區\[(x1,z1),(x2,z2)]，此處建造不會被保留。/hint on」
  **重點 API**
* `void showMain(ServerPlayerEntity p, RegionMath.Bounds b, @Nullable Duration until)`
* `void showLegacyIn(ServerPlayerEntity p, RegionMath.Bounds b, @Nullable Duration until)`
* `void showLegacyOut(ServerPlayerEntity p, RegionMath.Bounds b)`
* `void hideAll(ServerPlayerEntity p)`
  -（內部）格式化 `{T}` 與座標顯示；避免每 tick 重新 set 同樣文字（可做簡單快取）

## 7) `dev/cbc/region/RegionTracker.java`

**責任**

* 每世界 tick 追蹤玩家位置，控制 Bossbar 顯示/隱藏。
  **核心流程（`ServerTickEvents.END_WORLD_TICK`）**
* 載入/快取 `StateStore`；若 `state!="applied"` → 對該 world 玩家 `hideAll`。
* 若 world 維度 != `state.dim` → 返回。
* 對每位玩家：

  * `prefs.ensureDefault(uuid, cfg.role)`；若 `!prefs.isEnabled(uuid)` → `hideAll`
  * `inside = RegionMath.inside(rx,rz, player.blockX, blockZ)`
  * `until = scheduleUtc != null ? max(Duration.between(now, schedule), null)`
  * **Main**：`inside ? showMain(..., until) : hideAll(...)`
  * **Legacy**：`inside ? showLegacyIn(..., until) : showLegacyOut(...)`

## 8) `dev/cbc/region/RegionCommands.java`

**責任**

* Brigadier 註冊 `/region*` 與 `/hint` 指令；回饋中文訊息。
  **子命令**
* `mark <dim> <rX> <rZ>` → `state=pending`，寫入 `updatedBy/At`
* `auto` → 取呼叫玩家所在世界與座標換算成 rX/rZ → `pending`
* `confirm [--time "YYYY-MM-DD HH:MM"]` → `applied`，可寫 `scheduleUtc`
* `cancel` → `none`（只影響 pending）
* `clear` → 若 `applied` → `none`
* `show` → 印出 state、dim rX rZ、範圍與倒數/時間
* `/hint on|off` → 寫入 `NotificationPrefs`
  **權限**
* `/region*`：`Permissions.check(source,"region_migrator.manage",2)`
* `/hint`：任何玩家可用

## 9) `dev/cbc/region/RegionMigratorMod.java`

**責任**

* 模組啟動、事件/指令註冊、玩家加入提示。
  **流程**
* `onInitialize()`：

  * `cfg = Config.loadOrCreate()`
  * `prefs = NotificationPrefs.load(cfg)`
  * `new RegionTracker(cfg, new BossbarManager(), prefs).register()`
  * `new RegionCommands(cfg, prefs).register()`
  * `ServerPlayConnectionEvents.JOIN`：若 `state.applied` → 傳一行摘要訊息（Main=之後將被覆蓋；Legacy=框內才保留）

## 10) （可選）`dev/cbc/region/util/TimeUtil.java`、`DimUtil.java`

**責任**

* `TimeUtil`：解析/格式化 `scheduleUtc`、計算 `Duration`；支援 `timeFormat`。
* `DimUtil`：在字串與 `RegistryKey<World>` 之間轉換（供 `/region auto` 讀玩家所在世界時使用）。

---

### 相容性備註

* 只使用 Fabric API 穩定面（Bossbar、Tick、Brigadier、ServerWorld 等），不碰 NMS；**JAR 可針對不同 MC 版重編**而不改碼（換 `minecraft_version/yarn/fabric_api`）。
* JDK：1.14.x 可用 JDK8 伺服器執行，但 **編譯**建議用對應 Loom 支援的 JDK（1.18–1.20.4 推 17；1.20.5+ 推 21）。
