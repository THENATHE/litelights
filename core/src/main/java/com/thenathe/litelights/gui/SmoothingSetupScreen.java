package com.thenathe.litelights.gui;

import com.thenathe.litelights.api.VulkanOnly;
import com.thenathe.litelights.config.FirstSetup;
import com.thenathe.litelights.config.FirstSetup.Smoothing;
import com.thenathe.litelights.gui.widget.Ink;
import com.thenathe.litelights.gui.widget.LiteButton;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * The first-time setup's second question (1.3.1): how edges are smoothed. It follows the computer
 * question in the same panel style: the five answers on the left, FSR 3 chosen to start with and
 * marked recommended, a box on the right saying what the pointed-at answer does, and under them the
 * render scale while an FSR answer is chosen. Done applies the answer (FirstSetup.chooseSmoothing);
 * Escape leaves anti-aliasing and upscaling as they are.
 */
public final class SmoothingSetupScreen extends Screen {
    private static final String KEY = "litelights.setup.smoothing.";
    private static final int PAD = 10;
    private static final int LINE = 10;
    private static final int BUTTON_H = 20;
    private static final int GAP = 4;
    private static final int BOX_PAD = 6;
    private static final int SCALE_COLUMNS_WIDE = 4;

    private final Screen parent;
    private final List<LiteButton> answerButtons = new ArrayList<>();
    private final List<LiteButton> scaleButtons = new ArrayList<>();
    private final List<Integer> scaleOrder = Smoothing.FSR3.scales();
    private LiteButton doneButton;
    private Smoothing chosen = Smoothing.RECOMMENDED;
    private int scale = FirstSetup.RECOMMENDED_SCALE;
    /** What the box describes: an answer, or a render scale's percent. */
    private Object described;

    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private int boxX;
    private int boxY;
    private int boxW;
    private int boxH;
    private int scaleCaptionY;
    private int footerY;
    private List<FormattedCharSequence> subtitle = List.of();

    private SmoothingSetupScreen(Screen parent) {
        super(Component.translatable(KEY + "title"));
        this.parent = parent;
    }

    /**
     * The question, to show after the computer question; or straight back to {@code parent} while
     * LiteLights is switched off on this backend, where none of its rows do anything.
     */
    public static Screen after(Screen parent) {
        return VulkanOnly.switchedOff() ? parent : new SmoothingSetupScreen(parent);
    }

    @Override
    protected void init() {
        answerButtons.clear();
        scaleButtons.clear();
        panelW = Math.min(440, width - 16);
        int innerW = panelW - 2 * PAD;
        int leftW = Math.min(190, (innerW - PAD) / 2);
        boxW = innerW - PAD - leftW;
        subtitle = font.split(Component.translatable(KEY + "subtitle"), innerW);

        int stackH = Smoothing.values().length * (BUTTON_H + GAP) - GAP;
        boxH = Math.max(stackH, tallestDescription());
        // One row of render scales when they fit across, two otherwise. Where two rows would leave the
        // panel taller than the window (GUI scale 4 at 1080p), one row of bare percentages: the box
        // still names each one as it is pointed at.
        int columns = scaleColumns(innerW);
        boolean percentOnly = false;
        if (columns < SCALE_COLUMNS_WIDE && panelHeight(columns) > height - 8) {
            columns = SCALE_COLUMNS_WIDE;
            percentOnly = true;
        }
        panelH = panelHeight(columns);
        panelX = (width - panelW) / 2;
        panelY = Math.max(4, (height - panelH) / 2);

        int left = panelX + PAD;
        int y = panelY + PAD + LINE + 4 + subtitle.size() * LINE + 8;
        boxX = left + leftW + PAD;
        boxY = y;
        for (Smoothing smoothing : Smoothing.values()) {
            LiteButton button = new LiteButton(left, y, leftW, BUTTON_H, name(smoothing), () -> choose(smoothing));
            button.chosenWhen(() -> chosen == smoothing);
            if (smoothing == Smoothing.RECOMMENDED) {
                button.tag(Component.translatable(KEY + "recommended"));
            }
            answerButtons.add(addRenderableWidget(button));
            y += BUTTON_H + GAP;
        }

        scaleCaptionY = boxY + boxH + 8;
        int scaleY = scaleCaptionY + LINE + 2;
        int scaleW = (innerW - (columns - 1) * GAP) / columns;
        for (int i = 0; i < scaleOrder.size(); i++) {
            int percent = scaleOrder.get(i);
            int x = left + (i % columns) * (scaleW + GAP);
            int rowY = scaleY + (i / columns) * (BUTTON_H + GAP);
            LiteButton button = new LiteButton(x, rowY, scaleW, BUTTON_H, Component.translatable(KEY + "scale.percent", percent),
                () -> scale = percent);
            if (!percentOnly) {
                button.tag(Component.translatable(KEY + "scale." + scaleName(percent)));
            }
            button.chosenWhen(() -> scale == percent);
            scaleButtons.add(addRenderableWidget(button));
        }
        footerY = panelY + panelH - PAD - BUTTON_H;
        int doneW = Math.max(70, font.width(Component.translatable(KEY + "done")) + 20);
        doneButton = addRenderableWidget(new LiteButton(panelX + panelW - PAD - doneW, footerY, doneW, BUTTON_H,
            Component.translatable(KEY + "done"), this::done));
        showScales();
    }

