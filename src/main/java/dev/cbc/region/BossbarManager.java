package dev.cbc.region;

import dev.cbc.region.util.TimeUtil;
import dev.cbc.region.util.TextCompat;
import net.minecraft.entity.boss.BossBar;
import net.minecraft.entity.boss.ServerBossBar;
import net.minecraft.server.network.ServerPlayerEntity;
// no identifier-based constructor in 1.20.4

import java.time.Duration;
import java.util.*;

public final class BossbarManager {
    private final boolean showCoords;
    private static final long ROTATE_MS = 3000L; // rotate every 3 seconds

    private final ServerBossBar mainRed = make("region_migrator:main_red", BossBar.Color.RED);
    private final ServerBossBar legacyGreen = make("region_migrator:legacy_green", BossBar.Color.GREEN);
    private final ServerBossBar legacyRed = make("region_migrator:legacy_red", BossBar.Color.RED);

    private final Map<UUID, String> lastTextMain = new HashMap<>();
    private final Map<UUID, String> lastTextLegacyIn = new HashMap<>();
    private final Map<UUID, String> lastTextLegacyOut = new HashMap<>();

    public BossbarManager(Config cfg) { this.showCoords = cfg.display.showCoords; }

    private static ServerBossBar make(String id, BossBar.Color color) {
    ServerBossBar b = new ServerBossBar(TextCompat.of(""), color, BossBar.Style.NOTCHED_20);
        b.setPercent(1f);
        b.setVisible(false);
        return b;
    }

    private void set(ServerBossBar bar, Map<UUID, String> cache, ServerPlayerEntity p, String text) {
        UUID u = p.getUuid();
        String prev = cache.get(u);
        if (!Objects.equals(prev, text)) {
            bar.setName(TextCompat.of(text));
            cache.put(u, text);
        }
        if (!bar.getPlayers().contains(p)) bar.addPlayer(p);
        bar.setVisible(true);
    }

    public void showMain(ServerPlayerEntity p, RegionMath.Bounds b, Duration until) {
        // Rotate among three short messages every ~2 seconds
        String text = rotatingMainTitle(b);
        set(mainRed, lastTextMain, p, text);
        legacyGreen.removePlayer(p); legacyRed.removePlayer(p);
    }

    public void showLegacyIn(ServerPlayerEntity p, RegionMath.Bounds b, Duration until) {
        String text = rotatingLegacyInTitle(b);
        set(legacyGreen, lastTextLegacyIn, p, text);
        mainRed.removePlayer(p); legacyRed.removePlayer(p);
    }

    public void showLegacyOut(ServerPlayerEntity p, RegionMath.Bounds b) {
        String text = rotatingLegacyOutTitle(b);
        set(legacyRed, lastTextLegacyOut, p, text);
        mainRed.removePlayer(p); legacyGreen.removePlayer(p);
    }

    public void hideAll(ServerPlayerEntity p) {
        mainRed.removePlayer(p);
        legacyGreen.removePlayer(p);
        legacyRed.removePlayer(p);
        lastTextMain.remove(p.getUuid());
        lastTextLegacyIn.remove(p.getUuid());
        lastTextLegacyOut.remove(p.getUuid());
    }

    private String rotatingMainTitle(RegionMath.Bounds b) {
        long now = System.currentTimeMillis();
        int idx = (int)((now / ROTATE_MS) % 3L);
        switch (idx) {
            case 0:
                return "你已進入空間重疊區域，這個區域將會被覆蓋";
            case 1:
                return showCoords ? ("重疊區域範圍 " + b.toString()) : "重疊區域範圍";
            default:
                return "使用 /hint 命令來開啟/關閉這個通知";
        }
    }

    private String rotatingLegacyInTitle(RegionMath.Bounds b) {
        long now = System.currentTimeMillis();
        int idx = (int)((now / ROTATE_MS) % 3L);
        switch (idx) {
            case 0:
                return "你在保留區，這個區域將會被轉移";
            case 1:
                return showCoords ? ("保留區範圍 " + b.toString()) : "保留區範圍";
            default:
                return "使用 /hint 命令來開啟/關閉這個通知";
        }
    }

    private String rotatingLegacyOutTitle(RegionMath.Bounds b) {
        long now = System.currentTimeMillis();
        int idx = (int)((now / ROTATE_MS) % 3L);
        switch (idx) {
            case 0:
                return "你不在保留區，這個區域將不會被轉移";
            case 1:
                return showCoords ? ("保留區範圍 " + b.toString()) : "保留區範圍";
            default:
                return "使用 /hint 命令來開啟/關閉這個通知";
        }
    }
}
