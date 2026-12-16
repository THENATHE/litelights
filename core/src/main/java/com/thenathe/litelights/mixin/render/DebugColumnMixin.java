package com.thenathe.litelights.mixin.render;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.thenathe.litelights.api.VulkanOnly;
import com.thenathe.litelights.gui.DebugColumnExtent;
import net.minecraft.client.gui.components.debug.DebugColumn;
import net.minecraft.client.renderer.Rect2i;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Notes the box each group of debug lines is drawn in, as the column draws it, so the progress
 * display can go under lines pinned to show always (gui.WorkProgressHud). Changes nothing drawn.
 * Not required: beside a mod that draws the debug screen its own way the display simply doesn't
 * step under pinned lines, rather than the game not starting.
 */
@Mixin(DebugColumn.class)
abstract class DebugColumnMixin implements DebugColumnExtent {
    @Unique
    private int litelights$left = Integer.MAX_VALUE;
    @Unique
    private int litelights$right;
    @Unique
    private int litelights$bottom;

    @Inject(method = {"newFrame", "clear"}, at = @At("HEAD"), require = 0)
    private void litelights$forgetLines(CallbackInfo info) {
        if (VulkanOnly.switchedOff()) {
            return;
        }
        litelights$left = Integer.MAX_VALUE;
        litelights$right = 0;
        litelights$bottom = 0;
    }

    @ModifyExpressionValue(method = "add", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/components/debug/DebugGroupContents;extract(Lnet/minecraft/client/gui/GuiGraphicsExtractor;ILnet/minecraft/client/gui/Font;Lnet/minecraft/client/gui/components/debug/DebugColumn$Side;I)Lnet/minecraft/client/renderer/Rect2i;"), require = 0)
    private Rect2i litelights$noteLines(Rect2i drawn) {
        if (VulkanOnly.switchedOff()) {
            return drawn;
        }
        litelights$left = Math.min(litelights$left, drawn.getX());
        litelights$right = Math.max(litelights$right, drawn.getX() + drawn.getWidth());
        litelights$bottom = Math.max(litelights$bottom, drawn.getY() + drawn.getHeight());
        return drawn;
    }

    @Override
    public int litelights$left() {
        return litelights$left;
    }

    @Override
    public int litelights$right() {
        return litelights$right;
    }

    @Override
    public int litelights$bottom() {
        return litelights$bottom;
    }
}
