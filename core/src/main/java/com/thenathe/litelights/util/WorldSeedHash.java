package com.thenathe.litelights.util;

import java.nio.charset.StandardCharsets;
import java.util.OptionalLong;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.world.level.biome.BiomeManager;

/**
 * The world's hashed seed, vanilla's own ({@link BiomeManager#obfuscateSeed}). Night sky events, the
 * wind, the clouds' sky and the swinging lanterns are worked out from it, so they are the same for
 * every player on a world, and multiplayer data folders are told apart by it.
 *
 * <p>Up to 26.3 the server sent it to every client with the level. 26.4 works the biomes' zoom out on
 * the server and sends nothing: a client knows it only in single player (from the integrated server's
 * seed) or once it has learnt the seed itself ({@link #learn}, from LiteLights' seed helper on a
 * server). Elsewhere the visual seed falls back to the server's address, so players who type the same
 * address still share one sky.
 */
public final class WorldSeedHash {
    private static volatile OptionalLong learnt = OptionalLong.empty();
    private static volatile String learntFor = "";

    private WorldSeedHash() {
    }

    /** The hash, as 26.3's server sent it, when this client can know it; empty otherwise. Client thread. */
    public static OptionalLong known() {
        Minecraft minecraft = Minecraft.getInstance();
        IntegratedServer server = minecraft.getSingleplayerServer();
        if (server != null) {
            return OptionalLong.of(BiomeManager.obfuscateSeed(server.overworld().getSeed()));
        }
        ServerData serverData = minecraft.getCurrentServer();
        if (serverData != null && serverData.ip.equals(learntFor)) {
            return learnt;
        }
        return OptionalLong.empty();
    }

    /** The seed for looks shared between players: the hash when known, else one made from the server's address. */
    public static long forLooks() {
        OptionalLong hash = known();
        if (hash.isPresent()) {
            return hash.getAsLong();
        }
        ServerData serverData = Minecraft.getInstance().getCurrentServer();
        String address = serverData == null ? "" : serverData.ip;
        long value = 0x6C69746531L;
        for (byte b : address.getBytes(StandardCharsets.UTF_8)) {
            value = Hashing.mix64(value ^ b);
        }
        return value;
    }

    /** The real seed of the server the player is on, learnt from the server itself (the seed helper's reply). */
    public static void learn(String serverAddress, long seed) {
        learntFor = serverAddress;
        learnt = OptionalLong.of(BiomeManager.obfuscateSeed(seed));
    }
}
