package com.thenathe.litelights.render.feature.weather.snow;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/**
 * Ledge shapes read from the game's own block model files on the test classpath, as the bake reads
 * them in game from the baked quads (SnowLedges.remember): each listed flat face of each element.
 * A model is named as in its file, with {@code @90}, {@code @180} or {@code @270} for a blockstate's
 * turn about the vertical (a fence's arm to the east is its north arm turned by 90).
 */
final class ModelShapes {
    private ModelShapes() {
    }

    static LedgeShape of(String... models) {
        return builder(models).build();
    }

    /**
     * {@link #of}, read only within the block's outline as the bake reads it: {@code outline} holds
     * its boxes' footprints in sixteenths, four numbers each (minX, minZ, maxX, maxZ).
     */
    static LedgeShape within(int[] outline, String... models) {
        LedgeShape.Builder builder = builder(models);
        for (int box = 0; box + 3 < outline.length; box += 4) {
            builder.outline(outline[box] / 16.0, outline[box + 1] / 16.0, outline[box + 2] / 16.0, outline[box + 3] / 16.0);
        }
        return builder.build();
    }

    static LedgeShape.Builder builder(String... models) {
        LedgeShape.Builder builder = new LedgeShape.Builder();
        for (String model : models) {
            String[] parts = model.split("@");
            int turn = parts.length > 1 ? Integer.parseInt(parts[1]) : 0;
            add(builder, elements(parts[0]), turn);
        }
        return builder;
    }

    /**
     * The height of a model's highest upward face over each sixteenth of its footprint, turned as
     * {@link #of} turns it, a height per sixteenth ({@code z * 16 + x}), 0 where it has none: the
     * surfaces snow lies on, as SnowSurfaces holds them.
     */
    static int[] topHeights(String model) {
        String[] parts = model.split("@");
        int turn = parts.length > 1 ? Integer.parseInt(parts[1]) : 0;
        int[] heights = new int[LedgeShape.GRID * LedgeShape.GRID];
        for (JsonElement entry : elements(parts[0])) {
            JsonObject element = entry.getAsJsonObject();
            if (!element.getAsJsonObject("faces").has("up")) {
                continue;
            }
            double[] from = vector(element.getAsJsonArray("from"));
            double[] to = vector(element.getAsJsonArray("to"));
            double[] corners = turned(from[0], from[2], to[0], to[2], turn);
            int top = (int) Math.round(to[1]);
            for (int z = (int) Math.round(corners[1] * 16); z < Math.round(corners[3] * 16); z++) {
                for (int x = (int) Math.round(corners[0] * 16); x < Math.round(corners[2] * 16); x++) {
                    heights[z * LedgeShape.GRID + x] = Math.max(heights[z * LedgeShape.GRID + x], top);
                }
            }
        }
        return heights;
    }

    /** A blockstate file's turn about the vertical for one variant ({@code "facing=east,in_wall=false,open=true"}). */
    static int variantTurn(String blockstate, String variant) {
        JsonObject file = readJson("/assets/minecraft/blockstates/" + blockstate + ".json");
        JsonObject chosen = file.getAsJsonObject("variants").getAsJsonObject(variant);
        return chosen.has("y") ? chosen.get("y").getAsInt() : 0;
    }

    /** A blockstate file's model for one variant, without its namespace and folder. */
    static String variantModel(String blockstate, String variant) {
        JsonObject file = readJson("/assets/minecraft/blockstates/" + blockstate + ".json");
        return file.getAsJsonObject("variants").getAsJsonObject(variant).get("model").getAsString()
            .replace("minecraft:", "").replace("block/", "");
    }

    private static JsonArray elements(String name) {
        JsonObject model = read(name);
        while (!model.has("elements")) {
            String parent = model.get("parent").getAsString().replace("minecraft:", "").replace("block/", "");
            model = read(parent);
        }
        return model.getAsJsonArray("elements");
    }

    private static JsonObject read(String name) {
        return readJson("/assets/minecraft/models/block/" + name + ".json");
    }

    private static JsonObject readJson(String path) {
        try (InputStream stream = ModelShapes.class.getResourceAsStream(path)) {
            if (stream == null) {
                throw new IllegalArgumentException("No file " + path);
            }
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private static void add(LedgeShape.Builder builder, JsonArray elements, int turn) {
        for (JsonElement entry : elements) {
            JsonObject element = entry.getAsJsonObject();
            double[] from = vector(element.getAsJsonArray("from"));
            double[] to = vector(element.getAsJsonArray("to"));
            double[] corners = turned(from[0], from[2], to[0], to[2], turn);
            JsonObject faces = element.getAsJsonObject("faces");
            boolean square = !element.has("rotation");
            if (faces.has("down")) {
                builder.face(corners[0], corners[1], corners[2], corners[3], from[1] / 16.0, false, square);
            }
            if (faces.has("up")) {
                builder.face(corners[0], corners[1], corners[2], corners[3], to[1] / 16.0, true, square);
            }
        }
    }

    /** An element's footprint turned clockwise seen from above, in blocks: minX, minZ, maxX, maxZ. */
    private static double[] turned(double minX, double minZ, double maxX, double maxZ, int turn) {
        double x0 = minX;
        double z0 = minZ;
        double x1 = maxX;
        double z1 = maxZ;
        for (int step = 0; step < turn / 90; step++) {
            double nextX0 = 16 - z1;
            double nextX1 = 16 - z0;
            z0 = x0;
            z1 = x1;
            x0 = nextX0;
            x1 = nextX1;
        }
        return new double[] {x0 / 16.0, z0 / 16.0, x1 / 16.0, z1 / 16.0};
    }

    private static double[] vector(JsonArray array) {
        return new double[] {array.get(0).getAsDouble(), array.get(1).getAsDouble(), array.get(2).getAsDouble()};
    }
}