    private int panelHeight(int scaleColumns) {
        int scaleRows = (scaleOrder.size() + scaleColumns - 1) / scaleColumns;
        int scaleH = LINE + 2 + scaleRows * (BUTTON_H + GAP) - GAP;
        return PAD + LINE + 4 + subtitle.size() * LINE + 8 + boxH + 8 + scaleH + 8 + BUTTON_H + PAD;
    }

    /** Four across when the longest label fits a quarter of the width, else two. */
    private int scaleColumns(int innerW) {
        int widest = 0;
        for (int percent : scaleOrder) {
            Component label = Component.translatable(KEY + "scale.percent", percent);
            Component tag = Component.translatable(KEY + "scale." + scaleName(percent));
            widest = Math.max(widest, font.width(label) + 4 + font.width(tag) + 12);
        }
        int quarter = (innerW - (SCALE_COLUMNS_WIDE - 1) * GAP) / SCALE_COLUMNS_WIDE;
        return widest <= quarter ? SCALE_COLUMNS_WIDE : 2;
    }

    private static Component name(Smoothing smoothing) {
        return Component.translatable(KEY + key(smoothing));
    }

    private static String key(Smoothing smoothing) {
        return smoothing.name().toLowerCase(Locale.ROOT);
    }

    /** The translation key's last part for a render scale: AMD's point names, and 100 % as anti-aliasing only. */
    private static String scaleName(int percent) {
        return switch (percent) {
            case 50 -> "performance";
            case 59 -> "balanced";
            case 67 -> "quality";
            default -> "native";
        };
    }

    private void choose(Smoothing smoothing) {
        chosen = smoothing;
        if (smoothing.upscales() && !smoothing.scales().contains(scale)) {
            scale = FirstSetup.RECOMMENDED_SCALE;
        }
        showScales();
    }

    /** The render scales show only for an FSR answer, and 100 % only for FSR 3. */
    private void showScales() {
        for (int i = 0; i < scaleButtons.size(); i++) {
            scaleButtons.get(i).setVisible(chosen.scales().contains(scaleOrder.get(i)));
        }
    }

