package com.thenathe.litelights.render.feature.farterrain.land;

import com.thenathe.litelights.api.ModuleSettings.Readout;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * What seed generation is doing, for the Far Terrain page's Doing now row: the short status where
 * a control would be, the line under the row that says more, whether it is good news (a tick), and
 * while it predicts, the same as a picture (its stages and short facts), drawn in place of the line.
 * While it predicts or refines, or once that is done, {@code work} is the same as numbers, for the
 * progress display on the screen (FarProgress).
 */
record SeedActivity(Component status, @Nullable Component detail, boolean good, @Nullable Readout readout, @Nullable Work work) {
    SeedActivity(Component status, @Nullable Component detail, boolean good) {
        this(status, detail, good, null, null);
    }

    static SeedActivity of(String state, @Nullable Component detail, boolean good) {
        return new SeedActivity(Component.translatable(SeedGeneration.NOW + state), detail, good);
    }

    SeedActivity withReadout(Readout picture) {
        return new SeedActivity(status, detail, good, picture, work);
    }

    SeedActivity withWork(Work numbers) {
        return new SeedActivity(status, detail, good, readout, numbers);
    }

    /**
     * Predicting or refining as numbers: the status's state ("predicting", "held", "refining",
     * "refining_paused", "done", "refined"), how far along it is (0 to 1, the share the status's
     * percent is worked out from), and whether it is running now (not paused, not done).
     */
    record Work(String state, double share, boolean running) {
        /** The status as Doing now words it ("Predicting, 45%"). */
        Component status() {
            return status(share);
        }

        /** The same status with another share, such as the progress display's, which never goes back. */
        Component status(double shownShare) {
            return Component.translatable(SeedGeneration.NOW + state, SeedGeneration.percent(shownShare));
        }
    }
}
