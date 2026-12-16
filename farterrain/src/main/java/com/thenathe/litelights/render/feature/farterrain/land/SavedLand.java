package com.thenathe.litelights.render.feature.farterrain.land;

import com.thenathe.litelights.api.LiteLightsMod;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Far land from a single-player world's own saved chunks, so the land played before (before
 * LiteLights or far terrain was there, or in sessions since cleared) shows far off without being
 * visited again (left for later in DECISIONS since ft-r1; far-batch-121). Read only: which chunks
 * a region file holds comes from its header, read straight from the file, and each chunk's data
 * through the integrated server's own chunk storage (its I/O worker, which also has what is still
 * waiting to be written), never written to. Each saved chunk becomes a chunk copy as a loaded
 * one does, and goes to far terrain's store the same way.
 *
 * <p>Only chunks fully generated and saved by this game version, and only those whose columns far
 * terrain hasn't seen yet: what it has seen since is newer. Nearest regions first round the
 * camera, out to the far distance, one region at a time on one low-priority thread, waiting while
 * the store has a backlog; once every region in reach is done it waits for the camera to move.
 */
final class SavedLand implements AutoCloseable {
    private static final Pattern REGION_NAME = Pattern.compile("r\\.(-?\\d+)\\.(-?\\d+)\\.mca");
    /** Copies waiting for the store before this thread waits too. */
    private static final int BACKLOG = 32;
    private static final long READ_TIMEOUT_SECONDS = 10L;

    private final ServerLevel level;
    private final Path regionFolder;
    private final FarStore visited;
    private final FarLandStorage storage;
    private final int minY;
    private final int height;
    private final boolean skyLight;
    private final Thread thread;
    private final Set<Long> regionsDone = ConcurrentHashMap.newKeySet();
    private final AtomicLong imported = new AtomicLong();
    private final AtomicLong alreadySeen = new AtomicLong();
    private final AtomicLong leftOut = new AtomicLong();
    private volatile double cameraX;
    private volatile double cameraZ;
    private volatile float reach;
    private volatile boolean running = true;
    private volatile String problem;
    /** A region file is being read now, and the region files in reach not read yet at the last look: for the progress display. */
    private volatile boolean reading;
    private volatile int regionsLeft;

    private SavedLand(ServerLevel level, Path regionFolder, FarStore visited, FarLandStorage storage) {
        this.level = level;
        this.regionFolder = regionFolder;
        this.visited = visited;
        this.storage = storage;
        this.minY = level.getMinY();
        this.height = level.getHeight();
        this.skyLight = level.dimensionType().hasSkyLight();
        this.thread = new Thread(this::run, "LiteLights far terrain saved land");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
    }

    /** Starts reading the saved chunks of the integrated server's level; null where it has no region folder. */
    static SavedLand start(ServerLevel level, FarStore visited, FarLandStorage storage) {
        Path root = level.getServer().getWorldPath(LevelResource.ROOT);
        Path regions = DimensionType.getStorageFolder(level.dimension(), root).resolve("region");
        if (!Files.isDirectory(regions)) {
            return null;
        }
        SavedLand saved = new SavedLand(level, regions, visited, storage);
        saved.thread.start();
        return saved;
    }

    /** Once a frame: where the camera is and how far far land reaches. */
    void follow(double x, double z, float farDistance) {
        cameraX = x;
        cameraZ = z;
        reach = farDistance;
    }

