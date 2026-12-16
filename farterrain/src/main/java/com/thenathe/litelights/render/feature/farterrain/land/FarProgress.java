package com.thenathe.litelights.render.feature.farterrain.land;

import com.thenathe.litelights.api.ModuleSettings.Fact;
import com.thenathe.litelights.api.ModuleSettings.FactTone;
import com.thenathe.litelights.api.ModuleSettings.Readout;
import com.thenathe.litelights.api.ModuleSettings.Step;
import com.thenathe.litelights.api.ModuleSettings.StepState;
import com.thenathe.litelights.api.WorkProgress;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * The progress display on the game's screen while far terrain works (Progress on screen, on the
 * Far Terrain page; docs/FAR-TERRAIN.md): what counts as working, and what the display says. Core
 * draws it (WorkProgress); when it comes and goes is {@link ProgressTiming}'s.
 *
 * <p>Working is predicting or refining from the seed (not paused), reading the world's saved
 * chunks, or building meshes, once at least {@link #MESHES_WORTH_SHOWING} are waiting. Seed
 * generation's part is the Doing now row's own status and picture (SeedGeneration.activity, with
 * its numbers in SeedActivity.Work), so the two always say the same; reading and building, which
 * Doing now doesn't cover, are worded here.
 *
 * <p>Nearly free: once a frame it reads a few counters far terrain keeps anyway, and the text is
 * made again at most four times a second, as Doing now's is.
 */
final class FarProgress {
    /** Meshes waiting before building them shows: a few tiles meshed again while walking never do. */
    static final int MESHES_WORTH_SHOWING = 8;
    private static final long TEXT_NANOS = 250_000_000L;
    private static final String KEY = "litelights.option.far_terrain.progress.";
    private static final String READING = "reading";
    private static final String BUILDING = "building";

    private final ProgressTiming timing = new ProgressTiming();
    private @Nullable WorkProgress shown;
    private long madeAt;
    /** The work the display last showed: a seed generation state, {@link #READING} or {@link #BUILDING}. */
    private String lastWork = "";
    /** Meshes built when the display started showing them being built, so its count starts at none. */
    private long meshesBefore;

    /** What core draws this frame, or null for nothing. */
    @Nullable WorkProgress shown() {
        return shown;
    }

    /** Once a frame, after far terrain's own frame update; {@code session} null while far terrain is closed. */
    void frame(@Nullable FarLandSettings settings, @Nullable FarLandSession session, @Nullable SeedGeneration seeds) {
        if (settings == null || session == null || !settings.enabled.on() || !settings.progress.on()) {
            clear();
            return;
        }
        long now = System.nanoTime();
        SeedActivity seed = seeds != null && settings.seedGeneration.on() ? seeds.activity() : null;
        SeedActivity.Work seedWork = seed == null ? null : seed.work();
        SavedLand saved = session.savedLand();
        boolean predicting = seedWork != null && seedWork.running();
        boolean reading = saved != null && saved.reading();
        int meshesToGo = session.meshesToGo();
        boolean building = meshesToGo >= (timing.shown() ? 1 : MESHES_WORTH_SHOWING);
        if (!timing.step(predicting || reading || building, now)) {
            shown = null;
            lastWork = "";
            return;
        }
        boolean stopped = timing.stopped(now);
        if (shown != null && (now - madeAt < TEXT_NANOS || !(predicting || reading || meshesToGo > 0) && !stopped)) {
            // Not time to word it again yet, or a pause between bursts: shown as it was.
            return;
        }
        madeAt = now;
        String work = predicting ? seedWork.state() : reading ? READING : meshesToGo > 0 ? BUILDING : lastWork;
        if (work.equals(BUILDING) && !lastWork.equals(BUILDING)) {
            meshesBefore = session.meshesBuilt();
        }
        lastWork = work;
        WorkProgress.Style style = settings.progressStyle.get();
        WorkProgress.Position position = settings.progressPosition.get();
        if (!work.equals(READING) && !work.equals(BUILDING) && seed != null && seedWork != null) {
            // Seed generation's work, or what it says now that it has stopped (done, or refining paused).
            double bar = stopped ? seedWork.share() : timing.bar(work, seedWork.share());
            Component status = seedWork.status(bar);
            shown = new WorkProgress(style, position, line(status), title(), status, bar, stopped && bar >= 1.0, seed.readout(), seed.detail());
            return;
        }
        if (stopped) {
            Component status = Component.translatable(KEY + "built");
            shown = new WorkProgress(style, position, line(status), title(), status, 1.0, true, landReadout(saved, 0, 0, false, false), null);
            return;
        }
        if (work.equals(READING)) {
            int read = saved.regionsRead();
            double bar = timing.bar(READING, share(read, read + saved.regionsLeft()));
            Component status = Component.translatable(KEY + READING, SeedGeneration.percent(bar));
            shown = new WorkProgress(style, position, line(status), title(), status, bar, false,
                landReadout(saved, 0, meshesToGo, true, meshesToGo > 0), null);
            return;
        }
        long built = Math.max(0L, session.meshesBuilt() - meshesBefore);
        double bar = timing.bar(BUILDING, share(built, built + meshesToGo));
        Component status = Component.translatable(KEY + BUILDING, SeedGeneration.percent(bar));
        shown = new WorkProgress(style, position, line(status), title(), status, bar, false,
            landReadout(saved, built, meshesToGo, false, true), null);
    }

    /** Lets go of the display: far terrain closed or switched off, or the display switched off. */
    void clear() {
        timing.reset();
        shown = null;
        lastWork = "";
    }

    /**
     * Reading and building as the settings page's picture: the world's saved land (single player,
     * while it is read) and the meshes, then the counts.
     */
    private static Readout landReadout(@Nullable SavedLand saved, long built, int meshesToGo, boolean reading, boolean building) {
        List<Step> steps = new ArrayList<>(2);
        List<Fact> facts = new ArrayList<>(2);
        if (saved != null) {
            int read = saved.regionsRead();
            int all = read + saved.regionsLeft();
            steps.add(new Step(Component.translatable(KEY + "stage.saved"), share(read, all),
                reading ? StepState.NOW : read >= all ? StepState.DONE : StepState.WAITING));
            if (reading) {
                facts.add(new Fact(Component.translatable(KEY + "fact.regions", number(read), number(all)), FactTone.PLAIN));
            }
            if (saved.chunksImported() > 0) {
                facts.add(new Fact(Component.translatable(KEY + "fact.chunks", number(saved.chunksImported())), FactTone.PLAIN));
            }
        }
        steps.add(new Step(Component.translatable(KEY + "stage.meshes"), building ? share(built, built + meshesToGo) : 1.0,
            building ? StepState.NOW : StepState.DONE));
        if (building) {
            facts.add(new Fact(Component.translatable(KEY + "fact.meshes", number(built), number(built + meshesToGo)), FactTone.PLAIN));
        }
        return new Readout(steps, facts);
    }

    private static Component title() {
        return Component.translatable(KEY + "title");
    }

    private static Component line(Component status) {
        return Component.translatable(KEY + "line", status);
    }

    private static double share(long done, long all) {
        return all <= 0 ? 1.0 : done / (double) all;
    }

    private static String number(long value) {
        return String.format(Locale.ROOT, "%,d", value);
    }
}
