package com.thenathe.litelights.gui;

/**
 * Where a column of the game's debug screen drew its lines in its last frame, in the debug
 * screen's own scale (mixin.render.DebugColumnMixin): the progress display stays clear of lines
 * pinned to show always (WorkProgressHud). A bottom of 0 means nothing was drawn.
 */
public interface DebugColumnExtent {
    int litelights$left();

    int litelights$right();

    int litelights$bottom();
}
