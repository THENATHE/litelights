package com.thenathe.litelights.render.feature.farterrain.land;

import com.thenathe.litelights.api.LiteLightsMod;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The coarse tiles waiting to be built again from the tiles under them, kept on disk beside the
 * regions ({@link #FILE}), so quitting or a crash before they are built doesn't leave them stale
 * until something under them changes again. Up to 1.2.4 the list was in memory only.
 *
 * <p>The file is plain text: a header line with its version, then a tile a line (level, x, z). It
 * is written through a temporary file at every flush that changes it, twice: before the regions,
 * with every tile due and every tile built since the last flush (its new data isn't on disk yet),
 * and after them, with the tiles still due. So whatever is on disk at any moment lists every
 * coarse tile whose children on disk are newer than it. A store without the file (1.2.4's and
 * earlier) has nothing due; a file of another version, or a line that can't be read, is passed
 * over with a warning, never failing the store.
 *
 * <p>Used by the store worker alone, but {@link #size} may be asked from any thread.
 */
final class CoarseDue {
    static final String FILE = "coarse-due.txt";
    static final int VERSION = 1;
    private static final String HEADER = "litelights far terrain coarse-due ";

    /** Writes the regions between the file's two writes. */
    interface Regions {
        void save() throws IOException;
    }

    private final Path file;
    /** Each tile due, and when its wait is over (milliseconds). */
    private final Map<Long, Long> due = new ConcurrentHashMap<>();
    /** Built since the last flush: listed on disk until their new data is written. */
    private final Set<Long> builtUnsaved = new HashSet<>();
    private boolean changed;

    CoarseDue(Path storeFolder) {
        this.file = storeFolder.resolve(FILE);
    }

    /** Reads the file, if there is one; every tile in it is due at once. Returns how many were read. */
    int load(long nowMillis) {
        if (!Files.exists(file)) {
            return 0;
        }
        List<String> lines;
        try {
            lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        } catch (IOException unreadable) {
            LiteLightsMod.LOG.warn("Far terrain's list of coarse tiles to build couldn't be read ({}); they are built when the land under them changes",
                unreadable.toString());
            return 0;
        }
        if (lines.isEmpty() || !lines.get(0).equals(HEADER + VERSION)) {
            LiteLightsMod.LOG.warn("Far terrain's list of coarse tiles to build in {} isn't one this version reads; passed over", file);
            return 0;
        }
        int read = 0;
        for (int i = 1; i < lines.size(); i++) {
            long key = parse(lines.get(i));
            if (key == -1L) {
                LiteLightsMod.LOG.warn("Far terrain passed over line {} of {}: \"{}\"", i + 1, file, lines.get(i));
                continue;
            }
            due.put(key, nowMillis);
            read++;
        }
        return read;
    }

    /** A tile from "level x z", or -1 when the line isn't one. */
    private static long parse(String line) {
        String[] parts = line.trim().split(" ");
        if (parts.length != 3) {
            return -1L;
        }
        try {
            int level = Integer.parseInt(parts[0]);
            if (level < 1 || level > TileKey.MAX_LEVEL) {
                return -1L;
            }
            return TileKey.of(level, Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
        } catch (NumberFormatException notANumber) {
            return -1L;
        }
    }

    /** The tile is due once {@code atMillis} has passed (a later change moves it later). */
    void put(long key, long atMillis) {
        due.put(key, atMillis);
        changed = true;
    }

    /** The tiles whose wait is over, lowest level first. */
    List<Long> dueBy(long nowMillis) {
        List<Long> ready = new ArrayList<>();
        for (Map.Entry<Long, Long> entry : due.entrySet()) {
            if (entry.getValue() <= nowMillis) {
                ready.add(entry.getKey());
            }
        }
        ready.sort((a, b) -> Integer.compare(TileKey.level(a), TileKey.level(b)));
        return ready;
    }

    /** The tile is being built now: no longer due, but listed on disk until the next flush has written it. */
    void building(long key) {
        due.remove(key);
        builtUnsaved.add(key);
        changed = true;
    }

    boolean isEmpty() {
        return due.isEmpty();
    }

    int size() {
        return due.size();
    }

    /** Writes the list around the regions' own write ({@link CoarseDue}'s order). */
    void flush(Regions regions) throws IOException {
        if (!changed) {
            regions.save();
            return;
        }
        Set<Long> listed = new HashSet<>(due.keySet());
        listed.addAll(builtUnsaved);
        write(listed);
        regions.save();
        builtUnsaved.clear();
        write(due.keySet());
        changed = false;
    }

    private void write(Set<Long> keys) throws IOException {
        if (keys.isEmpty()) {
            Files.deleteIfExists(file);
            return;
        }
        List<String> lines = new ArrayList<>(keys.size() + 1);
        lines.add(HEADER + VERSION);
        for (long key : keys) {
            lines.add(TileKey.level(key) + " " + TileKey.x(key) + " " + TileKey.z(key));
        }
        Files.createDirectories(file.getParent());
        Path temporary = file.resolveSibling(FILE + ".tmp");
        Files.write(temporary, lines, StandardCharsets.UTF_8);
        Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }
}