    private void run() {
        try {
            while (running) {
                if (!storage.opened()) {
                    Thread.sleep(200L);
                    continue;
                }
                Long next = nearestRegion();
                if (next == null) {
                    Thread.sleep(1000L);
                    continue;
                }
                reading = true;
                try {
                    readRegion(ChunkPos.getX(next), ChunkPos.getZ(next));
                    regionsDone.add(next);
                } finally {
                    reading = false;
                }
            }
        } catch (InterruptedException stopping) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException failure) {
            problem = failure.toString();
            LiteLightsMod.LOG.error("Far terrain stopped reading the world's saved land", failure);
        }
    }

    /** The nearest region file in reach not read yet, by its key (region x, z packed), or null. */
    private Long nearestRegion() {
        double x = cameraX;
        double z = cameraZ;
        double limit = reach + 512.0;
        Long best = null;
        double bestDistance = Double.MAX_VALUE;
        int inReach = 0;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(regionFolder, "r.*.mca")) {
            for (Path file : files) {
                Matcher name = REGION_NAME.matcher(file.getFileName().toString());
                if (!name.matches()) {
                    continue;
                }
                int regionX = Integer.parseInt(name.group(1));
                int regionZ = Integer.parseInt(name.group(2));
                long key = ChunkPos.pack(regionX, regionZ);
                if (regionsDone.contains(key)) {
                    continue;
                }
                double distance = distance(x, z, regionX * 512.0, regionZ * 512.0, 512.0);
                if (distance < limit) {
                    inReach++;
                    if (distance < bestDistance) {
                        best = key;
                        bestDistance = distance;
                    }
                }
            }
        } catch (IOException unreadable) {
            problem = "Couldn't list the world's region files: " + unreadable.getMessage();
        }
        regionsLeft = inReach;
        return best;
    }

    /** The chunks one region file holds, nearest first, read and handed to the store. */
    private void readRegion(int regionX, int regionZ) throws InterruptedException {
        List<ChunkPos> held = heldChunks(regionFolder.resolve("r." + regionX + "." + regionZ + ".mca"), regionX, regionZ);
        double x = cameraX;
        double z = cameraZ;
        held.sort(Comparator.comparingDouble(chunk -> distance(x, z, chunk.getMinBlockX(), chunk.getMinBlockZ(), 16.0)));
        int currentVersion = SharedConstants.getCurrentVersion().dataVersion().version();
        Map<Long, TileVoxels> tiles = new LinkedHashMap<>();
        for (ChunkPos chunk : held) {
            if (!running) {
                return;
            }
            if (distance(cameraX, cameraZ, chunk.getMinBlockX(), chunk.getMinBlockZ(), 16.0) > reach) {
                continue;
            }
            if (seenAlready(chunk, tiles)) {
                alreadySeen.incrementAndGet();
                continue;
            }
            ChunkCopy copy = read(chunk, currentVersion);
            if (copy == null) {
                leftOut.incrementAndGet();
                continue;
            }
            while (running && storage.queued() > BACKLOG) {
                Thread.sleep(50L);
            }
            storage.submit(copy);
            imported.incrementAndGet();
        }
    }

    /** Whether far terrain's store has every column of the chunk already. */
    private boolean seenAlready(ChunkPos chunk, Map<Long, TileVoxels> tiles) {
        long key = TileKey.ofChunk(chunk.x(), chunk.z());
        if (visited.meta(key) == null) {
            return false;
        }
        TileVoxels tile = tiles.get(key);
        if (tile == null) {
            try {
                tile = visited.read(key);
            } catch (IOException unreadable) {
                return false;
            }
            if (tile == null) {
                return false;
            }
            if (tiles.size() > 64) {
                tiles.clear();
            }
            tiles.put(key, tile);
        }
        int offsetX = (chunk.x() & 1) * 16;
        int offsetZ = (chunk.z() & 1) * 16;
        for (int dz = 0; dz < 16; dz++) {
            for (int dx = 0; dx < 16; dx++) {
                if (!tile.known(offsetX + dx, offsetZ + dz)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** A saved chunk as a copy for the store, or null where it isn't whole, isn't this version's, or can't be read. */
    private ChunkCopy read(ChunkPos chunk, int currentVersion) {
        try {
            Optional<CompoundTag> saved = level.getChunkSource().chunkMap.read(chunk).get(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (saved.isEmpty()) {
                return null;
            }
            CompoundTag tag = saved.get();
            if (NbtUtils.getDataVersion(tag, -1) != currentVersion || SerializableChunkData.getChunkStatusFromTag(tag) != ChunkStatus.FULL) {
                return null;
            }
            SerializableChunkData data = SerializableChunkData.parse(level, level.palettedContainerFactory(), tag);
            return ChunkCopy.saved(data, minY, height, skyLight);
        } catch (InterruptedException stopping) {
            Thread.currentThread().interrupt();
            running = false;
            return null;
        } catch (Exception unreadable) {
            return null;
        }
    }

    /**
     * The chunks a region file holds, from its header: 1,024 four-byte entries, an entry not 0 for a
     * chunk stored. Read only; a file being written as it is read gives at worst a chunk the
     * server's read then doesn't find.
     */
    static List<ChunkPos> heldChunks(Path file, int regionX, int regionZ) {
        List<ChunkPos> held = new ArrayList<>();
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ)) {
            ByteBuffer header = ByteBuffer.allocate(4096);
            while (header.hasRemaining() && channel.read(header) >= 0) {
                // read on
            }
            header.flip();
            for (int index = 0; index < 1024 && header.remaining() >= 4; index++) {
                if (header.getInt() != 0) {
                    held.add(new ChunkPos(regionX * 32 + (index & 31), regionZ * 32 + (index >> 5)));
                }
            }
        } catch (IOException unreadable) {
            // A region file that can't be read gives nothing; its chunks show once visited.
        }
        return held;
    }

    private static double distance(double x, double z, double minX, double minZ, double size) {
        double dx = x < minX ? minX - x : x > minX + size ? x - minX - size : 0.0;
        double dz = z < minZ ? minZ - z : z > minZ + size ? z - minZ - size : 0.0;
        return Math.sqrt(dx * dx + dz * dz);
    }

    /** Whether a region file is being read now. */
    boolean reading() {
        return reading;
    }

    int regionsRead() {
        return regionsDone.size();
    }

    /** The region files in reach not read yet, the one being read included, as of the last look. */
    int regionsLeft() {
        return regionsLeft;
    }

    long chunksImported() {
        return imported.get();
    }

    Map<String, Object> describe() {
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("regionsRead", regionsDone.size());
        state.put("chunksImported", imported.get());
        state.put("chunksAlreadySeen", alreadySeen.get());
        state.put("chunksLeftOut", leftOut.get());
        state.put("problem", problem);
        return state;
    }

    @Override
    public void close() {
        running = false;
        thread.interrupt();
        try {
            thread.join(2000L);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
