package dev.cbc.region;

import dev.cbc.region.util.CompatHooks;
import dev.cbc.region.util.TextCompat;
import net.fabricmc.api.ModInitializer;
import net.minecraft.text.Text;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class RegionMigratorMod implements ModInitializer {
    public static final String MODID = "region_migrator";
    private static final Logger LOGGER = LoggerFactory.getLogger(MODID);

    @Override public void onInitialize() {
        LOGGER.info("[RegionMigrator] Initializing server-side mod...");
        Config cfg = Config.loadOrCreate();
        LOGGER.info("[RegionMigrator] Loaded config: role={}, storageDir={}, showCoords={}", cfg.role, cfg.storageDir, cfg.display.showCoords);
        NotificationPrefs prefs = NotificationPrefs.load(cfg);
        BossbarManager bars = new BossbarManager(cfg);
        RegionTracker tracker = new RegionTracker(cfg, bars, prefs);
        tracker.register();
        LOGGER.info("[RegionMigrator] World tick hooks registered.");

        RegionCommands cmds = new RegionCommands(cfg, prefs);
        cmds.setTracker(tracker);
        cmds.register();
        LOGGER.info("[RegionMigrator] Command registration hook registered.");

        CompatHooks.registerPlayerJoin(player -> {
            StateStore s = StateStore.load(cfg);
            if (!"applied".equalsIgnoreCase(s.state)) return;
            RegionMath.Bounds b = RegionMath.boundsOf(s.rx, s.rz);
            String header = cfg.role == Config.Role.MAIN ?
                "目前為 MAIN 伺服器：你所在世界的目標 region 將被覆蓋。" :
                "目前為 LEGACY 伺服器：只有保留區內的建造會複製到主服。";
            String details = "目標: dim=" + s.dim + ", rX=" + s.rx + ", rZ=" + s.rz + ", 範圍=" + b + (s.scheduleUtc!=null?", 時間="+s.scheduleUtc:"");
            String hint = "使用 /hint on|off 來開啟/關閉提示";
            player.sendMessage(TextCompat.of(header));
            player.sendMessage(TextCompat.of(details));
            player.sendMessage(TextCompat.of(hint));
        });
        LOGGER.info("[RegionMigrator] Player join hook registered. Mod initialized.");
    }
}
