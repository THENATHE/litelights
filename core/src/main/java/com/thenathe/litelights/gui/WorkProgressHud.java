package com.thenathe.litelights.gui;

import com.mojang.blaze3d.platform.Window;
import com.thenathe.litelights.LiteLightsClient;
import com.thenathe.litelights.api.LiteLightsApi;
import com.thenathe.litelights.api.WorkProgress;
import com.thenathe.litelights.gui.widget.Ink;
import com.thenathe.litelights.mixin.render.BossHealthOverlayAccessor;
import com.thenathe.litelights.mixin.render.DebugScreenOverlayAccessor;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import org.jspecify.annotations.Nullable;

/**
 * Draws a module's work in progress over the HUD (api.WorkProgress; far terrain's while it builds,
 * docs/SETTINGS-API.md, "Progress on the screen"): as a boss bar in the game's own look, as one
 * short line with a small bar (compact), or as the settings page's picture of progress on a small
 * panel (verbose, ReadoutPainter). The boss bar is drawn here alone and never touches the game's
 * boss events; the real boss bars are counted, so in the top centre it goes in the next free
 * place under them, as another boss bar would. Hidden with the HUD (F1) and while the full debug
 * screen (F3) is open; debug lines pinned to show always (the frame rate, say) stay, and wherever
 * the display would cover them it goes under them instead, by the boxes the game drew them in
 * (DebugColumnExtent). Reads one object a frame and makes nothing new unless the verbose style's
 * line under the heading has to be wrapped again.
 */
public final class WorkProgressHud implements HudElement {
    private static final Identifier ID = LiteLightsClient.id("work_progress");
    private static final Identifier BAR_BACKGROUND = Identifier.withDefaultNamespace("boss_bar/yellow_background");
    private static final Identifier BAR_PROGRESS = Identifier.withDefaultNamespace("boss_bar/yellow_progress");
    private static final Identifier DONE_BACKGROUND = Identifier.withDefaultNamespace("boss_bar/green_background");
    private static final Identifier DONE_PROGRESS = Identifier.withDefaultNamespace("boss_bar/green_progress");
    private static final int BAR_W = 182;
    private static final int BAR_H = 5;
    /**
     * The game's boss bars: the first one's name this far down and its bar at {@link #BOSS_FIRST_BAR},
     * each next one {@link #BOSS_STEP} lower, and none started once a third of the screen is used.
     */
    private static final int BOSS_TOP = 3;
    private static final int BOSS_FIRST_BAR = 12;
    private static final int BOSS_STEP = 19;
    /** The game's effect icons in the top right: a row of 24 high from this far down, the harmful ones 26 under. */
    private static final int EFFECTS_TOP = 1;
    private static final int EFFECTS_DEMO_TOP = 16;
    private static final int EFFECT_ROW = 26;
    private static final int EFFECT_ICON = 24;
    private static final int MARGIN = 4;
    /** Space left between pinned debug lines and the display under them. */
    private static final int UNDER_DEBUG_GAP = 2;
    private static final int PAD = 5;
    private static final int VERBOSE_W = 260;
    private static final int COMPACT_H = 13;
    private static final int MINI_BAR_W = 36;
    private static final int MINI_BAR_H = 3;
    private static final int TEXT_GAP = 6;
    private static final int LINE = 10;
    private static final int PANEL_FILL = Theme.withAlpha(Theme.PANEL, 0xE0);

    /** The verbose style's line under the heading, wrapped for this progress at this width. */
    private @Nullable WorkProgress wrappedFor;
    private int wrappedWidth;
    private List<FormattedCharSequence> wrapped = List.of();

    private WorkProgressHud() {
    }