    private void done() {
        FirstSetup.chooseSmoothing(chosen, chosen.upscales() ? scale : FirstSetup.RECOMMENDED_SCALE);
        minecraft.gui.setScreen(parent);
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    /** The box's height for the longest description at this width. */
    private int tallestDescription() {
        int tallest = 0;
        for (Smoothing smoothing : Smoothing.values()) {
            tallest = Math.max(tallest, font.split(Component.translatable(KEY + key(smoothing) + ".description"), boxW - 2 * BOX_PAD).size());
        }
        for (int percent : scaleOrder) {
            tallest = Math.max(tallest, font.split(scaleDescription(percent), boxW - 2 * BOX_PAD).size());
        }
        return BOX_PAD + LINE + 2 + tallest * LINE + BOX_PAD;
    }

    private static Component scaleDescription(int percent) {
        return Component.translatable(KEY + "scale." + scaleName(percent) + ".description");
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        super.extractBackground(graphics);
        graphics.fill(0, 0, width, height, Theme.WORLD_DIM_DOCKED);
        Surfaces.panel(graphics, panelX, panelY, panelW, panelH);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
        int x = panelX + PAD;
        int y = panelY + PAD;
        graphics.text(font, title, x, y, Theme.TITLE, true);
        y += LINE + 4;
        for (FormattedCharSequence line : subtitle) {
            graphics.text(font, line, x, y, Theme.TEXT_DIM, false);
            y += LINE;
        }
        described = null;
        for (int i = 0; i < answerButtons.size(); i++) {
            if (Ink.hot(answerButtons.get(i))) {
                described = Smoothing.values()[i];
            }
        }
        for (int i = 0; i < scaleButtons.size(); i++) {
            if (scaleButtons.get(i).isVisible() && Ink.hot(scaleButtons.get(i))) {
                described = scaleOrder.get(i);
            }
        }
        drawDescription(graphics);
        if (chosen.upscales()) {
            graphics.text(font, Component.translatable(KEY + "scale"), x, scaleCaptionY, Theme.CAPTION, false);
        }
        int hintW = doneButton.getX() - x - PAD;
        List<FormattedCharSequence> hint = font.split(Component.translatable(KEY + "hint"), Math.max(40, hintW));
        int hintY = footerY + (BUTTON_H - hint.size() * LINE) / 2 + 1;
        for (FormattedCharSequence line : hint) {
            graphics.text(font, line, x, hintY, Theme.TEXT_DIM, false);
            hintY += LINE;
        }
    }

    /** The pointed-at answer or render scale, else the chosen answer. */
    private void drawDescription(GuiGraphicsExtractor graphics) {
        Surfaces.framed(graphics, boxX, boxY, boxW, boxH, Theme.WELL, Theme.CARD_EDGE);
        int x = boxX + BOX_PAD;
        int y = boxY + BOX_PAD;
        Component heading;
        Component body;
        if (described instanceof Integer percent) {
            heading = Component.translatable(KEY + "scale.heading", percent, Component.translatable(KEY + "scale." + scaleName(percent)));
            body = scaleDescription(percent);
        } else {
            Smoothing shown = described instanceof Smoothing pointed ? pointed : chosen;
            heading = name(shown);
            body = Component.translatable(KEY + key(shown) + ".description");
        }
        graphics.text(font, heading, x, y, Theme.TEXT_STRONG, true);
        y += LINE + 2;
        for (FormattedCharSequence line : font.split(body, boxW - 2 * BOX_PAD)) {
            graphics.text(font, line, x, y, Theme.TEXT, false);
            y += LINE;
        }
    }

    /** For QA: the middle of an answer's button, by its name in lower case ("fsr3"). */
    public int[] answerPoint(String answer) {
        return middle(answerButtons.get(Smoothing.valueOf(answer.toUpperCase(Locale.ROOT)).ordinal()));
    }

    /** For QA: the middle of a render scale's button, or null while it is hidden. */
    public int[] scalePoint(int percent) {
        int index = scaleOrder.indexOf(percent);
        return index < 0 || !scaleButtons.get(index).isVisible() ? null : middle(scaleButtons.get(index));
    }

    public int[] donePoint() {
        return middle(doneButton);
    }

    /** For QA: the chosen answer's name in lower case, and the chosen scale. */
    public String chosenAnswer() {
        return key(chosen);
    }

    public int chosenScale() {
        return scale;
    }

    /** For QA: the render scales shown now. */
    public List<Integer> shownScales() {
        List<Integer> shown = new ArrayList<>();
        for (int i = 0; i < scaleButtons.size(); i++) {
            if (scaleButtons.get(i).isVisible()) {
                shown.add(scaleOrder.get(i));
            }
        }
        return shown;
    }

    /** For QA: what the box describes, an answer's name or a scale's percent, or null for the chosen answer. */
    public String describedKey() {
        return described instanceof Smoothing smoothing ? key(smoothing) : described == null ? null : String.valueOf(described);
    }

    /** For QA: whether the panel lies wholly inside the window. */
    public boolean fitsWindow() {
        return panelX >= 0 && panelY >= 0 && panelX + panelW <= width && panelY + panelH <= height;
    }

    private static int[] middle(LiteButton button) {
        return new int[] {button.getX() + button.getWidth() / 2, button.getY() + button.getHeight() / 2};
    }
}
