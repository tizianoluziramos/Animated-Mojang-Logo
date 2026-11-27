package com.bouncingelf10.amj.internal;

import com.bouncingelf10.amj.AnimatedMojangLogoClient;
import com.bouncingelf10.amj.config.ModConfig;
import com.bouncingelf10.amj.sound.ModSounds;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.systems.SamplerCache;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

public final class MojangAnimFrameManager implements AutoCloseable {
    private static final int FRAME_COUNT = 79;
    private static final int FPS = 25;
    private static final long LOGO_FADE_IN_MS = 300;
    private static final long ANIMATION_MS = FRAME_COUNT * 1000L / FPS;
    private static final long STUDIOS_FADE_START_MS = ANIMATION_MS + 200;
    private static final long STUDIOS_FADE_MS = 400;
    private static final long LOGO_FADE_OUT_MS = 150;
    private static final float LOGO_ASPECT = 2400f / 514f;
    private static final float STUDIOS_ASPECT = 2240f / 360f;

    private static final Identifier[] FRAMES = new Identifier[FRAME_COUNT];
    private static final Identifier STUDIOS = id("textures/gui/studios.png");
    private static final Executor IMAGE_LOADER = Util.nonCriticalIoPool().forName("Animated Mojang Logo");

    static {
        for (int i = 0; i < FRAME_COUNT; i++) {
            String number = Integer.toString(i + 1);
            FRAMES[i] = id("textures/gui/frames/frame_" + "0".repeat(4 - number.length()) + number + ".png");
        }
    }

    private final Minecraft minecraft;
    private final StreamingTexture logo;
    private final StreamingTexture studios;
    private final long holdMillis;
    private final long startedAt;
    private int requestedFrame = -1;
    private boolean studiosRequested;
    private boolean jinglePlayed;

    public MojangAnimFrameManager(Minecraft minecraft, long now) {
        this.minecraft = minecraft;
        this.startedAt = now;
        this.holdMillis = (long) (Mth.clamp(ModConfig.getHoldSeconds(), 0f, 5f) * 1000);
        this.logo = new StreamingTexture(minecraft, id("loading_logo"));
        this.studios = new StreamingTexture(minecraft, id("loading_studios"));
    }

    public void render(GuiGraphicsExtractor graphics, long now, float overlayOpacity, boolean loading) {
        long elapsed = now - startedAt;
        long holdEnd = STUDIOS_FADE_START_MS + STUDIOS_FADE_MS + holdMillis;
        float opacity = overlayOpacity * (1f - progress(elapsed - holdEnd, LOGO_FADE_OUT_MS));
        if (loading && opacity > 0f) updateTextures(elapsed);
        playJingle();
        if (opacity <= 0f) return;

        if (logo.isReady()) {
            double scale = Math.min(graphics.guiWidth() * 0.75, graphics.guiHeight()) * 0.24;
            int height = (int) scale;
            int width = (int) (height * LOGO_ASPECT);
            int x = graphics.guiWidth() / 2 - width / 2;
            int y = (graphics.guiHeight() - 28) / 2 - height / 2;
            int tint = ColorManager.applyAlpha(ColorManager.getLogo(), opacity * progress(elapsed, LOGO_FADE_IN_MS));
            graphics.blit(RenderPipelines.GUI_TEXTURED, logo.location, x, y, 0, 0, width, height, width, height, tint);
        }

        if (studios.isReady() && elapsed > STUDIOS_FADE_START_MS) {
            int logoHeight = (int) (Math.min(graphics.guiWidth() * 0.75, graphics.guiHeight()) * 0.3);
            int height = (int) (logoHeight * 0.3);
            int width = (int) (height * STUDIOS_ASPECT);
            int x = graphics.guiWidth() / 2 - width / 2;
            int y = graphics.guiHeight() / 2 + logoHeight - logoHeight / 2 - 25;
            int tint = ColorManager.applyAlpha(ColorManager.getStudios(),
                    opacity * progress(elapsed - STUDIOS_FADE_START_MS, STUDIOS_FADE_MS));
            graphics.blit(RenderPipelines.GUI_TEXTURED, studios.location, x, y, 0, 0, width, height, width, height, tint);
        }
    }

    private void updateTextures(long elapsed) {
        int frame = (int) (progress(elapsed - LOGO_FADE_IN_MS, ANIMATION_MS - LOGO_FADE_IN_MS) * (FRAME_COUNT - 1));
        if (requestedFrame <= frame && logo.uploadReady() && requestedFrame < FRAME_COUNT - 1) {
            requestedFrame = Math.max(frame, requestedFrame + 1);
            logo.request(FRAMES[requestedFrame]);
        }

        if (elapsed >= ANIMATION_MS) {
            if (!studiosRequested) {
                studios.request(STUDIOS);
                studiosRequested = true;
            }
            studios.uploadReady();
        }
    }

    private void playJingle() {
        if (!jinglePlayed && logo.isReady()
                && minecraft.getSoundManager().getSoundEvent(ModSounds.STARTUP.location()) != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(ModSounds.STARTUP, 1.0f));
            jinglePlayed = true;
        }
    }

    private static float progress(long elapsed, long duration) {
        return Mth.clamp((float) elapsed / duration, 0f, 1f);
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(AnimatedMojangLogoClient.MOD_ID, path);
    }

    @Override
    public void close() {
        logo.close();
        studios.close();
    }

    private static final class StreamingTexture implements AutoCloseable {
        private final TextureManager textures;
        private final ResourceManager resources;
        private final Identifier location;
        private FrameTexture texture;
        private CompletableFuture<TextureContents> pending;

        private StreamingTexture(Minecraft minecraft, Identifier location) {
            this.textures = minecraft.getTextureManager();
            this.resources = minecraft.getResourceManager();
            this.location = location;
        }

        private void request(Identifier source) {
            pending = CompletableFuture.supplyAsync(() -> {
                try {
                    return TextureContents.load(resources, source);
                } catch (IOException | RuntimeException e) {
                    AnimatedMojangLogoClient.LOGGER.warn("Could not load Mojang logo texture {}", source, e);
                    return null;
                }
            }, IMAGE_LOADER);
        }

        // Only touch the GPU after decoding has finished. Keep drawing the last frame in the meantime.
        private boolean uploadReady() {
            if (pending == null) return true;
            if (!pending.isDone()) return false;

            TextureContents contents = pending.getNow(null);
            pending = null;
            if (contents == null) return true;

            NativeImage image = contents.image();
            if (texture == null || texture.getPixels().getWidth() != image.getWidth()
                    || texture.getPixels().getHeight() != image.getHeight()) {
                texture = new FrameTexture(location, image);
                textures.register(location, texture);
            } else {
                texture.setPixels(image);
                texture.upload();
            }
            texture.setSampling(contents);
            return true;
        }

        private boolean isReady() {
            return texture != null;
        }

        @Override
        public void close() {
            if (pending != null) {
                pending.thenAccept(contents -> {
                    if (contents != null) contents.close();
                });
                pending = null;
            }
            if (texture != null) {
                textures.release(location);
                texture = null;
            }
        }
    }

    private static final class FrameTexture extends DynamicTexture {
        private FrameTexture(Identifier location, NativeImage image) {
            super(location::toString, image);
        }

        private void setSampling(TextureContents contents) {
            FilterMode filter = contents.blur() ? FilterMode.LINEAR : FilterMode.NEAREST;
            SamplerCache cache = RenderSystem.getSamplerCache();
            sampler = contents.clamp() ? cache.getClampToEdge(filter) : cache.getRepeat(filter);
        }
    }
}
