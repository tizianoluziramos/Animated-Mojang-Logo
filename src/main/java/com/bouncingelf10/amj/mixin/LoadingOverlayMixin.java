package com.bouncingelf10.amj.mixin;

import com.bouncingelf10.amj.AnimatedMojangLogoClient;
import com.bouncingelf10.amj.config.ModConfig;
import com.bouncingelf10.amj.internal.AnimatedLoadingOverlay;
import com.bouncingelf10.amj.internal.ColorManager;
import com.bouncingelf10.amj.internal.MojangAnimFrameManager;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LoadingOverlay.class)
public class LoadingOverlayMixin implements AnimatedLoadingOverlay {

	@Unique
	private static final long AMJ_FADE_OUT_MS = 150;

	@Unique
	private MojangAnimFrameManager amj$animation;

	@Inject(method = "isReadyToFadeOut", at = @At("HEAD"), cancellable = true)
	private void amj$skipFadeInDelay(CallbackInfoReturnable<Boolean> cir) {
		if (amj$enabled()) cir.setReturnValue(true);
	}

	@Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
	private void amj$extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta,
			CallbackInfo ci) {
		if (!amj$enabled()) return;
		ci.cancel();

		LoadingOverlayAccessor self = (LoadingOverlayAccessor) this;
		long now = Util.getMillis();
		long fadeOutStart = self.getFadeOutStart();
		boolean loading = fadeOutStart == -1L;
		float opacity = 1f;
		if (loading) {
			if (amj$animation == null) amj$animation = new MojangAnimFrameManager(self.getMinecraft(), now);
			smoothProgress(self);
		} else {
			long elapsed = now - fadeOutStart;
			if (self.getMinecraft().gui.screen() != null) {
				self.getMinecraft().gui.screen().extractRenderStateWithTooltipAndSubtitles(graphics, 0, 0, delta);
			} else {
				self.getMinecraft().gui.hud.extractDeferredSubtitles();
			}
			if (elapsed >= AMJ_FADE_OUT_MS) {
				AnimatedMojangLogoClient.hasRunOnce = true;
				self.getMinecraft().gui.setOverlay(null);
				return;
			}
			graphics.nextStratum();
			opacity = 1f - (float) elapsed / AMJ_FADE_OUT_MS;
		}

		graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(),
				ColorManager.applyAlpha(ColorManager.getBackground(), opacity));
		if (amj$animation != null) amj$animation.render(graphics, now, opacity, loading);
		renderProgressBar(graphics, opacity, loading ? self.getCurrentProgress() : 1f);
	}

	@Unique
	private boolean amj$enabled() {
		return AnimatedMojangLogoClient.isInit && ModConfig.isEnabled()
				&& !(AnimatedMojangLogoClient.hasRunOnce && ModConfig.shouldOnlyPlayOnce());
	}

	@Override
	public void amj$onRemoved() {
		if (amj$animation != null) {
			amj$animation.close();
			amj$animation = null;
		}
	}

	@Unique
	private void smoothProgress(LoadingOverlayAccessor self) {
		float raw = self.getReload().getActualProgress();
		self.setCurrentProgress(Mth.clamp(self.getCurrentProgress() * 0.95F + raw * 0.050000012F, 0.0F, 1.0F));
	}

	@Unique
	private void renderProgressBar(GuiGraphicsExtractor graphics, float alpha, float progress) {
		int w = graphics.guiWidth();
		int h = graphics.guiHeight();
		int centerX = w / 2;
		int barHalfWidth = (int) (Math.min(w * 0.75, h) * 0.25 * 4.0 * 0.5);
		int barY = (int) (h * 0.8325);

		drawProgressBar(graphics,
				centerX - barHalfWidth, barY - 5,
				centerX + barHalfWidth, barY + 5,
				alpha, progress);
	}

	@Unique
	private void drawProgressBar(GuiGraphicsExtractor graphics, int x1, int y1, int x2, int y2, float alpha,
			float progress) {
		int width = x2 - x1;
		int filled = Math.min(Mth.ceil((width - 2) * progress), width - 4);
		int barColor = ColorManager.applyAlpha(ColorManager.getBar(), alpha);
		int backgroundColor = ColorManager.applyAlpha(ColorManager.getBarBackground(), alpha);
		int borderColor = ColorManager.applyAlpha(ColorManager.getBorder(), alpha);

		graphics.fill(x1 + 1, y1, x2 - 1, y1 + 1, borderColor);
		graphics.fill(x1 + 1, y2 - 1, x2 - 1, y2, borderColor);
		graphics.fill(x1, y1, x1 + 1, y2, borderColor);
		graphics.fill(x2 - 1, y1, x2, y2, borderColor);
		graphics.fill(x1 + 1, y1 + 1, x2 - 1, y2 - 1, backgroundColor);
		graphics.fill(x1 + 2, y1 + 2, x1 + 2 + filled, y2 - 2, barColor);
	}
}
