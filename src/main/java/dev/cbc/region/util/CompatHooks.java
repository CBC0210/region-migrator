package dev.cbc.region.util;

import com.mojang.brigadier.CommandDispatcher;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;

import java.util.function.Consumer;

public final class CompatHooks {
    private CompatHooks() {}
    private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("region_migrator");

    public static void registerCommands(Consumer<CommandDispatcher<ServerCommandSource>> consumer) {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> consumer.accept(dispatcher));
        LOGGER.info("[RegionMigrator] Registered commands via v2 callback (direct).");
    }

    public static void registerEndWorldTick(Consumer<ServerWorld> consumer) {
        ServerTickEvents.END_WORLD_TICK.register(consumer::accept);
        LOGGER.info("[RegionMigrator] Registered END_WORLD_TICK hook (direct).");
    }

    public static void registerPlayerJoin(Consumer<ServerPlayerEntity> consumer) {
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            consumer.accept(handler.getPlayer());
        });
        LOGGER.info("[RegionMigrator] Registered player JOIN hook (direct).");
    }
}
