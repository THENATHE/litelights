package com.thenathe.litelights.gui.widget;

import com.thenathe.litelights.gui.RowValue;
import com.thenathe.litelights.gui.Surfaces;
import com.thenathe.litelights.gui.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/**
 * A whole number typed into a sunken well, for rows where a slider would be too coarse or too long
 * (the custom shadow size). Only digits go in. The number is kept when the player presses Enter or
 * leaves the field; the row rounds it ({@link RowValue#roundTyped}) and the field then shows what
 * was kept. While the field isn't being edited it follows the row, so a reset shows at once.
 */
public final class NumberField extends EditBox {
    private static final int MAX_DIGITS = 6;

    private final RowValue row;

    public NumberField(int w, int h, RowValue row) {
        super(Minecraft.getInstance().font, 0, 0, w, h, row.label());
        this.row = row;
        // Bordered for the text's place (inset and centred on the line); the frame itself is the well drawn below.
        setBordered(true);
        setCentered(true);
        setMaxLength(MAX_DIGITS);
        setTextColor(Theme.TEXT_STRONG);
        setTextColorUneditable(Theme.TEXT_OFF);
        setValue(Integer.toString(row.value()));
    }

    /** Vanilla's sprite frame is left out; {@link #extractWidgetRenderState} draws the well instead. */
    @Override
    public boolean isBordered() {
        return false;
    }

    /** Typing and pasting both come through here; anything but digits is dropped. */
    @Override
    public void insertText(String text) {
        StringBuilder digits = new StringBuilder(text.length());
        text.chars().filter(Character::isDigit).forEach(digit -> digits.append((char) digit));
        super.insertText(digits.toString());
    }

    @Override
    public void setFocused(boolean focused) {
        boolean leaving = isFocused() && !focused;
        super.setFocused(focused);
        if (leaving) {
            keep();
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (isFocused() && event.isConfirmation()) {
            keep();
            return true;
        }
        return super.keyPressed(event);
    }

    /** Sets the typed number on the row, rounded as the row rounds it, and shows the result. */
    private void keep() {
        String typed = getValue();
        if (!typed.isEmpty()) {
            row.set(row.roundTyped(Integer.parseInt(typed)));
        }
        setValue(Integer.toString(row.value()));
    }

    @Override
    public void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        setEditable(active);
        String shown = Integer.toString(row.value());
        if (!isFocused() && !getValue().equals(shown)) {
            setValue(shown);
        }
        int edge = isFocused() ? Theme.ACCENT : active && Ink.hot(this) ? Theme.ACCENT_DEEP : Theme.WELL_EDGE;
        Surfaces.well(graphics, getX(), getY(), getWidth(), getHeight(), edge);
        super.extractWidgetRenderState(graphics, mouseX, mouseY, delta);
    }

    @Override
    protected net.minecraft.network.chat.MutableComponent createNarrationMessage() {
        return Component.translatable("gui.narrate.editBox", row.label(), getValue());
    }
}
