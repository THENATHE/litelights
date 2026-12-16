package com.thenathe.litelights.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.List;
import java.util.function.Consumer;

/**
 * The steps that bring an older litelights.json up to the current schema. Each step takes the
 * whole file at {@code fromSchema} and leaves it at {@code fromSchema + 1}. Steps must only move
 * or rename values, never drop them: anything a step doesn't understand stays where it is.
 *
 * <p>Schema 1 is the first release's layout. A file without a schema number is read as schema 1.
 * Schema 2 (0.1.5) stores the jump splash as a choice. Schema 3 (0.9.7) has four glint sliders
 * where Glint softness was. Schema 4 (visual-snow-120) stores Snowy leaves as a choice. Schema 5
 * (water-124) has two dust rows where Dust specks was. Schema 6 (1.3.0, Minecraft 26.4) has no Dynamic
 * clouds. Schema 7 (1.3.7) has a row of its own for each source of mist that was part of another row.
 */
public record ConfigMigrations(int currentSchema, List<Step> steps) {
    public static final int CURRENT_SCHEMA = 7;
    /** Glint softness's default before 0.9.7: a file holding it was never changed there. */
    static final float OLD_GLINT_SOFTNESS_DEFAULT = 0.15f;

    public record Step(int fromSchema, String what, Consumer<JsonObject> apply) {
    }

    /** The real chain. Add a step here, and raise {@link #CURRENT_SCHEMA}, whenever the layout changes. */
    public static ConfigMigrations standard() {
        return new ConfigMigrations(CURRENT_SCHEMA, List.of(
                new Step(1, "jump splash: on/off becomes Off, Basic or Advanced", ConfigMigrations::jumpSplashChoices),
                new Step(2, "glint: a changed Glint softness carries over to Water glint softness", ConfigMigrations::glintSliders),
                new Step(3, "snowy leaves: on/off and the leaves' look become Off, Tops only or Whole block",
                        ConfigMigrations::snowyLeavesChoices),
                new Step(4, "dust: the Dust specks switch becomes Above ground and Below ground", ConfigMigrations::dustRows),
                new Step(5, "clouds: the Dynamic clouds are gone, a saved Dynamic becomes Layered", ConfigMigrations::dynamicCloudsToLayered),
                new Step(6, "mist: Sand drifts, End mist and Nether ash haze start from the rows they were part of",
                        ConfigMigrations::mistRows)));
    }

    /**
     * 0.1.5: the jump splash switch became a choice. Off stays Off; on, which was the default, takes
     * the new default, Advanced.
     */
    static void jumpSplashChoices(JsonObject root) {
        JsonElement options = root.get("options");
        if (options == null || !options.isJsonObject()) {
            return;
        }
        JsonObject values = options.getAsJsonObject();
        JsonElement splash = values.get("water.jump_splash");
        if (splash != null && splash.isJsonPrimitive() && splash.getAsJsonPrimitive().isBoolean()) {
            values.addProperty("water.jump_splash", splash.getAsBoolean() ? "advanced" : "off");
        }
    }

    /**
     * 0.9.7: one Glint softness slider became four glint sliders. A softness the player changed
     * becomes the water's softness, at the place on the new slider that gives the same look
     * ({@link GlintScale#waterSliderForOldSoftness}); one left at the old default takes the new
     * defaults. The old value stays in the file, kept for the option that is gone, and a water
     * softness the file already has is never overwritten.
     */
    static void glintSliders(JsonObject root) {
        JsonElement options = root.get("options");
        if (options == null || !options.isJsonObject()) {
            return;
        }
        JsonObject values = options.getAsJsonObject();
        JsonElement softness = values.get("lighting.glint_softness");
        if (softness == null || !softness.isJsonPrimitive() || !softness.getAsJsonPrimitive().isNumber()
                || values.has("lighting.glint_water_softness")) {
            return;
        }
        float old = softness.getAsFloat();
        if (Float.isNaN(old) || Math.abs(old - OLD_GLINT_SOFTNESS_DEFAULT) < 0.001f) {
            return;
        }
        float slider = Math.round(GlintScale.waterSliderForOldSoftness(old) * 100.0f) / 100.0f;
        values.addProperty("lighting.glint_water_softness", slider);
    }