    /** Once, as the client starts: after the game's boss bars, so it is drawn over what comes before them. */
    public static void register() {
        HudElementRegistry.attachElementAfter(VanillaHudElements.BOSS_BAR, ID, new WorkProgressHud());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        WorkProgress progress = LiteLightsApi.farTerrain().progress();
        if (progress == null) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        Hud hud = minecraft.gui.hud;
        if (hud.isHidden() || minecraft.debugEntries.isOverlayVisible()) {
            return;
        }
        Font font = minecraft.font;
        int screenW = graphics.guiWidth();
        int screenH = graphics.guiHeight();
        int widest = Math.max(40, screenW - 2 * MARGIN);
        int w = switch (progress.style()) {
            case BOSS_BAR -> BAR_W;
            case COMPACT -> Math.min(widest, PAD + font.width(progress.line()) + TEXT_GAP + MINI_BAR_W + PAD);
            case VERBOSE -> Math.min(widest, VERBOSE_W);
        };
        int h = switch (progress.style()) {
            case BOSS_BAR -> font.lineHeight + BAR_H;
            case COMPACT -> COMPACT_H;
            case VERBOSE -> verboseHeight(font, progress, w - 2 * PAD);
        };
        WorkProgress.Position position = place(progress);
        int x = switch (position) {
            case TOP_LEFT, MIDDLE_LEFT, AUTO -> MARGIN;
            case TOP_CENTRE -> (screenW - w) / 2;
            case TOP_RIGHT, MIDDLE_RIGHT -> screenW - w - MARGIN;
        };
        int y = switch (position) {
            case TOP_LEFT, AUTO -> MARGIN;
            case TOP_CENTRE -> underBossBars(hud, progress.style(), screenH);
            case TOP_RIGHT -> Math.max(MARGIN, effectsBottom(minecraft) + 2);
            case MIDDLE_LEFT, MIDDLE_RIGHT -> (screenH - h) / 2;
        };
        x = Math.clamp(x, 0, Math.max(0, screenW - w));
        if (hud.getDebugOverlay().showDebugScreen()) {
            y = underPinnedLines(minecraft, hud, x, y, w);
        }
        y = Math.clamp(y, 0, Math.max(0, screenH - h));
        graphics.nextStratum();
        switch (progress.style()) {
            case BOSS_BAR -> drawBossBar(graphics, font, progress, x, y);
            case COMPACT -> drawCompact(graphics, font, progress, x, y, w);
            case VERBOSE -> drawVerbose(graphics, font, progress, x, y, w, h);
        }
    }

    /** Auto: the top centre for the boss bar, where the game's own are, and the top left for the others. */
    private static WorkProgress.Position place(WorkProgress progress) {
        if (progress.position() != WorkProgress.Position.AUTO) {
            return progress.position();
        }
        return progress.style() == WorkProgress.Style.BOSS_BAR ? WorkProgress.Position.TOP_CENTRE : WorkProgress.Position.TOP_LEFT;
    }

    /** The top centre: the boss bar in the next boss bar's place, a panel just under the last real boss bar. */
    private static int underBossBars(Hud hud, WorkProgress.Style style, int screenH) {
        int bars = bossBarsDrawn(((BossHealthOverlayAccessor) hud.getBossOverlay()).litelights$events().size(), screenH);
        if (style == WorkProgress.Style.BOSS_BAR) {
            return BOSS_TOP + bars * BOSS_STEP;
        }
        return bars == 0 ? MARGIN : BOSS_TOP + bars * BOSS_STEP;
    }

    /**
     * With debug lines pinned to show (the debug screen itself closed), the display's height moved
     * under any of them it would cover. The columns' boxes are from the frame the game last drew
     * them, in the debug screen's own scale, turned into the HUD's here.
     */
    private static int underPinnedLines(Minecraft minecraft, Hud hud, int x, int y, int w) {
        DebugScreenOverlayAccessor debug = (DebugScreenOverlayAccessor) hud.getDebugOverlay();
        DebugColumnExtent left = (DebugColumnExtent) debug.litelights$leftColumn();
        DebugColumnExtent right = (DebugColumnExtent) debug.litelights$rightColumn();
        float scale = debugScale(minecraft);
        int leftRight = left.litelights$bottom() > 0 ? Mth.ceil(left.litelights$right() * scale) : 0;
        int leftBottom = Mth.ceil(left.litelights$bottom() * scale);
        int rightLeft = right.litelights$bottom() > 0 ? (int) Math.floor(right.litelights$left() * scale) : Integer.MAX_VALUE;
        int rightBottom = Mth.ceil(right.litelights$bottom() * scale);
        return clearOfPinnedLines(x, y, w, leftRight, leftBottom, rightLeft, rightBottom);
    }

