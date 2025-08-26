package dev.cbc.region;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import java.util.Objects;

public final class StateStore {
    public String dim = "overworld"; // overworld|nether|end
    public int rx = 0;
    public int rz = 0;
    public String state = "none"; // none|pending|applied
    public String scheduleUtc = null; // ISO or formatted text; display only
    public String updatedAt = null; // ISO instant
    public String updatedBy = null; // name or uuid

    public static Path filePath(Config cfg) {
        String name = (cfg.role == Config.Role.MAIN ? "main" : "legacy") + "_region.json";
        return cfg.storageDir.resolve(name);
    }

    public static StateStore load(Config cfg) {
        Path p = filePath(cfg);
        try {
            if (Files.exists(p)) {
                try (Reader r = Files.newBufferedReader(p, StandardCharsets.UTF_8)) {
                    JsonObject o = new Gson().fromJson(r, JsonObject.class);
                    StateStore s = new StateStore();
                    if (o.has("dim")) s.dim = o.get("dim").getAsString();
                    if (o.has("rx")) s.rx = o.get("rx").getAsInt();
                    if (o.has("rz")) s.rz = o.get("rz").getAsInt();
                    if (o.has("state")) s.state = o.get("state").getAsString();
                    if (o.has("scheduleUtc") && !o.get("scheduleUtc").isJsonNull()) s.scheduleUtc = o.get("scheduleUtc").getAsString();
                    if (o.has("updatedAt") && !o.get("updatedAt").isJsonNull()) s.updatedAt = o.get("updatedAt").getAsString();
                    if (o.has("updatedBy") && !o.get("updatedBy").isJsonNull()) s.updatedBy = o.get("updatedBy").getAsString();
                    return s;
                }
            }
        } catch (Exception ignored) { }
        return new StateStore();
    }

    public static void save(Config cfg, StateStore s) {
        Path p = filePath(cfg);
        try {
            Files.createDirectories(Objects.requireNonNull(p.getParent()));
            try (Writer w = Files.newBufferedWriter(p, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)) {
                JsonObject o = new JsonObject();
                o.addProperty("dim", s.dim);
                o.addProperty("rx", s.rx);
                o.addProperty("rz", s.rz);
                o.addProperty("state", s.state);
                if (s.scheduleUtc == null) o.add("scheduleUtc", JsonNull.INSTANCE); else o.addProperty("scheduleUtc", s.scheduleUtc);
                if (s.updatedAt == null) o.add("updatedAt", JsonNull.INSTANCE); else o.addProperty("updatedAt", s.updatedAt);
                if (s.updatedBy == null) o.add("updatedBy", JsonNull.INSTANCE); else o.addProperty("updatedBy", s.updatedBy);
                new GsonBuilder().setPrettyPrinting().create().toJson(o, w);
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public void touchUpdated(String by) {
        this.updatedAt = Instant.now().toString();
        this.updatedBy = by;
    }
}