    /**
     * visual-snow-120: the Snowy leaves and ground switch and the Visual Snow page's leaves look
     * became one choice. Off stays Off; on, which was the default, takes the look the file has,
     * Whole block unless Tops only was picked. Far terrain has drawn the saved look whatever the
     * Visual snow switch, so a Tops only saved with that switch off still counts. The old look stays
     * in the file, unread.
     */
    static void snowyLeavesChoices(JsonObject root) {
        JsonElement options = root.get("options");
        if (options == null || !options.isJsonObject()) {
            return;
        }
        JsonObject values = options.getAsJsonObject();
        JsonElement leaves = values.get("weather.snowy_leaves");
        boolean on;
        if (leaves == null) {
            on = true;
        } else if (leaves.isJsonPrimitive() && leaves.getAsJsonPrimitive().isBoolean()) {
            on = leaves.getAsBoolean();
        } else {
            return;
        }
        JsonElement look = values.get("weather.visual_snow.leaves");
        boolean tops = look != null && look.isJsonPrimitive() && "tops".equals(look.getAsString());
        if (leaves == null && !tops) {
            return;
        }
        values.addProperty("weather.snowy_leaves", !on ? "off" : tops ? "tops" : "whole");
    }

    /**
     * water-124: the Dust specks switch became two choices, how much dust above ground and below
     * it. Off stays Off on both; on, which was the default, takes the new defaults (Clean above
     * ground, Dusty, as much as before, below it). The old switch stays in the file, unread, and a
     * row the file already has is never overwritten.
     */
    static void dustRows(JsonObject root) {
        JsonElement options = root.get("options");
        if (options == null || !options.isJsonObject()) {
            return;
        }
        JsonObject values = options.getAsJsonObject();
        JsonElement dust = values.get("particles.dust");
        if (dust == null || !dust.isJsonPrimitive() || !dust.getAsJsonPrimitive().isBoolean() || dust.getAsBoolean()) {
            return;
        }
        for (String row : new String[] {"particles.dust_above_ground", "particles.dust_below_ground"}) {
            if (!values.has(row)) {
                values.addProperty(row, "off");
            }
        }
    }

    /** Runs every step from {@code schema} up; returns the schema the file ends at. */
    public int migrate(JsonObject root, int schema) {
        int at = schema;
        while (at < currentSchema) {
            int from = at;
            Step step = steps.stream().filter(candidate -> candidate.fromSchema() == from).findFirst()
                    .orElseThrow(() -> new IllegalStateException("No migration from schema " + from));
            step.apply().accept(root);
            at++;
        }
        return at;
    }

    /**
     * 1.3.0 (Minecraft 26.4): the Dynamic clouds were retired. A saved Dynamic becomes Layered, the nearest look that
     * still follows the weather. The Dynamic clouds' own rows (Cloud quality) stay in the file, unread.
     */
    static void dynamicCloudsToLayered(JsonObject root) {
        JsonElement options = root.get("options");
        if (options == null || !options.isJsonObject()) {
            return;
        }
        JsonObject values = options.getAsJsonObject();
        JsonElement clouds = values.get("sky.clouds");
        if (clouds != null && clouds.isJsonPrimitive() && "dynamic".equals(clouds.getAsString())) {
            values.addProperty("sky.clouds", "layered");
        }
    }

    /**
     * 1.3.7 (the owner's mist decision): each source of mist the Mist field draws has a row of its
     * own, and three of them were part of another row. Sand drifts takes Drifting sand's value and End
     * mist Motes'; Nether ash haze is on unless Below ground (the dust specks under the sky, which the
     * Nether's ash followed) was Off. The rows they came from keep their values, a row the file already
     * has is never overwritten, and an unreadable value is left alone. Mist style, whose 3D puffs and
     * Classic billboards are gone, stays in the file, unread: every style now draws the Mist field.
     */
    static void mistRows(JsonObject root) {
        JsonElement options = root.get("options");
        if (options == null || !options.isJsonObject()) {
            return;
        }
        JsonObject values = options.getAsJsonObject();
        copySwitch(values, "weather.drifting_sand", "weather.sand_drifts");
        copySwitch(values, "dimensions.end.motes", "dimensions.end.mist");
        JsonElement belowGround = values.get("particles.dust_below_ground");
        if (belowGround != null && belowGround.isJsonPrimitive() && belowGround.getAsJsonPrimitive().isString()
                && !values.has("dimensions.nether.ash_haze")) {
            values.addProperty("dimensions.nether.ash_haze", !"off".equals(belowGround.getAsString()));
        }
    }

    /** Gives {@code to} the switch saved under {@code from}, unless {@code to} is already there. */
    private static void copySwitch(JsonObject values, String from, String to) {
        JsonElement saved = values.get(from);
        if (saved != null && saved.isJsonPrimitive() && saved.getAsJsonPrimitive().isBoolean() && !values.has(to)) {
            values.addProperty(to, saved.getAsBoolean());
        }
    }
}