    /**
     * A box at {@code x}, {@code y} moved down until it is clear of the pinned debug lines: the left
     * column's, from the screen's left edge to {@code leftRight} and down to {@code leftBottom}, and
     * the right column's, from {@code rightLeft} to the right edge and down to {@code rightBottom}
     * (a bottom of 0 for a column with nothing). A box beside them stays where it is.
     */
    static int clearOfPinnedLines(int x, int y, int w, int leftRight, int leftBottom, int rightLeft, int rightBottom) {
        // Moving only ever goes down, so once clear of the left column the box stays clear of it.
        if (leftBottom > 0 && x < leftRight && y < leftBottom) {
            y = leftBottom + UNDER_DEBUG_GAP;
        }
        if (rightBottom > 0 && x + w > rightLeft && y < rightBottom) {
            y = rightBottom + UNDER_DEBUG_GAP;
        }
        return y;
    }

    /** The debug screen's own scale against the HUD's, as the game works it out (its Debug GUI scale option). */
    private static float debugScale(Minecraft minecraft) {
        Window window = minecraft.getWindow();
        int guiScale = window.getGuiScale();
        int chosen = minecraft.options.debugGuiScale().get();
        int debugScale = chosen == -1 ? guiScale
            : chosen == 0 ? window.calculateScale(0, minecraft.isEnforceUnicode()) / 2
            : window.calculateScale(chosen, minecraft.isEnforceUnicode());
        return debugScale > 0 && debugScale < guiScale ? debugScale / (float) guiScale : 1.0f;
    }

    /** How many of {@code bars} boss bars the game draws: it starts no new one once a third of the screen is used. */
    static int bossBarsDrawn(int bars, int screenH) {
        int drawn = 0;
        int nextBar = BOSS_FIRST_BAR;
        while (drawn < bars) {
            drawn++;
            nextBar += BOSS_STEP;
            if (nextBar >= screenH / 3) {
                break;
            }
        }
        return drawn;
    }

    /** The bottom of the game's effect icons in the top right, 0 with none showing. */
    private static int effectsBottom(Minecraft minecraft) {
        LocalPlayer player = minecraft.player;
        if (player == null) {
            return 0;
        }
        boolean beneficial = false;
        boolean harmful = false;
        for (MobEffectInstance effect : player.getActiveEffects()) {
            if (!effect.showIcon()) {
                continue;
            }
            if (effect.getEffect().value().isBeneficial()) {
                beneficial = true;
            } else {
                harmful = true;
            }
        }
        int top = minecraft.isDemo() ? EFFECTS_DEMO_TOP : EFFECTS_TOP;
        return harmful ? top + EFFECT_ROW + EFFECT_ICON : beneficial ? top + EFFECT_ICON : 0;
    }

    /** As the game draws a boss bar: the name centred over it in white with a shadow, then the bar; green once done. */
    private static void drawBossBar(GuiGraphicsExtractor graphics, Font font, WorkProgress progress, int x, int y) {
        int textX = x + (BAR_W - font.width(progress.line())) / 2;
        graphics.text(font, progress.line(), Math.max(1, textX), y, -1);
        int barY = y + font.lineHeight;
        graphics.blitSprite(GuiPipeline.TEXTURED, progress.done() ? DONE_BACKGROUND : BAR_BACKGROUND, x, barY, BAR_W, BAR_H);
        int filled = Mth.lerpDiscrete((float) Math.clamp(progress.share(), 0.0, 1.0), 0, BAR_W);
        if (filled > 0) {
            graphics.blitSprite(GuiPipeline.TEXTURED, progress.done() ? DONE_PROGRESS : BAR_PROGRESS, BAR_W, BAR_H, 0, 0, x, barY, filled, BAR_H);
        }
    }

