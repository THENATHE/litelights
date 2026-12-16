package com.thenathe.litelights.render.pipeline;

import com.thenathe.litelights.LiteLightsClient;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * The parts of LiteLights' terrain and block-model shaders that the Mac troubleshooting rows could
 * compile out, so a player whose Mac froze in the first terrain draw could find the part Metal
 * couldn't build (DECISIONS, diag097). Each part is a {@link ReloadDefines} switch in
 * shaders/include/terrain_parts.glsl, fixed when the shaders compile; without the master define the
 * shaders compile their vanilla main and none of LiteLights' includes.
 *
 * <p>The rows were hidden and read by nothing from 1.0.4, and went in 1.3.7; on 26.4, which
 * LiteLights draws on Vulkan only, every switch is always in. The defines stay so the shaders and the
 * "shaders ready" log line keep their shape.
 */
public final class TerrainParts {
    public static final Identifier INCLUDE = LiteLightsClient.id("terrain_parts.glsl");
    /** Always defined: LiteLights shades terrain. */
    public static final String LITELIGHTS_SHADING = "LITE_TERRAIN_LITELIGHTS";

    /** The parts, in the order of their rows; {@code name} is the word the log uses. */
    public enum Part {
        WATER("LITE_TERRAIN_WATER", "water"),
        CAUSTICS("LITE_TERRAIN_CAUSTICS", "caustics"),
        GLASS("LITE_TERRAIN_GLASS", "glass weather"),
        SHADOWS("LITE_TERRAIN_SHADOWS", "shadows"),
        LIGHT("LITE_TERRAIN_LIGHT", "light extras"),
        FOG("LITE_TERRAIN_FOG", "fog"),
        SWAY("LITE_TERRAIN_SWAY", "sway");

        private final String define;
        private final String logName;

        Part(String define, String logName) {
            this.define = define;
            this.logName = logName;
        }

        public String define() {
            return define;
        }

        public String logName() {
            return logName;
        }
    }

    private TerrainParts() {
    }

    public static void register() {
        // Every part is always in (the Mac troubleshooting rows that switched them are gone).
        ReloadDefines.register(INCLUDE, LITELIGHTS_SHADING, () -> true);
        for (Part part : Part.values()) {
            ReloadDefines.register(INCLUDE, part.define(), () -> true);
        }
    }

    /** For the "shaders ready" log line: what the shaders in use left out, or null before the include was read. */
    public static @Nullable String builtState() {
        return describe(ReloadDefines.built(LITELIGHTS_SHADING), part -> ReloadDefines.built(part.define()));
    }

    /**
     * "all terrain parts in", "terrain parts compiled out: water, sway", or "vanilla terrain shading
     * (every terrain part compiled out)". A part whose state isn't known counts as in, as the include
     * reads with it in.
     */
    static @Nullable String describe(@Nullable Boolean liteLightsShading, Function<Part, @Nullable Boolean> built) {
        if (liteLightsShading == null) {
            return null;
        }
        if (!liteLightsShading) {
            return "vanilla terrain shading (every terrain part compiled out)";
        }
        List<String> out = new ArrayList<>();
        for (Part part : Part.values()) {
            if (Boolean.FALSE.equals(built.apply(part))) {
                out.add(part.logName());
            }
        }
        return out.isEmpty() ? "all terrain parts in" : "terrain parts compiled out: " + String.join(", ", out);
    }
}
