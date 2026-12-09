package com.thenathe.litelights.gui;

import com.thenathe.litelights.api.ModuleSettings.Fact;
import com.thenathe.litelights.api.ModuleSettings.Readout;
import com.thenathe.litelights.api.ModuleSettings.Step;
import com.thenathe.litelights.gui.widget.Ink;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Draws a status row's picture of progress (ModuleSettings.Readout) under the row, in the page's
 * own look: the steps side by side, each a short name with a tick once done, a dot while under
 * way, and a thin bar in the colour of where it stands; then the facts as small chips, as many to
 * a line as fit. Its height depends only on how many chip lines the facts take, so the page lays
 * out again only when that changes.
 */
final class ReadoutPainter {
    /** The steps' strip: a name line, a gap and the bar. */
    private static final int STEPS_H = 15;
    private static final int BAR_Y = 11;
    private static final int BAR_H = 3;
    private static final int STEP_GAP = 5;
    private static final int MARK_W = 9;
    private static final int CHIP_H = 11;
    private static final int CHIP_LINE = 13;
    private static final int CHIP_GAP = 3;
    private static final int CHIP_PAD = 3;
    private static final int TOP = 3;
    private static final int BOTTOM = 3;

    private ReadoutPainter() {
    }

    /** How tall the picture is at this width. */
    static int height(Font font, Readout readout, int width) {
        int chipLines = chipLines(font, readout, width);
        return TOP + (readout.steps().isEmpty() ? 0 : STEPS_H) + chipLines * CHIP_LINE + BOTTOM;
    }

    static void draw(GuiGraphicsExtractor graphics, Font font, Readout readout, int x, int y, int width) {
        y += TOP;
        int count = readout.steps().size();
        if (count > 0) {
            int stepW = (width - STEP_GAP * (count - 1)) / count;
            for (int i = 0; i < count; i++) {
                drawStep(graphics, font, readout.steps().get(i), x + i * (stepW + STEP_GAP), y, stepW);
            }
            y += STEPS_H;
        }
        int chipX = x;
        for (Fact fact : readout.facts()) {
            int chipW = chipWidth(font, fact, width);
            if (chipX > x && chipX + chipW > x + width) {
                chipX = x;
                y += CHIP_LINE;
            }
            int colour = colour(fact);
            Surfaces.chip(graphics, chipX, y, chipW, CHIP_H, colour);
            String text = Ink.trim(font, fact.text().getString(), chipW - CHIP_PAD * 2);
            graphics.text(font, text, chipX + CHIP_PAD, y + 2, colour, false);
            chipX += chipW + CHIP_GAP;
        }
    }

    private static void drawStep(GuiGraphicsExtractor graphics, Font font, Step step, int x, int y, int w) {
        int colour = switch (step.state()) {
            case DONE -> Theme.GOOD;
            case NOW -> Theme.ACCENT;
            case WAITING -> Theme.TEXT_OFF;
        };
        switch (step.state()) {
            case DONE -> Glyphs.CHECK.draw(graphics, x, y + 1, colour);
            case NOW -> Surfaces.rounded(graphics, x + 1, y + 1, 5, 5, colour);
            case WAITING -> Surfaces.outline(graphics, x + 1, y + 1, 5, 5, colour);
        }
        int textColour = switch (step.state()) {
            case DONE -> Theme.TEXT_DIM;
            case NOW -> Theme.TEXT;
            case WAITING -> Theme.TEXT_OFF;
        };
        String name = Ink.trim(font, step.name().getString(), w - MARK_W);
        graphics.text(font, name, x + MARK_W, y, textColour, false);
        int barY = y + BAR_Y;
        graphics.fill(x, barY, x + w, barY + BAR_H, Theme.WELL);
        int filled = (int) Math.round(Math.clamp(step.share(), 0.0, 1.0) * w);
        if (filled > 0) {
            graphics.fill(x, barY, x + filled, barY + BAR_H, colour);
        }
    }

    private static int colour(Fact fact) {
        return switch (fact.tone()) {
            case PLAIN -> Theme.TEXT_DIM;
            case GOOD -> Theme.GOOD;
            case HELD -> Theme.NOTICE;
        };
    }

    private static int chipWidth(Font font, Fact fact, int width) {
        return Math.min(width, font.width(fact.text()) + CHIP_PAD * 2);
    }

    private static int chipLines(Font font, Readout readout, int width) {
        if (readout.facts().isEmpty()) {
            return 0;
        }
        int lines = 1;
        int used = 0;
        for (Fact fact : readout.facts()) {
            int chipW = chipWidth(font, fact, width);
            if (used > 0 && used + chipW > width) {
                lines++;
                used = 0;
            }
            used += chipW + CHIP_GAP;
        }
        return lines;
    }
}