    /** One line on a small panel in the settings screen's colours, with a small bar at its end. */
    private static void drawCompact(GuiGraphicsExtractor graphics, Font font, WorkProgress progress, int x, int y, int w) {
        Surfaces.framed(graphics, x, y, w, COMPACT_H, PANEL_FILL, Theme.PANEL_EDGE);
        int colour = progress.done() ? Theme.GOOD : Theme.TEXT;
        int room = w - 2 * PAD - TEXT_GAP - MINI_BAR_W;
        if (font.width(progress.line()) <= room) {
            graphics.text(font, progress.line(), x + PAD, y + 3, colour, false);
        } else {
            graphics.text(font, Ink.trim(font, progress.line().getString(), room), x + PAD, y + 3, colour, false);
        }
        int barX = x + w - PAD - MINI_BAR_W;
        int barY = y + (COMPACT_H - MINI_BAR_H) / 2;
        graphics.fill(barX, barY, barX + MINI_BAR_W, barY + MINI_BAR_H, Theme.WELL);
        int filled = (int) Math.round(Math.clamp(progress.share(), 0.0, 1.0) * MINI_BAR_W);
        if (filled > 0) {
            graphics.fill(barX, barY, barX + filled, barY + MINI_BAR_H, progress.done() ? Theme.GOOD : Theme.ACCENT);
        }
    }

    private int verboseHeight(Font font, WorkProgress progress, int innerW) {
        int body;
        if (progress.readout() != null) {
            body = ReadoutPainter.height(font, progress.readout(), innerW);
        } else {
            body = progress.detail() == null ? 0 : wrappedDetail(font, progress, innerW).size() * LINE + 3;
        }
        return PAD + font.lineHeight + body + PAD;
    }

    /**
     * The Doing now row on a small panel: the heading where the row's name is, the status where
     * its control is (with a tick once done), and under them the same picture of progress, or the
     * line that says more while there is none.
     */
    private void drawVerbose(GuiGraphicsExtractor graphics, Font font, WorkProgress progress, int x, int y, int w, int h) {
        Surfaces.framed(graphics, x, y, w, h, PANEL_FILL, Theme.PANEL_EDGE);
        int innerX = x + PAD;
        int innerW = w - 2 * PAD;
        graphics.text(font, progress.title(), innerX, y + PAD, Theme.CAPTION, false);
        int statusRoom = innerW - font.width(progress.title()) - TEXT_GAP - (progress.done() ? Glyphs.CHECK.width() + 2 : 0);
        int statusW = Math.min(font.width(progress.status()), statusRoom);
        int statusX = x + w - PAD - statusW;
        int statusColour = progress.done() ? Theme.GOOD : Theme.TEXT;
        if (font.width(progress.status()) <= statusRoom) {
            graphics.text(font, progress.status(), statusX, y + PAD, statusColour, false);
        } else if (statusRoom > 0) {
            graphics.text(font, Ink.trim(font, progress.status().getString(), statusRoom), statusX, y + PAD, statusColour, false);
        }
        if (progress.done()) {
            Glyphs.CHECK.draw(graphics, statusX - Glyphs.CHECK.width() - 2, y + PAD + 1, Theme.GOOD);
        }
        int bodyY = y + PAD + font.lineHeight;
        if (progress.readout() != null) {
            ReadoutPainter.draw(graphics, font, progress.readout(), innerX, bodyY, innerW);
        } else if (progress.detail() != null) {
            int lineY = bodyY + 3;
            for (FormattedCharSequence line : wrappedDetail(font, progress, innerW)) {
                graphics.text(font, line, innerX, lineY, Theme.TEXT_DIM, false);
                lineY += LINE;
            }
        }
    }

    private List<FormattedCharSequence> wrappedDetail(Font font, WorkProgress progress, int innerW) {
        if (progress != wrappedFor || innerW != wrappedWidth) {
            wrappedFor = progress;
            wrappedWidth = innerW;
            wrapped = progress.detail() == null ? List.of() : font.split(progress.detail(), innerW);
        }
        return wrapped;
    }
}
