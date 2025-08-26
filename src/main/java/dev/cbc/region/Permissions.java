package dev.cbc.region;

import net.minecraft.server.command.ServerCommandSource;

import java.lang.reflect.Method;

public final class Permissions {
    private static Method PERM_CHECK;
    static {
        try {
            Class<?> api = Class.forName("me.lucko.fabric.api.permissions.v0.Permissions");
            PERM_CHECK = api.getMethod("check", ServerCommandSource.class, String.class, int.class);
        } catch (Throwable ignored) { PERM_CHECK = null; }
    }

    public static boolean check(ServerCommandSource src, String node, int opLevel) {
        if (PERM_CHECK != null) {
            try {
                Object res = PERM_CHECK.invoke(null, src, node, opLevel);
                if (res instanceof Boolean) return (Boolean) res;
            } catch (Throwable ignored) { }
        }
        return src.hasPermissionLevel(opLevel);
    }
}
