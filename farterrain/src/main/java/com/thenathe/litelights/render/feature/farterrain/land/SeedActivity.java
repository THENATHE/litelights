package com.thenathe.litelights.render.feature.farterrain.land;

import com.thenathe.litelights.api.ModuleSettings.Readout;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * What seed generation is doing, for the Far Terrain page's Doing now row: the short status where
 * a control would be, the line under the row that says more, whether it is good news (a tick), and
 * while it predicts, the same as a picture (its stages and short facts), drawn in place of the line.
 */
record SeedActivity(Component status, @Nullable Component detail, boolean good, @Nullable Readout readout) {
    SeedActivity(Component status, @Nullable Component detail, boolean good) {
        this(status, detail, good, null);
    }

    static SeedActivity of(String state, @Nullable Component detail, boolean good) {
        return new SeedActivity(Component.translatable("litelights.option.far_terrain.seed_now." + state), detail, good);
    }

    SeedActivity withReadout(Readout picture) {
        return new SeedActivity(status, detail, good, picture);
    }
}
