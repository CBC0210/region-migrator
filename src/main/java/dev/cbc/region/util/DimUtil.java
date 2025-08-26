package dev.cbc.region.util;

import net.minecraft.util.Identifier;
import net.minecraft.world.World;

public final class DimUtil {
    public static String worldIdString(Object world) {
        // Try modern: world.getRegistryKey().getValue().toString()
        try {
            Object key = world.getClass().getMethod("getRegistryKey").invoke(world);
            Object id = key.getClass().getMethod("getValue").invoke(key); // Identifier
            String s = String.valueOf(id);
            if (s.contains("the_nether")) return "nether";
            if (s.contains("the_end")) return "end";
            return "overworld";
        } catch (Throwable ignored) {}
        // Fallback: try dimension type string
        try {
            Object dim = world.getClass().getMethod("getDimension").invoke(world);
            Object type = dim.getClass().getMethod("getType").invoke(dim);
            String s = String.valueOf(type);
            s = s.toLowerCase();
            if (s.contains("nether")) return "nether";
            if (s.contains("end")) return "end";
            return "overworld";
        } catch (Throwable ignored) {}
        return "overworld";
    }
}
