package com.thenathe.litelights.render.feature.farterrain.seed;

import java.util.concurrent.ForkJoinPool;
import net.minecraft.SharedConstants;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.tags.TagLoader;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.state.BlockState;

/** Vanilla's world generation loaded once for the tests, the way InstalledGenerationData loads a server's. */
final class VanillaGenerationData {
    private static InstalledGenerationData loaded;
    private static boolean blocksReady;

    private VanillaGenerationData() {
    }

    static synchronized InstalledGenerationData get() {
        if (loaded == null) {
            SharedConstants.tryDetectVersion();
            Bootstrap.bootStrap();
            loaded = InstalledGenerationData.load(ServerPacksSource.createVanillaTrustedRepository(), ForkJoinPool.commonPool());
        }
        return loaded;
    }

    /**
     * What a running game has and a unit test hasn't unless asked, for the game's features: vanilla's
     * block tags bound to the blocks (the heightmaps and the features' ground checks read them) and
     * every block state's shape cache.
     */
    static synchronized void readyBlocks() {
        get();
        if (blocksReady) {
            return;
        }
        PackRepository repository = ServerPacksSource.createVanillaTrustedRepository();
        MinecraftServer.configurePackRepository(repository, WorldDataConfiguration.DEFAULT, true, false);
        try (CloseableResourceManager resources = new MultiPackResourceManager(PackType.SERVER_DATA, repository.openAllSelected())) {
            LayeredRegistryAccess<RegistryLayer> layers = RegistryLayer.createRegistryAccess();
            TagLoader.loadTagsForExistingRegistries(resources, layers.getLayer(RegistryLayer.STATIC)).forEach(Registry.PendingTags::apply);
        }
        BuiltInRegistries.BLOCK.forEach(block -> block.getStateDefinition().getPossibleStates().forEach(BlockState::initCache));
        blocksReady = true;
    }
}
