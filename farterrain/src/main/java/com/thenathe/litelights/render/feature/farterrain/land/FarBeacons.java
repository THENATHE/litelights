package com.thenathe.litelights.render.feature.farterrain.land;

import com.thenathe.litelights.api.LiteLightsMod;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BeaconBeamOwner;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * The lit beacons seen in a dimension, and their beams' colours, for far terrain to draw past the
 * render distance (FarBeams). The game knows a beacon is lit only while its chunk is loaded, so the
 * beacons are noted as chunks are copied and unloaded, and kept on disk beside the regions
 * ({@link #FILE}), to be drawn again the next time the world is opened.
 *
 * <p>A beacon only lights up a few seconds after its chunk loads, once the game has checked its
 * base and the sky over it. So a chunk seen before it has been loaded 30 seconds ({@code settled}
 * false) doesn't put out a beacon already noted as lit; seen again later, or as it unloads, it has
 * the last word.
 *
 * <p>The file is plain text: a header line with its version, then a beacon a line: its block
 * ({@code x y z}), then each section of its beam from the bottom as {@code rrggbb:height}. A store
 * without the file (1.2.4's and earlier) has no beacons; a file of another version, or a line that
 * can't be read, is passed over with a warning, never failing the store.
 *
 * <p>Noted on the client thread, read on the render thread, written by the store worker.
 */
final class FarBeacons {
    static final String FILE = "beacons.txt";
    static final int VERSION = 1;
    private static final String HEADER = "litelights far terrain beacons ";
    /** The most sections kept of one beam; a beam through more glass than this keeps its lowest ones. */
    static final int MAX_SECTIONS = 16;

    /** A stretch of a beam of one colour (0xRRGGBB), this many blocks tall. */
    record Section(int colour, int height) {
    }

    /** A lit beacon at its block, and its beam's sections from the bottom. */
    record Beacon(int x, int y, int z, List<Section> sections) {
        boolean lit() {
            return !sections.isEmpty();
        }
    }

    private final Path file;
    /** The lit beacons in each chunk that holds any. */
    private final Map<Long, List<Beacon>> byChunk = new HashMap<>();
    /** Chunks noted in this session: what the file says about them is out of date. */
    private final Map<Long, Boolean> seenThisSession = new HashMap<>();
    private int generation;
    private boolean changed;

    FarBeacons(Path storeFolder) {
        this.file = storeFolder.resolve(FILE);
    }

    /** The beacons in a loaded chunk, lit or not (unlit ones with no sections). */
    static List<Beacon> in(LevelChunk chunk) {
        List<Beacon> found = new ArrayList<>();
        for (BlockEntity entity : chunk.getBlockEntities().values()) {
            if (entity instanceof BeaconBeamOwner owner) {
                BlockPos pos = entity.getBlockPos();
                List<Section> sections = new ArrayList<>();
                for (BeaconBeamOwner.Section section : owner.getBeamSections()) {
                    if (sections.size() == MAX_SECTIONS) {
                        break;
                    }
                    sections.add(new Section(section.getColor() & 0xFFFFFF, section.getHeight()));
                }
                found.add(new Beacon(pos.getX(), pos.getY(), pos.getZ(), List.copyOf(sections)));
            }
        }
        return found;
    }

    /**
     * The beacons now in a chunk. Settled, they replace whatever was noted there; not settled, a
     * beacon unlit now keeps a beam noted before (it may not have been checked yet).
     */
    synchronized void chunkSeen(int chunkX, int chunkZ, List<Beacon> found, boolean settled) {
        long chunk = chunkKey(chunkX, chunkZ);
        seenThisSession.put(chunk, Boolean.TRUE);
        List<Beacon> before = byChunk.getOrDefault(chunk, List.of());
        List<Beacon> now = new ArrayList<>();
        for (Beacon beacon : found) {
            if (beacon.lit()) {
                now.add(beacon);
            } else if (!settled) {
                for (Beacon noted : before) {
                    if (noted.x() == beacon.x() && noted.y() == beacon.y() && noted.z() == beacon.z()) {
                        now.add(noted);
                    }
                }
            }
        }
        if (now.equals(before)) {
            return;
        }
        if (now.isEmpty()) {
            byChunk.remove(chunk);
        } else {
            byChunk.put(chunk, List.copyOf(now));
        }
        generation++;
        changed = true;
    }

    /** Counts up each time the beacons change. */
    synchronized int generation() {
        return generation;
    }

    synchronized List<Beacon> all() {
        List<Beacon> all = new ArrayList<>();
        for (List<Beacon> beacons : byChunk.values()) {
            all.addAll(beacons);
        }
        return all;
    }

    synchronized int size() {
        int count = 0;
        for (List<Beacon> beacons : byChunk.values()) {
            count += beacons.size();
        }
        return count;
    }

    /**
     * Reads the file, if there is one, into the chunks not already noted this session. Returns how
     * many beacons were read.
     */
    int load() {
        if (!Files.exists(file)) {
            return 0;
        }
        List<String> lines;
        try {
            lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        } catch (IOException unreadable) {
            LiteLightsMod.LOG.warn("Far terrain's list of beacons couldn't be read ({}); they show again once their land is seen",
                unreadable.toString());
            return 0;
        }
        if (lines.isEmpty() || !lines.get(0).equals(HEADER + VERSION)) {
            LiteLightsMod.LOG.warn("Far terrain's list of beacons in {} isn't one this version reads; passed over", file);
            return 0;
        }
        Map<Long, List<Beacon>> read = new HashMap<>();
        int count = 0;
        for (int i = 1; i < lines.size(); i++) {
            Beacon beacon = parse(lines.get(i));
            if (beacon == null) {
                LiteLightsMod.LOG.warn("Far terrain passed over line {} of {}: \"{}\"", i + 1, file, lines.get(i));
                continue;
            }
            read.computeIfAbsent(chunkKey(beacon.x() >> 4, beacon.z() >> 4), chunk -> new ArrayList<>()).add(beacon);
            count++;
        }
        synchronized (this) {
            for (Map.Entry<Long, List<Beacon>> entry : read.entrySet()) {
                if (!seenThisSession.containsKey(entry.getKey())) {
                    byChunk.put(entry.getKey(), List.copyOf(entry.getValue()));
                }
            }
            generation++;
        }
        return count;
    }

    /** A beacon from "x y z rrggbb:height ...", or null when the line isn't one. */
    static Beacon parse(String line) {
        String[] parts = line.trim().split(" ");
        if (parts.length < 4 || parts.length > 3 + MAX_SECTIONS) {
            return null;
        }
        try {
            int x = Integer.parseInt(parts[0]);
            int y = Integer.parseInt(parts[1]);
            int z = Integer.parseInt(parts[2]);
            List<Section> sections = new ArrayList<>();
            for (int i = 3; i < parts.length; i++) {
                String[] section = parts[i].split(":");
                if (section.length != 2 || section[0].length() != 6) {
                    return null;
                }
                int height = Integer.parseInt(section[1]);
                if (height < 1) {
                    return null;
                }
                sections.add(new Section(Integer.parseInt(section[0], 16), height));
            }
            return new Beacon(x, y, z, List.copyOf(sections));
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }

    static String format(Beacon beacon) {
        StringBuilder line = new StringBuilder();
        line.append(beacon.x()).append(' ').append(beacon.y()).append(' ').append(beacon.z());
        for (Section section : beacon.sections()) {
            line.append(' ').append(String.format(Locale.ROOT, "%06x", section.colour())).append(':').append(section.height());
        }
        return line.toString();
    }

    /** Writes the file when the beacons changed since the last write; none left deletes it. */
    void flush() throws IOException {
        List<String> lines;
        synchronized (this) {
            if (!changed) {
                return;
            }
            changed = false;
            lines = new ArrayList<>();
            lines.add(HEADER + VERSION);
            for (List<Beacon> beacons : byChunk.values()) {
                for (Beacon beacon : beacons) {
                    lines.add(format(beacon));
                }
            }
        }
        try {
            if (lines.size() == 1) {
                Files.deleteIfExists(file);
                return;
            }
            Files.createDirectories(file.getParent());
            Path temporary = file.resolveSibling(FILE + ".tmp");
            Files.write(temporary, lines, StandardCharsets.UTF_8);
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException failure) {
            synchronized (this) {
                changed = true;
            }
            throw failure;
        }
    }

    private static long chunkKey(int chunkX, int chunkZ) {
        return (long) chunkX << 32 | (chunkZ & 0xFFFFFFFFL);
    }
}
