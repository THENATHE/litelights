package com.thenathe.litelights.api;

import com.thenathe.litelights.api.ModuleSettings.Readout;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * Work a module shows on the game's screen while it runs, drawn by core over the HUD
 * (docs/SETTINGS-API.md, "Progress on the screen"). The module decides when there is something to
 * show and what it says; core decides where it goes and how it looks. Far terrain's, while it
 * builds, is the one there is ({@link FarTerrainState#progress}).
 *
 * @param style    how it is drawn
 * @param position where it goes
 * @param line     the one line the boss bar and the compact style show ("Far terrain: Predicting, 45%")
 * @param title    the verbose style's heading ("Far terrain")
 * @param status   the verbose style's status beside the heading ("Predicting, 45%")
 * @param share    how far along it is, 0 to 1
 * @param done     the work is done and the display is about to go: drawn in the good colour
 * @param readout  the verbose style's picture of progress, as the settings page draws it; null for none
 * @param detail   the verbose style's line under the heading while there is no picture; null for none
 */
public record WorkProgress(Style style, Position position, Component line, Component title, Component status, double share,
                           boolean done, @Nullable Readout readout, @Nullable Component detail) {
    public enum Style { BOSS_BAR, VERBOSE, COMPACT }

    /** Auto is the top centre for the boss bar, where the game's own boss bars are, and the top left for the others. */
    public enum Position { AUTO, TOP_LEFT, TOP_CENTRE, TOP_RIGHT, MIDDLE_LEFT, MIDDLE_RIGHT }
}
