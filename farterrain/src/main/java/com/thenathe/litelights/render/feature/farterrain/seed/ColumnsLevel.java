package com.thenathe.litelights.render.feature.farterrain.seed;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.attribute.EnvironmentAttributeReader;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.ticks.BlackholeTickAccess;
import net.minecraft.world.ticks.LevelTickAccess;
import net.minecraft.world.ticks.ScheduledTick;
import net.minecraft.world.ticks.TickPriority;
import org.jspecify.annotations.Nullable;

/**
 * The square of predicted columns ({@link TerrainColumns}) as a world to generate in, so the game's
 * own features can be placed on predicted land ({@link Decorations}): blocks are read from and
 * written into the columns, heights worked out from them, biomes from the same noise biomes the
 * columns took. Outside the square there is only air, and what is written there is lost.
 *
 * <p>There is no light and no entity here, and chunks only as empty stand-ins ({@link #getChunk}).
 * A feature that asks for the server level is given the integrated server's own in single player,
 * behind PredictionGuard, which refuses its paths to real chunks, blocks, entities and new saved
 * data while features are placed; on a server, or where the guard doesn't hold, it gets an
 * exception (UnsupportedOperationException), and Decorations skips it. Nothing here changes the
 * game's own world.
 */
final class ColumnsLevel implements WorldGenLevel {
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    private final TerrainColumns columns;
    private final long seed;
    private final RegistryAccess registries;
    private final DimensionType dimensionType;
    private final int seaLevel;
    private final RandomSource random = RandomSource.create();
    private final WorldBorder border = new WorldBorder();
    private final DifficultyInstance difficulty = new DifficultyInstance(Difficulty.NORMAL, 0L, 0L, 0.0f);
    private final PalettedContainerFactory containers;
    private final Map<Long, ChunkAccess> standIns = new HashMap<>();
    /** The integrated server's level for this dimension, guarded; null on a server or where the guard doesn't hold. */
    private final @Nullable ServerLevel world;

    ColumnsLevel(TerrainColumns columns, long seed, RegistryAccess registries, DimensionType dimensionType, int seaLevel,
                 PalettedContainerFactory containers, @Nullable ServerLevel world) {
        this.columns = columns;
        this.world = world;
        this.containers = containers;
        this.seed = seed;
        this.registries = registries;
        this.dimensionType = dimensionType;
        this.seaLevel = seaLevel;
    }

    /** The column a block stands in, or -1 outside the square. */
    private int column(int x, int z) {
        int dx = x - columns.originX;
        int dz = z - columns.originZ;
        if (dx < 0 || dz < 0 || dx >= columns.size || dz >= columns.size) {
            return -1;
        }
        return dx + dz * columns.size;
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        int column = column(pos.getX(), pos.getZ());
        int row = pos.getY() - columns.minY();
        if (column < 0 || row < 0 || row >= columns.height()) {
            return AIR;
        }
        BlockState state = columns.columns[column][row];
        return state == null ? AIR : state;
    }

    @Override
    public boolean setBlock(BlockPos pos, BlockState state, int flags, int recursionLeft) {
        int column = column(pos.getX(), pos.getZ());
        int row = pos.getY() - columns.minY();
        if (column < 0 || row < 0 || row >= columns.height()) {
            return false;
        }
        columns.columns[column][row] = state;
        if (row > columns.tops[column] && !state.isAir()) {
            columns.tops[column] = row;
        }
        return true;
    }

    @Override
    public boolean removeBlock(BlockPos pos, boolean movedByPiston) {
        return setBlock(pos, getFluidState(pos).createLegacyBlock(), 3, 512);
    }

    @Override
    public boolean destroyBlock(BlockPos pos, boolean dropResources, @Nullable Entity entity, int recursionLeft) {
        return setBlock(pos, AIR, 3, recursionLeft);
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        return getBlockState(pos).getFluidState();
    }

    @Override
    public boolean isStateAtPosition(BlockPos pos, Predicate<BlockState> predicate) {
        return predicate.test(getBlockState(pos));
    }

    @Override
    public boolean isFluidAtPosition(BlockPos pos, Predicate<FluidState> predicate) {
        return predicate.test(getFluidState(pos));
    }

    @Override
    public int getHeight(Heightmap.Types type, int x, int z) {
        int column = column(x, z);
        if (column < 0) {
            return columns.minY();
        }
        Predicate<BlockState> opaque = type.isOpaque();
        BlockState[] blocks = columns.columns[column];
        for (int row = Math.min(columns.tops[column], blocks.length - 1); row >= 0; row--) {
            BlockState state = blocks[row];
            if (state != null && opaque.test(state)) {
                return columns.minY() + row + 1;
            }
        }
        return columns.minY();
    }

    @Override
    public BlockPos getHeightmapPos(Heightmap.Types type, BlockPos pos) {
        return new BlockPos(pos.getX(), getHeight(type, pos.getX(), pos.getZ()), pos.getZ());
    }

