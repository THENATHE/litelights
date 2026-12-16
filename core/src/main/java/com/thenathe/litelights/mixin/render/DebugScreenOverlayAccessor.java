package com.thenathe.litelights.mixin.render;

import net.minecraft.client.gui.components.DebugScreenOverlay;
import net.minecraft.client.gui.components.debug.DebugColumn;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The debug screen's two columns, for where their pinned lines are (gui.WorkProgressHud). Read only. */
@Mixin(DebugScreenOverlay.class)
public interface DebugScreenOverlayAccessor {
    @Accessor("leftColumn")
    DebugColumn litelights$leftColumn();

    @Accessor("rightColumn")
    DebugColumn litelights$rightColumn();
}
