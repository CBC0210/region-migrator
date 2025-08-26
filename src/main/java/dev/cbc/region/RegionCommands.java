package dev.cbc.region;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.cbc.region.util.CompatHooks;
import dev.cbc.region.util.DimUtil;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import dev.cbc.region.util.TextCompat;

import java.time.Instant;
import java.util.UUID;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

public final class RegionCommands {
    private final Config cfg;
    private final NotificationPrefs prefs;
    private RegionTracker tracker;
    private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("region_migrator");

    public RegionCommands(Config cfg, NotificationPrefs prefs) { this.cfg = cfg; this.prefs = prefs; }
    public void setTracker(RegionTracker t) { this.tracker = t; }

    public void register() { CompatHooks.registerCommands(this::register); }

    private void register(CommandDispatcher<ServerCommandSource> d) {
        LOGGER.info("[RegionMigrator] Registering /region and /hint commands...");
        d.register(literal("region")
            .requires(src -> Permissions.check(src, "region_migrator.manage", 2))
            .then(literal("mode")
                .then(literal("main").executes(ctx -> { cfg.role = Config.Role.MAIN; Config.save(cfg); if (tracker!=null) tracker.invalidate(); ctx.getSource().sendFeedback(() -> TextCompat.of("已切換到 MAIN 伺服器模式"), false); return 1; }))
                .then(literal("legacy").executes(ctx -> { cfg.role = Config.Role.LEGACY; Config.save(cfg); if (tracker!=null) tracker.invalidate(); ctx.getSource().sendFeedback(() -> TextCompat.of("已切換到 LEGACY 伺服器模式"), false); return 1; }))
                .executes(ctx -> { ctx.getSource().sendFeedback(() -> TextCompat.of("當前模式: "+cfg.role), false); return 1; })
            )
            .then(literal("mark")
                .then(argument("dim", StringArgumentType.word())
                    .then(argument("rX", IntegerArgumentType.integer())
                        .then(argument("rZ", IntegerArgumentType.integer())
                            .executes(ctx -> {
                                String dim = StringArgumentType.getString(ctx, "dim");
                                int rx = IntegerArgumentType.getInteger(ctx, "rX");
                                int rz = IntegerArgumentType.getInteger(ctx, "rZ");
                                StateStore s = StateStore.load(cfg);
                                s.dim = dim.toLowerCase(); s.rx = rx; s.rz = rz; s.state = "pending";
                                s.touchUpdated(getName(ctx.getSource()));
                                StateStore.save(cfg, s);
                                if (tracker != null) tracker.invalidate();
                                ctx.getSource().sendFeedback(() -> TextCompat.of("已標記目標 region ("+dim+": "+rx+","+rz+")，狀態=pending"), false);
                                return 1;
                            })
                        )
                    )
                )
            )
            .then(literal("auto").executes(ctx -> {
                ServerCommandSource src = ctx.getSource();
                ServerPlayerEntity p = src.getPlayer();
                if (p == null) { src.sendError(TextCompat.of("僅玩家可用")); return 0; }
                String dim = DimUtil.worldIdString(p.getWorld());
                int rx = RegionMath.regionXOfBlock(p.getBlockX());
                int rz = RegionMath.regionZOfBlock(p.getBlockZ());
                StateStore s = StateStore.load(cfg);
                s.dim = dim; s.rx = rx; s.rz = rz; s.state = "pending";
                s.touchUpdated(getName(src));
                StateStore.save(cfg, s);
                if (tracker != null) tracker.invalidate();
                src.sendFeedback(() -> TextCompat.of("已自動標記 ("+dim+": "+rx+","+rz+")，狀態=pending"), false);
                return 1;
            }))
            .then(literal("confirm")
                .executes(ctx -> apply(ctx.getSource(), null))
                .then(argument("time", StringArgumentType.greedyString()).executes(ctx -> apply(ctx.getSource(), StringArgumentType.getString(ctx, "time"))))
            )
            .then(literal("cancel").executes(ctx -> {
                StateStore s = StateStore.load(cfg);
                if ("pending".equalsIgnoreCase(s.state)) {
                    s.state = "none"; s.touchUpdated(getName(ctx.getSource())); StateStore.save(cfg, s); if (tracker != null) tracker.invalidate();
                    ctx.getSource().sendFeedback(() -> TextCompat.of("已取消 pending 狀態"), false);
                } else ctx.getSource().sendError(TextCompat.of("目前非 pending"));
                return 1;
            }))
            .then(literal("clear").executes(ctx -> {
                StateStore s = StateStore.load(cfg);
                if ("applied".equalsIgnoreCase(s.state)) {
                    s.state = "none"; s.touchUpdated(getName(ctx.getSource())); StateStore.save(cfg, s); if (tracker != null) tracker.invalidate();
                    ctx.getSource().sendFeedback(() -> TextCompat.of("已清空已套用目標"), false);
                } else ctx.getSource().sendError(TextCompat.of("目前非 applied"));
                return 1;
            }))
            .then(literal("show").executes(ctx -> {
                StateStore s = StateStore.load(cfg);
                RegionMath.Bounds b = RegionMath.boundsOf(s.rx, s.rz);
                String msg = "state="+s.state+", dim="+s.dim+", rX="+s.rx+", rZ="+s.rz+", 範圍="+b + (s.scheduleUtc!=null?", 時間="+s.scheduleUtc:"");
                ctx.getSource().sendFeedback(() -> TextCompat.of(msg), false);
                return 1;
            }))
        );

        d.register(literal("hint")
            .then(literal("on").executes(ctx -> { setHint(ctx.getSource(), true); return 1; }))
            .then(literal("off").executes(ctx -> { setHint(ctx.getSource(), false); return 1; }))
        );
    // Log presence of the root nodes after registration
    boolean hasRegion = d.getRoot().getChild("region") != null;
    boolean hasHint = d.getRoot().getChild("hint") != null;
    LOGGER.info("[RegionMigrator] Command nodes present: region={}, hint={}", hasRegion, hasHint);
    }

    private int apply(ServerCommandSource src, String time) {
        StateStore s = StateStore.load(cfg);
        s.state = "applied";
        s.scheduleUtc = time != null && !time.isBlank() ? time : s.scheduleUtc; // display only
        s.touchUpdated(getName(src));
        StateStore.save(cfg, s);
        if (tracker != null) tracker.invalidate();
    src.sendFeedback(() -> TextCompat.of("已套用目標 region，之後將依顯示時間進行遷移 (僅顯示)"), false);
        return 1;
    }

    private void setHint(ServerCommandSource src, boolean enabled) {
        ServerPlayerEntity p = src.getPlayer();
    if (p == null) { src.sendError(TextCompat.of("僅玩家可用")); return; }
        UUID id = p.getUuid();
        prefs.ensureDefault(id, cfg.role, cfg);
        prefs.set(id, enabled);
        prefs.save(cfg);
    src.sendFeedback(() -> TextCompat.of("提示已" + (enabled?"開啟":"關閉")), false);
    }

    private static String getName(ServerCommandSource src) {
        try { return src.getName(); } catch (Exception e) { return "server"; }
    }
}