    @Override
    public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
        return null;
    }

    @Override
    public <T extends BlockEntity> Optional<T> getBlockEntity(BlockPos pos, BlockEntityType<T> type) {
        return Optional.empty();
    }

    @Override
    public long getSeed() {
        return seed;
    }

    /**
     * Since 26.4 a level's biome lookups are per block, the game's zoom of the noise biomes, and go
     * through the level's chunk; the stand-in chunks here have no biomes, so they are answered from
     * the square's own, as a generated chunk keeps them.
     */
    @Override
    public Holder<Biome> getBiome(int blockX, int blockY, int blockZ) {
        return columns.zoomedBiome(blockX, blockY, blockZ);
    }

    @Override
    public Holder<Biome> getUncachedBiome(int blockX, int blockY, int blockZ) {
        return columns.zoomedBiome(blockX, blockY, blockZ);
    }

    @Override
    public RegistryAccess registryAccess() {
        return registries;
    }

    @Override
    public FeatureFlagSet enabledFeatures() {
        return FeatureFlags.REGISTRY.allFlags();
    }

    @Override
    public DimensionType dimensionType() {
        return dimensionType;
    }

    @Override
    public int getSeaLevel() {
        return seaLevel;
    }

    @Override
    public int getMinY() {
        return columns.minY();
    }

    @Override
    public int getHeight() {
        return columns.height();
    }

    @Override
    public boolean isClientSide() {
        return false;
    }

    @Override
    public boolean hasChunk(int chunkX, int chunkZ) {
        return column(chunkX << 4, chunkZ << 4) >= 0;
    }

    @Override
    public RandomSource getRandom() {
        return random;
    }

    @Override
    public DifficultyInstance getCurrentDifficultyAt(BlockPos pos) {
        return difficulty;
    }

    @Override
    public WorldBorder getWorldBorder() {
        return border;
    }

    @Override
    public LevelLightEngine getLightEngine() {
        return LevelLightEngine.EMPTY;
    }

    @Override
    public EnvironmentAttributeReader environmentAttributes() {
        return EnvironmentAttributeReader.EMPTY;
    }

    @Override
    public int getSkyDarken() {
        return 0;
    }

    @Override
    public long nextSubTickCount() {
        return 0L;
    }

    @Override
    public List<Entity> getEntities(@Nullable Entity except, AABB area, Predicate<? super Entity> predicate) {
        return List.of();
    }

    @Override
    public <T extends Entity> List<T> getEntities(EntityTypeTest<Entity, T> type, AABB area, Predicate<? super T> predicate) {
        return List.of();
    }

    @Override
    public List<? extends Player> players() {
        return List.of();
    }

    @Override
    public @Nullable BlockGetter getChunkForCollisions(int chunkX, int chunkZ) {
        return null;
    }

    @Override
    public List<VoxelShape> getEntityCollisions(@Nullable Entity entity, AABB area) {
        return List.of();
    }

    /** Scheduled ticks (a falling block, flowing water) never run on predicted land. */
    @Override
    public LevelTickAccess<Block> getBlockTicks() {
        return BlackholeTickAccess.emptyLevelList();
    }

    @Override
    public LevelTickAccess<Fluid> getFluidTicks() {
        return BlackholeTickAccess.emptyLevelList();
    }

    /** A tick asked for (by a spring, or leaves as a tree is placed) at time 0: it goes to the lists above, which drop it. */
    @Override
    public <T> ScheduledTick<T> createTick(BlockPos pos, T type, int delay, TickPriority priority) {
        return new ScheduledTick<>(type, pos, delay, priority, 0L);
    }

    @Override
    public <T> ScheduledTick<T> createTick(BlockPos pos, T type, int delay) {
        return new ScheduledTick<>(type, pos, delay, 0L);
    }

    @Override
    public void playSound(@Nullable Entity except, BlockPos pos, SoundEvent sound, SoundSource source, float volume, float pitch) {
    }

    @Override
    public void addParticle(ParticleOptions particle, double x, double y, double z, double xSpeed, double ySpeed, double zSpeed) {
    }

    @Override
    public void levelEvent(@Nullable Entity entity, int type, BlockPos pos, int data) {
    }

    @Override
    public void gameEvent(Holder<GameEvent> event, Vec3 position, GameEvent.Context context) {
    }

    // What the square hasn't got: a feature needing one of these is left out (Decorations).

    /**
     * An empty stand-in chunk, one per chunk asked for: features ask a chunk only to mark blocks for
     * the game's later updates (water that will flow, a tree's leaves), which predicted land never
     * runs. Its own blocks are air: the square's are read through this level.
     */
    @Override
    public ChunkAccess getChunk(int chunkX, int chunkZ, ChunkStatus status, boolean load) {
        return standIns.computeIfAbsent(ChunkPos.pack(chunkX, chunkZ),
            key -> new ProtoChunk(new ChunkPos(chunkX, chunkZ), UpgradeData.EMPTY, this, containers, null));
    }

    @Override
    public ServerLevel getLevel() {
        if (world == null) {
            throw new UnsupportedOperationException("no server level in predicted land");
        }
        return world;
    }

    @Override
    public @Nullable MinecraftServer getServer() {
        if (world == null) {
            throw new UnsupportedOperationException("no server in predicted land");
        }
        return world.getServer();
    }

    @Override
    public ChunkSource getChunkSource() {
        throw new UnsupportedOperationException("no chunk source in predicted land");
    }

    @Override
    public LevelData getLevelData() {
        throw new UnsupportedOperationException("no level data in predicted land");
    }
}
