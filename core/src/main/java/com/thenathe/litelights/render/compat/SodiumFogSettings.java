package com.thenathe.litelights.render.compat;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.thenathe.litelights.LiteLightsClient;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Objects;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Sodium's two settings that decide where its near terrain stops, read from the options file it
 * saves them in ({@code config/sodium-options.json}, the {@code performance} object): Use
 * Spherical Render Fog (a sphere round the camera instead of a cylinder) and Use Fog Occlusion
 * (nothing past the end of a fog shorter than the render distance). Far terrain starts where the
 * near terrain stops, so it follows both (docs/FAR-TERRAIN.md). No Sodium class is touched: the
 * file is read again whenever it changes, which Sodium does when the player applies a change.
 * A missing file or key means Sodium's default.
 */
public final class SodiumFogSettings {
    private static final SodiumFogSettings INSTANCE = new SodiumFogSettings(FabricLoader.getInstance().getConfigDir().resolve("sodium-options.json"));
    /** How often the file's time is looked at, at most. */
    private static final long CHECK_NANOS = 1_000_000_000L;

    private final Path file;
    private boolean read;
    private long checkedAt;
    /** The file's time when it was last read, null if it wasn't there. */
    private FileTime readAt;
    private boolean spherical;
    private boolean fogOcclusion = true;

    SodiumFogSettings(Path file) {
        this.file = file;
    }

    public static SodiumFogSettings get() {
        return INSTANCE;
    }

    /** Use Spherical Render Fog (Sodium's default: off). */
    public boolean spherical() {
        refresh();
        return spherical;
    }

    /** Use Fog Occlusion (Sodium's default: on). */
    public boolean fogOcclusion() {
        refresh();
        return fogOcclusion;
    }

    private void refresh() {
        long now = System.nanoTime();
        if (read && now - checkedAt < CHECK_NANOS) {
            return;
        }
        checkedAt = now;
        FileTime modified = modifiedTime();
        if (read && Objects.equals(modified, readAt)) {
            return;
        }
        boolean wasSpherical = spherical;
        boolean wasOcclusion = fogOcclusion;
        boolean first = !read;
        read = true;
        readAt = modified;
        read(modified != null);
        if (first || wasSpherical != spherical || wasOcclusion != fogOcclusion) {
            LiteLightsClient.LOG.info("LiteLights: Sodium's Use Spherical Render Fog is {} and Use Fog Occlusion {}; far terrain meets its near terrain by them",
                spherical ? "on" : "off", fogOcclusion ? "on" : "off");
        }
    }

    private FileTime modifiedTime() {
        try {
            return Files.exists(file) ? Files.getLastModifiedTime(file) : null;
        } catch (IOException failure) {
            return readAt;
        }
    }

    private void read(boolean exists) {
        spherical = false;
        fogOcclusion = true;
        if (!exists) {
            return;
        }
        try (Reader reader = Files.newBufferedReader(file)) {
            JsonElement root = JsonParser.parseReader(reader);
            if (root.isJsonObject() && root.getAsJsonObject().get("performance") instanceof JsonObject performance) {
                spherical = flag(performance, "use_spherical_render_fog", false);
                fogOcclusion = flag(performance, "use_fog_occlusion", true);
            }
        } catch (IOException | RuntimeException failure) {
            LiteLightsClient.LOG.warn("Couldn't read Sodium's fog settings from {}: {}", file, failure.toString());
        }
    }

    private static boolean flag(JsonObject object, String key, boolean fallback) {
        JsonElement value = object.get(key);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean() ? value.getAsBoolean() : fallback;
    }
}
