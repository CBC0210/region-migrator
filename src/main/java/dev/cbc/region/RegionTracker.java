package dev.cbc.region;

import dev.cbc.region.util.CompatHooks;
import dev.cbc.region.util.DimUtil;
import dev.cbc.region.util.TimeUtil;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;

import java.time.Duration;
import java.util.UUID;

public final class RegionTracker {
    private final Config cfg;
    private final BossbarManager bars;
    private final NotificationPrefs prefs;
    private StateStore cachedState;

    public RegionTracker(Config cfg, BossbarManager bars, NotificationPrefs prefs) {
        this.cfg = cfg; this.bars = bars; this.prefs = prefs;
    }

    public void register() { CompatHooks.registerEndWorldTick(this::onWorldTick); }

    private void onWorldTick(ServerWorld world) {
        // lazy load state each tick; could be optimized with timestamp cache
        if (cachedState == null) cachedState = StateStore.load(cfg);

        StateStore s = cachedState;
        if (!"applied".equalsIgnoreCase(s.state)) {
            for (ServerPlayerEntity p : world.getPlayers()) bars.hideAll(p);
            return;
        }

    String wdim = DimUtil.worldIdString(world);
        if (!wdim.equalsIgnoreCase(s.dim)) {
            for (ServerPlayerEntity p : world.getPlayers()) bars.hideAll(p);
            return;
        }

        RegionMath.Bounds bounds = RegionMath.boundsOf(s.rx, s.rz);
        Duration until = TimeUtil.untilUtc(s.scheduleUtc);

        for (ServerPlayerEntity p : world.getPlayers()) {
            UUID id = p.getUuid();
            prefs.ensureDefault(id, cfg.role, cfg);
            if (!prefs.isEnabled(id, cfg.role)) { bars.hideAll(p); continue; }
            int bx = p.getBlockX();
            int bz = p.getBlockZ();
            boolean inside = RegionMath.inside(s.rx, s.rz, bx, bz);
            if (cfg.role == Config.Role.MAIN) {
                if (inside) bars.showMain(p, bounds, until); else bars.hideAll(p);
            } else {
                if (inside) bars.showLegacyIn(p, bounds, until); else bars.showLegacyOut(p, bounds);
            }
        }
    }

    public void invalidate() { this.cachedState = null; }
}
