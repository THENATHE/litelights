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
        LedgeShape.Builder builder = new LedgeShape.Builder();
        for (String model : models) {
            String[] parts = model.split("@");
            int turn = parts.length > 1 ? Integer.parseInt(parts[1]) : 0;
            add(builder, elements(parts[0]), turn);
        }
        return builder.build();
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
        String path = "/assets/minecraft/models/block/" + name + ".json";
        try (InputStream stream = ModelShapes.class.getResourceAsStream(path)) {
            if (stream == null) {
                throw new IllegalArgumentException("No model " + path);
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
