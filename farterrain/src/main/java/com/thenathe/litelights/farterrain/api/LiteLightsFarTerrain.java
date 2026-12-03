package com.thenathe.litelights.farterrain.api;

import java.util.Objects;

/** Where other mods reach LiteLights' far terrain ({@link FarTerrainApi}). */
public final class LiteLightsFarTerrain {
    private static final FarTerrainApi ABSENT = new FarTerrainApi() {
        @Override
        public boolean drawn() {
            return false;
        }

        @Override
        public float distance() {
            return 0.0f;
        }

        @Override
        public int highestLand(int minX, int minZ, int maxX, int maxZ) {
            return Integer.MIN_VALUE;
        }

        @Override
        public void invalidate(int minX, int minZ, int maxX, int maxZ) {
        }
    };

    private static volatile FarTerrainApi api = ABSENT;

    private LiteLightsFarTerrain() {
    }

    /** Far terrain's API; one that shows nothing until LiteLights' far terrain has started. */
    public static FarTerrainApi api() {
        return api;
    }

    /** Called by LiteLights' far terrain module as it starts. */
    public static void install(FarTerrainApi implementation) {
        api = Objects.requireNonNull(implementation);
    }
}
