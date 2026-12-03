package com.thenathe.litelights.render.feature.skyfog;

import com.thenathe.almanac.api.AlmanacApi;
import com.thenathe.almanac.api.Wind;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * Almanac's clouds as cells ({@code AlmanacApi.cloudCells}, since Almanac 1.2.0), for the grouped
 * vanilla-style clouds (GroupedClouds). LiteLights is built against an Almanac without that call,
 * so it is found when this class loads; with an Almanac that lacks it, {@link #present} is false and
 * nothing else here is used. Loaded only once LiteLights takes its climate from Almanac.
 */
final class AlmanacCells {
    private static final @Nullable Handles HANDLES = find();

    /**
     * One answer, as plain numbers: cell {@code (i, j)} of the grid starts at {@code originX + 12 i}
     * (the origin is how far the wind had carried the clouds), {@code kinds} and {@code shades} row by
     * row from ({@code firstCellX}, {@code firstCellZ}).
     */
    record Answer(double cellSize, double originX, double originZ, int firstCellX, int firstCellZ, int width, int depth, byte[] kinds,
                  float[] shades, double weatherTick) {
        static final byte NONE = 0;
        static final byte FAIR = 1;
        static final byte EDGE = 2;
        static final byte DECK = 3;
    }

    private record Handles(MethodHandle cloudCells, MethodHandle cellSize, MethodHandle originX, MethodHandle originZ,
                           MethodHandle firstCellX, MethodHandle firstCellZ, MethodHandle width, MethodHandle depth,
                           MethodHandle kinds, MethodHandle shades, MethodHandle weatherTick) {
    }

    private AlmanacCells() {
    }

    /** Whether this Almanac answers {@code cloudCells}. */
    static boolean present() {
        return HANDLES != null;
    }

    /** Whether Almanac's regional weather decides the weather in the level now. */
    static boolean regional(ClientLevel level) {
        return AlmanacApi.regionalWeather(level);
    }

    /** The weather tick now, or NaN before the server's weather has arrived. */
    static double weatherTick(ClientLevel level, float partialTicks) {
        OptionalDouble tick = AlmanacApi.weatherTick(level, partialTicks);
        return tick.isPresent() ? tick.getAsDouble() : Double.NaN;
    }

    /** The prevailing wind's velocity at a weather tick, blocks a tick: {x, z}, zero without regional weather. */
    static double[] wind(ClientLevel level, double weatherTick) {
        Optional<Wind> wind = AlmanacApi.prevailingWind(level, weatherTick);
        return new double[] {wind.map(Wind::velocityX).orElse(0.0), wind.map(Wind::velocityZ).orElse(0.0)};
    }

    /**
     * The cells within {@code radius} cells of a place, worked out on the calling thread (about a
     * microsecond a cell), or null when Almanac has none to give (no regional weather here).
     */
    static @Nullable Answer ask(ClientLevel level, double x, double z, int radius) {
        Handles handles = HANDLES;
        if (handles == null) {
            return null;
        }
        try {
            Optional<?> answer = (Optional<?>) handles.cloudCells.invoke((Level) level, x, z, radius);
            if (answer.isEmpty()) {
                return null;
            }
            Object cells = answer.get();
            return new Answer((double) handles.cellSize.invoke(cells), (double) handles.originX.invoke(cells),
                (double) handles.originZ.invoke(cells), (int) handles.firstCellX.invoke(cells), (int) handles.firstCellZ.invoke(cells),
                (int) handles.width.invoke(cells), (int) handles.depth.invoke(cells), (byte[]) handles.kinds.invoke(cells),
                (float[]) handles.shades.invoke(cells), (double) handles.weatherTick.invoke(cells));
        } catch (RuntimeException | Error unexpected) {
            throw unexpected;
        } catch (Throwable unexpected) {
            throw new IllegalStateException("Almanac's cloudCells failed", unexpected);
        }
    }

    private static @Nullable Handles find() {
        try {
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            Class<?> cellsClass = Class.forName("com.thenathe.almanac.api.CloudCells", false, AlmanacApi.class.getClassLoader());
            MethodHandle cloudCells = lookup.findStatic(AlmanacApi.class, "cloudCells",
                MethodType.methodType(Optional.class, Level.class, double.class, double.class, int.class));
            return new Handles(cloudCells,
                lookup.findVirtual(cellsClass, "cellSize", MethodType.methodType(double.class)),
                lookup.findVirtual(cellsClass, "originX", MethodType.methodType(double.class)),
                lookup.findVirtual(cellsClass, "originZ", MethodType.methodType(double.class)),
                lookup.findVirtual(cellsClass, "firstCellX", MethodType.methodType(int.class)),
                lookup.findVirtual(cellsClass, "firstCellZ", MethodType.methodType(int.class)),
                lookup.findVirtual(cellsClass, "width", MethodType.methodType(int.class)),
                lookup.findVirtual(cellsClass, "depth", MethodType.methodType(int.class)),
                lookup.findVirtual(cellsClass, "kinds", MethodType.methodType(byte[].class)),
                lookup.findVirtual(cellsClass, "shades", MethodType.methodType(float[].class)),
                lookup.findVirtual(cellsClass, "weatherTick", MethodType.methodType(double.class)));
        } catch (ReflectiveOperationException | LinkageError absent) {
            // An Almanac before 1.2.0: no cells to draw from, so the vanilla-style clouds stay as they are.
            return null;
        }
    }
}
