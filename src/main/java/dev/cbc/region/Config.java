package dev.cbc.region;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

public final class Config {
    public enum Role { MAIN, LEGACY }

    public Role role = Role.MAIN;
    public Path storageDir = Paths.get("config", "region-migrator");
    public boolean defaultHintMain = true;
    public boolean defaultHintLegacy = true;
    public Display display = new Display();
    public String timeFormat = "yyyy-MM-dd HH:mm";

    public static final class Display { public boolean showCoords = true; }

    public static Path configPath() { return Paths.get("config", "region-migrator", "config.json"); }

    public static Config loadOrCreate() {
        Path p = configPath();
        try {
            if (Files.exists(p)) {
                try (Reader r = Files.newBufferedReader(p, StandardCharsets.UTF_8)) {
                    JsonObject o = new Gson().fromJson(r, JsonObject.class);
                    return fromJson(o);
                }
            }
        } catch (Exception ignored) { }
        Config c = new Config();
        save(c);
        return c;
    }

    public static void save(Config c) {
        Path p = configPath();
        try {
            Files.createDirectories(p.getParent());
            try (Writer w = Files.newBufferedWriter(p, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)) {
                new GsonBuilder().setPrettyPrinting().create().toJson(toJson(c), w);
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private static Config fromJson(JsonObject o) {
        Config c = new Config();
        if (o.has("role")) c.role = Role.valueOf(o.get("role").getAsString().toUpperCase());
        if (o.has("storageDir")) c.storageDir = Paths.get(o.get("storageDir").getAsString());
        if (o.has("defaultHintMain")) c.defaultHintMain = o.get("defaultHintMain").getAsBoolean();
        if (o.has("defaultHintLegacy")) c.defaultHintLegacy = o.get("defaultHintLegacy").getAsBoolean();
        if (o.has("display")) {
            JsonObject d = o.getAsJsonObject("display");
            Display dd = new Display();
            if (d.has("showCoords")) dd.showCoords = d.get("showCoords").getAsBoolean();
            c.display = dd;
        }
        if (o.has("timeFormat")) c.timeFormat = o.get("timeFormat").getAsString();
        return c;
    }

    private static JsonObject toJson(Config c) {
        JsonObject o = new JsonObject();
        o.addProperty("role", c.role.name());
        o.addProperty("storageDir", c.storageDir.toString());
        o.addProperty("defaultHintMain", c.defaultHintMain);
        o.addProperty("defaultHintLegacy", c.defaultHintLegacy);
        JsonObject d = new JsonObject();
        d.addProperty("showCoords", c.display.showCoords);
        o.add("display", d);
        o.addProperty("timeFormat", c.timeFormat);
        return o;
    }
}
