package com.thenathe.litelights.farterrain.api;

/**
 * Adds to land predicted from the seed what a mod generates on top of the game's own generation
 * (structures, roads), so predicted land shows it before it is visited. Called on far terrain's
 * background threads, for squares of land predicted at full detail, after the game's own features
 * where Keep refining places them; never on the client or server thread, and never with the real
 * world: only the square's blocks. Must be thread-safe and quick (a square is a few thousand block
 * columns), and must work from the seed and the position alone, as world generation does, so the
 * same square always gets the same blocks.
 */
@FunctionalInterface
public interface PredictionProvider {
    void addTo(PredictedSquare square);
}
