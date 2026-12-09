package com.thenathe.litelights.gui;

import com.thenathe.litelights.api.VulkanOnly;
import com.thenathe.litelights.gui.widget.LiteButton;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * What LiteLights' settings open to while it is switched off (VulkanOnly): why it is off, how to
 * turn it on, and that the saved settings are kept. Its rows would change nothing on this backend,
 * so none are shown. Mod Menu, the key and Sodium's page all come here.
 */
public final class VulkanOnlyScreen extends Screen {
    private static final int PAD = 10;
    private static final int LINE = 10;
    private static final int BUTTON_H = 20;

    private final Screen parent;
    private LiteButton done;
    private List<FormattedCharSequence> text = List.of();
    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;

    public VulkanOnlyScreen(Screen parent) {
        super(Component.translatable("litelights.vulkan_only.title"));
        this.parent = parent;
    }

    /** The paragraphs, in order: what happened, how to turn LiteLights on, what became of the settings. */
    static List<Component> paragraphs() {
        String backend = Objects.requireNonNullElse(VulkanOnly.backend(), "OpenGL");
        return List.of(
            Component.translatable("litelights.vulkan_only.what", backend),
            Component.translatable("litelights.vulkan_only.how", VulkanOnlyNotice.optionName(), VulkanOnlyNotice.screenName(),
                VulkanOnlyNotice.vulkanChoice(), Component.translatable("options.graphicsApi.default")),
            Component.translatable("litelights.vulkan_only.settings"));
    }

    @Override
    protected void init() {
        panelW = Math.min(400, width - 16);
        int innerW = panelW - 2 * PAD;
        List<FormattedCharSequence> lines = new ArrayList<>();
        for (Component paragraph : paragraphs()) {
            if (!lines.isEmpty()) {
                lines.add(FormattedCharSequence.EMPTY);
            }
            lines.addAll(font.split(paragraph, innerW));
        }
        text = lines;
        panelH = PAD + LINE + 6 + text.size() * LINE + 10 + BUTTON_H + PAD;
        panelX = (width - panelW) / 2;
        panelY = Math.max(4, (height - panelH) / 2);
        done = addRenderableWidget(new LiteButton(panelX + PAD, panelY + panelH - PAD - BUTTON_H, innerW, BUTTON_H,
            CommonComponents.GUI_DONE, this::onClose));
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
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
        y += LINE + 6;
        for (FormattedCharSequence line : text) {
            graphics.text(font, line, x, y, Theme.TEXT, false);
            y += LINE;
        }
    }

    /** For QA: the middle of the Done button. */
    public int[] donePoint() {
        return new int[] {done.getX() + done.getWidth() / 2, done.getY() + done.getHeight() / 2};
    }

    /** For QA: whether the panel lies wholly inside the window. */
    public boolean fitsWindow() {
        return panelX >= 0 && panelY >= 0 && panelX + panelW <= width && panelY + panelH <= height;
    }
}
