package dev.cbc.region;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

public final class NotificationPrefs {
    private final Map<UUID, Boolean> map = new HashMap<>();

    public static NotificationPrefs load(Config cfg) {
        NotificationPrefs p = new NotificationPrefs();
        Path f = cfg.storageDir.resolve("hints.json");
        try {
            if (Files.exists(f)) {
                try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
                    JsonObject o = new Gson().fromJson(r, JsonObject.class);
                    for (Map.Entry<String, JsonElement> e : o.entrySet()) {
                        try { p.map.put(UUID.fromString(e.getKey()), e.getValue().getAsBoolean()); } catch (Exception ignored) {}
                    }
                }
            }
        } catch (Exception ignored) { }
        return p;
    }

    public boolean isEnabled(UUID id, Config.Role role) {
        Boolean v = map.get(id);
        if (v == null) return role == Config.Role.MAIN ? true : true; // defaults applied via ensureDefault
        return v;
    }

    public void set(UUID id, boolean enabled) { map.put(id, enabled); }

    public void ensureDefault(UUID id, Config.Role role, Config cfg) {
        map.computeIfAbsent(id, k -> role == Config.Role.MAIN ? cfg.defaultHintMain : cfg.defaultHintLegacy);
    }

    public void save(Config cfg) {
        Path f = cfg.storageDir.resolve("hints.json");
        try {
            Files.createDirectories(f.getParent());
            JsonObject o = new JsonObject();
            for (Map.Entry<UUID, Boolean> e : map.entrySet()) o.addProperty(e.getKey().toString(), e.getValue());
            try (Writer w = Files.newBufferedWriter(f, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)) {
                new GsonBuilder().setPrettyPrinting().create().toJson(o, w);
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}
