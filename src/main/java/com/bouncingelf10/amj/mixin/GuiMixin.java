package com.bouncingelf10.amj.mixin;

import com.bouncingelf10.amj.internal.AnimatedLoadingOverlay;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Overlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
public abstract class GuiMixin {
    @Shadow private Overlay overlay;

    @Inject(method = "setOverlay", at = @At("HEAD"))
    private void amj$closePreviousAnimation(Overlay replacement, CallbackInfo ci) {
        if (overlay != replacement && overlay instanceof AnimatedLoadingOverlay animated) {
            animated.amj$onRemoved();
        }
    }
}
