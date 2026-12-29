package mod.webgpu.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import mod.webgpu.client.backend.WgpuBackend;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.GraphicsPreset;
import net.minecraft.client.InactivityFpsLimit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.PreferredGraphicsApi;
import net.minecraft.client.PrioritizeChunkUpdates;
import net.minecraft.client.TextureFilteringMethod;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.VideoSettingsScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/**
 * Sodium-inspired animated Video Settings screen with:
 * - "General" tab: standard Minecraft video settings (localized via Component.translatable)
 * - "WebGPU API" tab: empty placeholder tab shown only when WebGPU is the active graphics backend
 * - Shift+P: opens Minecraft's vanilla VideoSettingsScreen
 */
public final class WebGpuVideoSettingsScreen extends Screen {
    private static boolean bypassNextVanilla = false;

    public static boolean consumeVanillaBypass() {
        if (bypassNextVanilla) {
            bypassNextVanilla = false;
            return true;
        }
        return false;
    }

    private static final int ACCENT = 0xFF3FD38B;
    private static final int ACCENT_DIM = 0xFF288B5D;
    private static final int PANEL_BG = 0xDC0E1117;
    private static final int SIDEBAR_BG = 0xE6141922;
    private static final int CARD_BG = 0xD4161C26;
    private static final int CARD_HOVER_BG = 0xE61E2634;
    private static final int BORDER_SUBTLE = 0xFF263042;
    private static final int TEXT_PRIMARY = 0xFFF2F6FC;
    private static final int TEXT_SECONDARY = 0xFF9AA8BC;
    private static final int TEXT_MUTED = 0xFF6B788D;
    private static final int BUTTON_BG = 0xFF1D2430;
    private static final int BUTTON_HOVER_BG = 0xFF293446;

    private static final int TAB_GENERAL = 0;
    private static final int TAB_WEBGPU = 1;

    private static final int SIDEBAR_WIDTH = 148;
    private static final int HEADER_HEIGHT = 38;
    private static final int FOOTER_HEIGHT = 42;
    private static final int ROW_HEIGHT = 28;
    private static final int HEADER_ROW_HEIGHT = 22;
    private static final int ROW_GAP = 4;

    private final @Nullable Screen lastScreen;
    private final Options options;
    private final boolean webGpuActive;
    private final int tabCount;
    private final int oldMipmaps;
    private final int oldAnisotropyBit;
    private final TextureFilteringMethod oldTextureFiltering;

    private final List<OptionEntry> generalEntries = new ArrayList<>();
    private final List<OptionEntry> webGpuEntries = new ArrayList<>();
    private final Component[] tabNames = new Component[]{
        Component.translatable("webgpu.video.tab.general"),
        Component.translatable("webgpu.video.tab.webgpu")
    };
    private final Component[] tabDescs = new Component[]{
        Component.translatable("webgpu.video.tab.general.desc"),
        Component.translatable("webgpu.video.tab.webgpu.desc")
    };

    private int activeTab = TAB_GENERAL;
    private float tabIndicatorY = 0.0F;
    private float tabTransition = 1.0F;
    private int tabSlideDir = 1;
    private float openProgress = 0.0F;
    private float clockSeconds = 0.0F;
    private long lastFrameNanos = System.nanoTime();

    private final float[] tabHover = new float[2];
    private float undoHover = 0.0F;
    private float applyHover = 0.0F;
    private float doneHover = 0.0F;
    private float applyGlow = 0.0F;

    private double targetScroll = 0.0;
    private double smoothScroll = 0.0;
    private double maxScroll = 0.0;
    private boolean draggingScrollbar = false;
    private double scrollbarGrabOffset = 0.0;

    private @Nullable SliderEntry activeSlider = null;

    private int panelX, panelY, panelW, panelH;
    private int contentX, contentY, contentW, contentH;
    private int undoX, undoY, applyX, applyY, doneX, doneY, btnW, btnH;

    public WebGpuVideoSettingsScreen(final @Nullable Screen lastScreen, final Minecraft minecraft, final Options options) {
        super(Component.translatable("webgpu.video.title"));
        this.lastScreen = lastScreen;
        this.options = options;
        this.webGpuActive = WgpuBackend.isActive();
        this.tabCount = this.webGpuActive ? 2 : 1;
        this.oldMipmaps = options.mipmapLevels().get();
        this.oldAnisotropyBit = options.maxAnisotropyBit().get();
        this.oldTextureFiltering = options.textureFiltering().get();
        this.buildGeneralEntries();
        this.buildWebGpuEntries();
    }

    private void buildWebGpuEntries() {
        this.webGpuEntries.clear();
        this.webGpuEntries.add(new HeaderEntry(Component.translatable("webgpu.header.backend")));
        this.webGpuEntries.add(new SimpleCycleEntry<>(
            Component.translatable("webgpu.option.subBackend"),
            mod.webgpu.client.config.WebGpuConfig::getSubBackend,
            mod.webgpu.client.config.WebGpuConfig::setSubBackend,
            mod.webgpu.client.config.WebGpuConfig.SubBackend.values(),
            mod.webgpu.client.config.WebGpuConfig.SubBackend::caption
        ));
        this.webGpuEntries.add(new SimpleCycleEntry<>(
            Component.translatable("webgpu.option.presentMode"),
            mod.webgpu.client.config.WebGpuConfig::getPresentMode,
            mod.webgpu.client.config.WebGpuConfig::setPresentMode,
            mod.webgpu.client.config.WebGpuConfig.PresentModeSetting.values(),
            mod.webgpu.client.config.WebGpuConfig.PresentModeSetting::caption
        ));

        this.webGpuEntries.add(new HeaderEntry(Component.translatable("webgpu.header.performance")));
        this.webGpuEntries.add(new SimpleToggleEntry(
            Component.translatable("webgpu.option.bindGroupCache"),
            mod.webgpu.client.config.WebGpuConfig::isBindGroupCache,
            mod.webgpu.client.config.WebGpuConfig::setBindGroupCache
        ));
        this.webGpuEntries.add(new SimpleToggleEntry(
            Component.translatable("webgpu.option.multiDrawIndirect"),
            mod.webgpu.client.config.WebGpuConfig::isMultiDrawIndirect,
            mod.webgpu.client.config.WebGpuConfig::setMultiDrawIndirect
        ));
    }

    private void buildGeneralEntries() {
        this.generalEntries.clear();

        // Display
        this.generalEntries.add(new HeaderEntry(Component.translatable("options.video.display.header")));
        this.generalEntries.add(new IntSliderEntry(Component.translatable("options.framerateLimit"), options.framerateLimit(), 10, 260, 10,
            v -> v >= 260 ? tr("webgpu.video.value.unlimited") : tr("webgpu.video.value.fps", v)));
        this.generalEntries.add(new ToggleEntry(Component.translatable("options.vsync"), options.enableVsync()));
        this.generalEntries.add(new CycleEntry<>(Component.translatable("options.inactivityFpsLimit"), options.inactivityFpsLimit(),
            InactivityFpsLimit.values(), InactivityFpsLimit::caption));
        this.generalEntries.add(new IntSliderEntry(Component.translatable("options.guiScale"), options.guiScale(), 0, 4, 1,
            v -> v == 0 ? tr("webgpu.video.value.auto") : v + "x"));
        this.generalEntries.add(new ToggleEntry(Component.translatable("options.fullscreen"), options.fullscreen()));
        this.generalEntries.add(new ToggleEntry(Component.translatable("options.fullscreen.exclusive"), options.exclusiveFullscreen()));
        this.generalEntries.add(new DoubleSliderEntry(Component.translatable("options.gamma"), options.gamma(), 0.0, 1.0,
            v -> v <= 0.001 ? tr("webgpu.video.value.moody") : (v >= 0.999 ? tr("webgpu.video.value.bright") : Math.round(v * 100.0) + "%")));
        this.generalEntries.add(new CycleEntry<>(Component.translatable("options.graphicsApi"), options.preferredGraphicsBackend(),
            PreferredGraphicsApi.values(), PreferredGraphicsApi::caption));
        if (Util.getPlatform() == Util.OS.WINDOWS) {
            this.generalEntries.add(new ToggleEntry(Component.translatable("options.preferDXGIPresent.experimental"), options.preferDXGIPresent()));
        }

        // Quality
        this.generalEntries.add(new HeaderEntry(Component.translatable("options.video.quality.header")));
        this.generalEntries.add(new CycleEntry<>(Component.translatable("options.graphics.preset"), options.graphicsPreset(),
            GraphicsPreset.values(), v -> Component.literal(prettyEnum(v.name()))));
        this.generalEntries.add(new IntSliderEntry(Component.translatable("options.renderDistance"), options.renderDistance(), 2, 32, 1,
            v -> tr("webgpu.video.value.chunks", v)));
        this.generalEntries.add(new IntSliderEntry(Component.translatable("options.simulationDistance"), options.simulationDistance(), 5, 32, 1,
            v -> tr("webgpu.video.value.chunks", v)));
        this.generalEntries.add(new IntSliderEntry(Component.translatable("options.biomeBlendRadius"), options.biomeBlendRadius(), 0, 7, 1,
            v -> {
                int size = v * 2 + 1;
                return v == 0 ? tr("webgpu.video.value.off") : size + "x" + size;
            }));
        this.generalEntries.add(new CycleEntry<>(Component.translatable("options.prioritizeChunkUpdates"), options.prioritizeChunkUpdates(),
            PrioritizeChunkUpdates.values(), PrioritizeChunkUpdates::caption));
        this.generalEntries.add(new ToggleEntry(Component.translatable("options.ao"), options.ambientOcclusion()));
        this.generalEntries.add(new CycleEntry<>(Component.translatable("options.renderClouds"), options.cloudStatus(),
            CloudStatus.values(), CloudStatus::caption));
        this.generalEntries.add(new IntSliderEntry(Component.translatable("options.renderCloudsDistance"), options.cloudRange(), 2, 128, 2,
            v -> tr("webgpu.video.value.chunks", v)));
        this.generalEntries.add(new CycleEntry<>(Component.translatable("options.particles"), options.particles(),
            ParticleStatus.values(), ParticleStatus::caption));
        this.generalEntries.add(new IntSliderEntry(Component.translatable("options.mipmapLevels"), options.mipmapLevels(), 0, 4, 1,
            v -> v == 0 ? tr("webgpu.video.value.off") : String.valueOf(v)));
        this.generalEntries.add(new ToggleEntry(Component.translatable("options.entityShadows"), options.entityShadows()));
        this.generalEntries.add(new DoubleSliderEntry(Component.translatable("options.entityDistanceScaling"), options.entityDistanceScaling(), 0.5, 5.0,
            v -> Math.round(v * 100.0) + "%"));
        this.generalEntries.add(new IntSliderEntry(Component.translatable("options.menuBackgroundBlurriness"), options.menuBackgroundBlurriness(), 0, 10, 1,
            v -> v == 0 ? tr("webgpu.video.value.off") : String.valueOf(v)));
        this.generalEntries.add(new ToggleEntry(Component.translatable("options.cutoutLeaves"), options.cutoutLeaves()));
        this.generalEntries.add(new IntSliderEntry(Component.translatable("options.weatherRadius"), options.weatherRadius(), 3, 10, 1,
            v -> tr("webgpu.video.value.chunks", v)));
        this.generalEntries.add(new CycleEntry<>(Component.translatable("options.textureFiltering"), options.textureFiltering(),
            TextureFilteringMethod.values(), TextureFilteringMethod::caption));
        this.generalEntries.add(new IntSliderEntry(Component.translatable("options.maxAnisotropy"), options.maxAnisotropyBit(), 0, 4, 1,
            v -> v == 0 ? "1x" : (1 << v) + "x"));
        this.generalEntries.add(new ToggleEntry(Component.translatable("options.improvedFog"), options.improvedFog()));
        this.generalEntries.add(new ToggleEntry(Component.translatable("options.improvedTransparency"), options.improvedTransparency()));

        // Preferences
        this.generalEntries.add(new HeaderEntry(Component.translatable("options.video.preferences.header")));
        this.generalEntries.add(new ToggleEntry(Component.translatable("options.autosaveIndicator"), options.showAutosaveIndicator()));
        this.generalEntries.add(new ToggleEntry(Component.translatable("options.vignette"), options.vignette()));
        this.generalEntries.add(new CycleEntry<>(Component.translatable("options.attackIndicator"), options.attackIndicator(),
            AttackIndicatorStatus.values(), AttackIndicatorStatus::caption));
        this.generalEntries.add(new DoubleSliderEntry(Component.translatable("options.chunkSectionFadeInTime"), options.chunkSectionFadeInTime(), 0.0, 2.0,
            v -> String.format("%.2fs", v)));
    }

    private static String tr(final String key, final Object... args) {
        return args.length == 0 ? Component.translatable(key).getString() : Component.translatable(key, args).getString();
    }

    private static String prettyEnum(final String raw) {
        String lower = raw.toLowerCase(Locale.ROOT).replace('_', ' ');
        if (lower.isEmpty()) {
            return raw;
        }
        return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }

    @Override
    protected void init() {
        this.lastFrameNanos = System.nanoTime();
        this.recalculateLayout();
    }

    private void recalculateLayout() {
        this.panelW = Math.min(this.width - 24, 720);
        this.panelH = Math.min(this.height - 24, 420);
        this.panelX = (this.width - this.panelW) / 2;
        this.panelY = (this.height - this.panelH) / 2;

        this.contentX = this.panelX + SIDEBAR_WIDTH + 14;
        this.contentY = this.panelY + HEADER_HEIGHT + 10;
        this.contentW = this.panelW - SIDEBAR_WIDTH - 28;
        this.contentH = this.panelH - HEADER_HEIGHT - FOOTER_HEIGHT - 16;

        this.btnW = 84;
        this.btnH = 24;
        int btnY = this.panelY + this.panelH - FOOTER_HEIGHT + (FOOTER_HEIGHT - this.btnH) / 2;
        this.doneX = this.panelX + this.panelW - 14 - this.btnW;
        this.doneY = btnY;
        this.applyX = this.doneX - 8 - this.btnW;
        this.applyY = btnY;
        this.undoX = this.applyX - 8 - this.btnW;
        this.undoY = btnY;

        this.updateMaxScroll();
    }

    private List<OptionEntry> currentEntries() {
        return (this.activeTab == TAB_WEBGPU && this.webGpuActive) ? this.webGpuEntries : this.generalEntries;
    }

    private void updateMaxScroll() {
        int totalH = 0;
        for (OptionEntry entry : this.currentEntries()) {
            totalH += entry.height() + ROW_GAP;
        }
        this.maxScroll = Math.max(0.0, totalH - this.contentH + 6);
        this.targetScroll = Math.clamp(this.targetScroll, 0.0, this.maxScroll);
        this.smoothScroll = Math.clamp(this.smoothScroll, 0.0, this.maxScroll);
    }

    private boolean hasPendingChanges() {
        for (OptionEntry entry : this.generalEntries) {
            if (entry.isModified()) {
                return true;
            }
        }
        for (OptionEntry entry : this.webGpuEntries) {
            if (entry.isModified()) {
                return true;
            }
        }
        return false;
    }

    private void applyChanges() {
        boolean anyGeneral = false;
        for (OptionEntry entry : this.generalEntries) {
            if (entry.isModified()) {
                entry.apply();
                anyGeneral = true;
            }
        }
        boolean anyWebGpu = false;
        for (OptionEntry entry : this.webGpuEntries) {
            if (entry.isModified()) {
                entry.apply();
                anyWebGpu = true;
            }
        }
        if (anyGeneral) {
            this.minecraft.getWindow().changeFullscreenVideoMode();
            if (this.options.mipmapLevels().get() != this.oldMipmaps
                || this.options.maxAnisotropyBit().get() != this.oldAnisotropyBit
                || this.options.textureFiltering().get() != this.oldTextureFiltering) {
                this.minecraft.updateMaxMipLevel(this.options.mipmapLevels().get());
                this.minecraft.delayTextureReload();
            }
            this.options.save();
        }
        if (anyWebGpu) {
            mod.webgpu.client.config.WebGpuConfig.save();
        }
    }

    private void undoChanges() {
        for (OptionEntry entry : this.generalEntries) {
            entry.resetFromOption();
        }
        for (OptionEntry entry : this.webGpuEntries) {
            entry.resetFromOption();
        }
    }

    private void switchTab(final int newTab) {
        if (newTab != this.activeTab && newTab >= 0 && newTab < this.tabCount) {
            this.tabSlideDir = newTab > this.activeTab ? 1 : -1;
            this.activeTab = newTab;
            this.tabTransition = 0.0F;
            this.activeSlider = null;
            this.draggingScrollbar = false;
            this.targetScroll = 0.0;
            this.smoothScroll = 0.0;
            this.updateMaxScroll();
        }
    }

    private void openVanillaVideoSettings() {
        bypassNextVanilla = true;
        this.minecraft.gui.setScreen(new VideoSettingsScreen(this.lastScreen, this.minecraft, this.options));
    }

    @Override
    public void onClose() {
        this.minecraft.gui.setScreen(this.lastScreen);
    }

    @Override
    public boolean isPauseScreen() {
        return true;
    }

    @Override
    public void extractRenderState(final GuiGraphicsExtractor g) {
        long now = System.nanoTime();
        float dt = Math.min(0.05F, Math.max(0.001F, (now - this.lastFrameNanos) / 1_000_000_000.0F));
        this.lastFrameNanos = now;
        this.clockSeconds += dt;

        // Smooth animation updates
        this.openProgress = Math.min(1.0F, this.openProgress + dt * 4.2F);
        float openEase = easeOutCubic(this.openProgress);

        this.tabTransition = Math.min(1.0F, this.tabTransition + dt * 5.2F);
        float tabEase = easeOutCubic(this.tabTransition);

        float targetIndicatorY = this.tabY(this.activeTab);
        if (this.tabIndicatorY == 0.0F) {
            this.tabIndicatorY = targetIndicatorY;
        } else {
            this.tabIndicatorY = lerpExp(this.tabIndicatorY, targetIndicatorY, 16.0F, dt);
        }

        this.smoothScroll = lerpExp((float) this.smoothScroll, (float) this.targetScroll, 14.0F, dt);

        int mx = g.mouseX();
        int my = g.mouseY();

        // Update hover states
        for (int i = 0; i < this.tabCount; i++) {
            boolean hovered = this.isInsideTab(mx, my, i);
            this.tabHover[i] = lerpExp(this.tabHover[i], hovered ? 1.0F : 0.0F, 14.0F, dt);
        }

        boolean pending = this.hasPendingChanges();
        this.applyGlow = lerpExp(this.applyGlow, pending ? 1.0F : 0.0F, 10.0F, dt);
        this.undoHover = lerpExp(this.undoHover, pending && inside(mx, my, this.undoX, this.undoY, this.btnW, this.btnH) ? 1.0F : 0.0F, 16.0F, dt);
        this.applyHover = lerpExp(this.applyHover, pending && inside(mx, my, this.applyX, this.applyY, this.btnW, this.btnH) ? 1.0F : 0.0F, 16.0F, dt);
        this.doneHover = lerpExp(this.doneHover, inside(mx, my, this.doneX, this.doneY, this.btnW, this.btnH) ? 1.0F : 0.0F, 16.0F, dt);

        // Dark backdrop fade (do NOT call extractBlurredBackground here; Screen.extractBackground already blurred this frame)
        int backdropAlpha = (int) (0xA8 * openEase);
        g.fillGradient(0, 0, this.width, this.height, withAlpha(0x06090F, backdropAlpha), withAlpha(0x0C121D, Math.min(220, backdropAlpha + 24)));

        // Subtle panel entrance slide
        int slideY = Math.round((1.0F - openEase) * 18.0F);
        int px = this.panelX;
        int py = this.panelY + slideY;

        // Outer soft shadow & panel frame
        g.fill(px - 3, py - 3, px + this.panelW + 3, py + this.panelH + 3, withAlpha(0x000000, (int) (0x55 * openEase)));
        g.fill(px, py, px + this.panelW, py + this.panelH, multiplyAlpha(PANEL_BG, openEase));
        g.outline(px, py, this.panelW, this.panelH, multiplyAlpha(BORDER_SUBTLE, openEase));

        // Sidebar background
        g.fill(px, py, px + SIDEBAR_WIDTH, py + this.panelH, multiplyAlpha(SIDEBAR_BG, openEase));
        g.fill(px + SIDEBAR_WIDTH, py, px + SIDEBAR_WIDTH + 1, py + this.panelH, multiplyAlpha(BORDER_SUBTLE, openEase));

        // Top accent gradient strip
        float pulse = 0.5F + 0.5F * Mth.sin(this.clockSeconds * 2.2F);
        int stripColor = lerpColor(ACCENT_DIM, ACCENT, 0.35F + 0.65F * pulse);
        g.fillGradient(px, py, px + this.panelW, py + 2, multiplyAlpha(stripColor, openEase), multiplyAlpha(ACCENT_DIM, openEase * 0.5F));

        // Header bar
        int headerBottom = py + HEADER_HEIGHT;
        g.fill(px + SIDEBAR_WIDTH + 1, headerBottom, px + this.panelW, headerBottom + 1, multiplyAlpha(BORDER_SUBTLE, openEase));

        // Sidebar brand title
        g.text(this.font, "WebGPU", px + 16, py + 11, multiplyAlpha(ACCENT, openEase), true);
        g.text(this.font, "Video", px + 16 + this.font.width("WebGPU "), py + 11, multiplyAlpha(TEXT_PRIMARY, openEase), true);
        g.text(this.font, "26.4.1", px + 16, py + 23, multiplyAlpha(TEXT_MUTED, openEase), false);

        // Header active tab title & description
        int titleSlide = Math.round((1.0F - tabEase) * 10.0F * this.tabSlideDir);
        g.text(this.font, this.tabNames[this.activeTab].getString(), this.contentX + titleSlide, py + 10,
            multiplyAlpha(TEXT_PRIMARY, openEase * tabEase), true);
        g.text(this.font, this.tabDescs[this.activeTab].getString(), this.contentX + titleSlide, py + 22,
            multiplyAlpha(TEXT_MUTED, openEase * tabEase), false);

        // Sidebar Tabs
        int indicatorY = Math.round(this.tabIndicatorY) + slideY;
        g.fill(px + 6, indicatorY, px + SIDEBAR_WIDTH - 6, indicatorY + 34, multiplyAlpha(0xFF1D2C2B, openEase));
        g.outline(px + 6, indicatorY, SIDEBAR_WIDTH - 12, 34, multiplyAlpha(lerpColor(ACCENT_DIM, ACCENT, 0.5F + 0.5F * pulse), openEase * 0.7F));
        g.fill(px + 6, indicatorY + 5, px + 9, indicatorY + 29, multiplyAlpha(ACCENT, openEase));

        for (int i = 0; i < this.tabCount; i++) {
            int ty = this.tabY(i) + slideY;
            boolean active = i == this.activeTab;
            float hov = this.tabHover[i];
            if (!active && hov > 0.01F) {
                g.fill(px + 6, ty, px + SIDEBAR_WIDTH - 6, ty + 34, withAlpha(0x1E2634, (int) (0xAA * hov * openEase)));
            }
            int labelColor = active ? ACCENT : lerpColor(TEXT_SECONDARY, TEXT_PRIMARY, hov);
            int subColor = active ? TEXT_SECONDARY : TEXT_MUTED;
            g.text(this.font, this.tabNames[i].getString(), px + 18, ty + 8, multiplyAlpha(labelColor, openEase), active);
            String hint = tr("webgpu.video.tab.optionsCount", this.countOptionRows(i == TAB_GENERAL ? this.generalEntries : this.webGpuEntries));
            g.text(this.font, hint, px + 18, ty + 20, multiplyAlpha(subColor, openEase), false);
        }

        // Sidebar status pill at bottom
        int statusY = py + this.panelH - 36;
        g.fill(px + 10, statusY, px + SIDEBAR_WIDTH - 10, statusY + 24, multiplyAlpha(0xFF111821, openEase));
        g.outline(px + 10, statusY, SIDEBAR_WIDTH - 20, 24, multiplyAlpha(0xFF213142, openEase));
        int dotColor = this.webGpuActive
            ? lerpColor(0xFF2AA36C, 0xFF5CF2AD, pulse)
            : lerpColor(0xFFB5803B, 0xFFE3A857, pulse);
        g.fill(px + 18, statusY + 9, px + 24, statusY + 15, multiplyAlpha(dotColor, openEase));
        g.text(this.font,
            tr(this.webGpuActive ? "webgpu.video.status.active" : "webgpu.video.status.inactive"),
            px + 29, statusY + 8, multiplyAlpha(TEXT_SECONDARY, openEase), false);

        // Content area (scissored)
        int cy = this.contentY + slideY;
        int contentSlideX = Math.round((1.0F - tabEase) * 20.0F * this.tabSlideDir);
        g.enableScissor(this.contentX - 2, cy - 2, this.contentX + this.contentW + 10, cy + this.contentH + 2);

        this.renderGeneralTab(g, this.contentX + contentSlideX, cy, this.contentW, this.contentH, mx, my, dt, openEase * tabEase);

        g.disableScissor();

        // Footer bar
        int footerTop = py + this.panelH - FOOTER_HEIGHT;
        g.fill(px + SIDEBAR_WIDTH + 1, footerTop, px + this.panelW, footerTop + 1, multiplyAlpha(BORDER_SUBTLE, openEase));

        if (pending) {
            float warnPulse = 0.65F + 0.35F * Mth.sin(this.clockSeconds * 4.0F);
            g.text(this.font, tr("webgpu.video.footer.unsaved"), this.contentX, footerTop + 17,
                multiplyAlpha(lerpColor(0xFFD6A84E, 0xFFFFD166, warnPulse), openEase), false);
        } else {
            g.text(this.font, tr("webgpu.video.footer.hint"), this.contentX, footerTop + 17, multiplyAlpha(TEXT_MUTED, openEase), false);
        }

        // Action buttons
        this.renderActionButton(g, this.undoX, this.undoY + slideY, this.btnW, this.btnH,
            tr("webgpu.video.button.undo"), pending, this.undoHover, 0.0F, false, openEase);
        this.renderActionButton(g, this.applyX, this.applyY + slideY, this.btnW, this.btnH,
            tr("webgpu.video.button.apply"), pending, this.applyHover, this.applyGlow * (0.65F + 0.35F * pulse), true, openEase);
        this.renderActionButton(g, this.doneX, this.doneY + slideY, this.btnW, this.btnH,
            tr("webgpu.video.button.done"), true, this.doneHover, 0.0F, false, openEase);
    }

    private void renderGeneralTab(
        final GuiGraphicsExtractor g,
        final int x,
        final int y,
        final int w,
        final int h,
        final int mx,
        final int my,
        final float dt,
        final float alpha
    ) {
        int rowW = w - 10;
        int curY = y - (int) Math.round(this.smoothScroll);
        int idx = 0;

        for (OptionEntry entry : this.currentEntries()) {
            int rh = entry.height();
            float stagger = Math.clamp((this.tabTransition * 1.45F) - (idx * 0.025F), 0.0F, 1.0F);
            float rowEase = easeOutCubic(stagger);
            int rowSlideY = Math.round((1.0F - rowEase) * 8.0F);
            float rowAlpha = alpha * rowEase;

            if (curY + rh >= y - 8 && curY <= y + h + 8) {
                boolean hovered = my >= y && my <= y + h && inside(mx, my, x, curY, rowW, rh);
                entry.updateAnimation(hovered, dt);
                entry.render(g, this.font, x, curY + rowSlideY, rowW, rh, mx, my, rowAlpha);
            }

            curY += rh + ROW_GAP;
            idx++;
        }

        // Animated scrollbar
        if (this.maxScroll > 1.0) {
            int sbX = x + w - 4;
            int sbW = 4;
            g.fill(sbX, y, sbX + sbW, y + h, multiplyAlpha(0x5518202C, alpha));
            float ratio = (float) (h / (h + this.maxScroll));
            int thumbH = Math.max(24, Math.round(h * ratio));
            int thumbY = y + Math.round((float) (this.smoothScroll / this.maxScroll) * (h - thumbH));
            boolean sbHot = this.draggingScrollbar || inside(mx, my, sbX - 4, thumbY, sbW + 8, thumbH);
            int thumbColor = sbHot ? ACCENT : 0xFF3E4C63;
            g.fill(sbX, thumbY, sbX + sbW, thumbY + thumbH, multiplyAlpha(thumbColor, alpha));
        }
    }

    private void renderWebGpuEmptyTab(
        final GuiGraphicsExtractor g,
        final int x,
        final int y,
        final int w,
        final int h,
        final float alpha,
        final float pulse
    ) {
        int cardW = Math.min(w - 24, 380);
        int cardH = 128;
        int cx = x + (w - cardW) / 2;
        int cy = y + (h - cardH) / 2 + Math.round(Mth.sin(this.clockSeconds * 1.8F) * 2.5F);

        int borderColor = lerpColor(0xFF263448, ACCENT_DIM, 0.25F + 0.55F * pulse);
        g.fill(cx, cy, cx + cardW, cy + cardH, multiplyAlpha(CARD_BG, alpha));
        g.outline(cx, cy, cardW, cardH, multiplyAlpha(borderColor, alpha));

        int barW = Math.round(64 + 28 * pulse);
        int barX = cx + (cardW - barW) / 2;
        g.fill(barX, cy + 1, barX + barW, cy + 3, multiplyAlpha(ACCENT, alpha));

        int midX = cx + cardW / 2;
        int badgeY = cy + 28;
        g.fill(midX - 10, badgeY - 10, midX + 10, badgeY + 10, multiplyAlpha(0xFF1A2A27, alpha));
        g.outline(midX - 10, badgeY - 10, 20, 20, multiplyAlpha(lerpColor(ACCENT_DIM, ACCENT, pulse), alpha));
        g.fill(midX - 3, badgeY - 3, midX + 3, badgeY + 3, multiplyAlpha(ACCENT, alpha));

        g.centeredText(this.font, tr("webgpu.video.empty.title"), midX, cy + 54, multiplyAlpha(TEXT_PRIMARY, alpha));
        g.centeredText(this.font, tr("webgpu.video.empty.line1"), midX, cy + 72, multiplyAlpha(TEXT_SECONDARY, alpha));
        g.centeredText(this.font, tr("webgpu.video.empty.line2"), midX, cy + 88, multiplyAlpha(TEXT_MUTED, alpha));
    }

    private void renderActionButton(
        final GuiGraphicsExtractor g,
        final int x,
        final int y,
        final int w,
        final int h,
        final String label,
        final boolean enabled,
        final float hover,
        final float glow,
        final boolean primary,
        final float alpha
    ) {
        int bg = enabled ? lerpColor(BUTTON_BG, BUTTON_HOVER_BG, hover) : 0xFF131820;
        if (primary && glow > 0.01F) {
            bg = lerpColor(bg, 0xFF1D4D38, glow);
        }
        int border = enabled
            ? (primary && glow > 0.01F ? lerpColor(BORDER_SUBTLE, ACCENT, glow) : lerpColor(BORDER_SUBTLE, ACCENT_DIM, hover))
            : 0xFF1D2430;
        int textColor = enabled ? lerpColor(TEXT_SECONDARY, TEXT_PRIMARY, Math.max(hover, glow)) : TEXT_MUTED;

        g.fill(x, y, x + w, y + h, multiplyAlpha(bg, alpha));
        g.outline(x, y, w, h, multiplyAlpha(border, alpha));
        if (primary && glow > 0.05F) {
            g.fill(x + 2, y + h - 2, x + w - 2, y + h - 1, multiplyAlpha(ACCENT, alpha * glow));
        }
        g.centeredText(this.font, label, x + w / 2, y + (h - 8) / 2, multiplyAlpha(textColor, alpha));
    }

    private int tabY(final int index) {
        return this.panelY + HEADER_HEIGHT + 14 + index * 40;
    }

    private boolean isInsideTab(final int mx, final int my, final int index) {
        return inside(mx, my, this.panelX + 6, this.tabY(index), SIDEBAR_WIDTH - 12, 34);
    }

    private int countOptionRows(final List<OptionEntry> entries) {
        int count = 0;
        for (OptionEntry entry : entries) {
            if (!(entry instanceof HeaderEntry)) {
                count++;
            }
        }
        return count;
    }

    @Override
    public boolean mouseClicked(final MouseButtonEvent event, final boolean doubleClick) {
        if (!event.isLeftMouse()) {
            return super.mouseClicked(event, doubleClick);
        }
        int mx = (int) event.x();
        int my = (int) event.y();

        for (int i = 0; i < this.tabCount; i++) {
            if (this.isInsideTab(mx, my, i)) {
                this.switchTab(i);
                return true;
            }
        }

        if (inside(mx, my, this.doneX, this.doneY, this.btnW, this.btnH)) {
            this.onClose();
            return true;
        }
        if (this.hasPendingChanges()) {
            if (inside(mx, my, this.applyX, this.applyY, this.btnW, this.btnH)) {
                this.applyChanges();
                return true;
            }
            if (inside(mx, my, this.undoX, this.undoY, this.btnW, this.btnH)) {
                this.undoChanges();
                return true;
            }
        }

        if (this.maxScroll > 1.0) {
            int sbX = this.contentX + this.contentW - 6;
            if (inside(mx, my, sbX, this.contentY, 10, this.contentH)) {
                this.draggingScrollbar = true;
                float ratio = (float) (this.contentH / (this.contentH + this.maxScroll));
                int thumbH = Math.max(24, Math.round(this.contentH * ratio));
                int thumbY = this.contentY + Math.round((float) (this.smoothScroll / this.maxScroll) * (this.contentH - thumbH));
                this.scrollbarGrabOffset = my >= thumbY && my <= thumbY + thumbH ? my - thumbY : thumbH / 2.0;
                this.updateScrollFromMouse(my, thumbH);
                return true;
            }
        }

        if (inside(mx, my, this.contentX, this.contentY, this.contentW - 10, this.contentH)) {
            int rowW = this.contentW - 10;
            int curY = this.contentY - (int) Math.round(this.smoothScroll);
            for (OptionEntry entry : this.currentEntries()) {
                int rh = entry.height();
                if (inside(mx, my, this.contentX, curY, rowW, rh)) {
                    if (entry.onClick(mx, my, this.contentX, curY, rowW, rh)) {
                        if (entry instanceof SliderEntry slider) {
                            this.activeSlider = slider;
                        }
                        return true;
                    }
                }
                curY += rh + ROW_GAP;
            }
        }

        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(final MouseButtonEvent event, final double dx, final double dy) {
        if (this.draggingScrollbar && this.maxScroll > 1.0) {
            float ratio = (float) (this.contentH / (this.contentH + this.maxScroll));
            int thumbH = Math.max(24, Math.round(this.contentH * ratio));
            this.updateScrollFromMouse((int) event.y(), thumbH);
            return true;
        }
        if (this.activeSlider != null) {
            int rowW = this.contentW - 10;
            this.activeSlider.onDrag((int) event.x(), this.contentX, rowW);
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(final MouseButtonEvent event) {
        this.draggingScrollbar = false;
        this.activeSlider = null;
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(final double x, final double y, final double scrollX, final double scrollY) {
        if (this.maxScroll > 0.0) {
            this.targetScroll = Math.clamp(this.targetScroll - scrollY * 32.0, 0.0, this.maxScroll);
            return true;
        }
        return super.mouseScrolled(x, y, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(final KeyEvent event) {
        if (event.hasShiftDown() && event.key() == InputConstants.KEY_P) {
            this.openVanillaVideoSettings();
            return true;
        }
        if (event.isEscape()) {
            this.onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    private void updateScrollFromMouse(final int my, final int thumbH) {
        int travel = Math.max(1, this.contentH - thumbH);
        double pct = Math.clamp((my - this.contentY - this.scrollbarGrabOffset) / (double) travel, 0.0, 1.0);
        this.targetScroll = pct * this.maxScroll;
    }

    private static boolean inside(final int mx, final int my, final int x, final int y, final int w, final int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private static float easeOutCubic(final float t) {
        float inv = 1.0F - Math.clamp(t, 0.0F, 1.0F);
        return 1.0F - inv * inv * inv;
    }

    private static float lerpExp(final float current, final float target, final float speed, final float dt) {
        return current + (target - current) * (1.0F - (float) Math.exp(-speed * dt));
    }

    private static int withAlpha(final int rgb, final int alpha) {
        return (Math.clamp(alpha, 0, 255) << 24) | (rgb & 0x00FFFFFF);
    }

    private static int multiplyAlpha(final int argb, final float factor) {
        int a = (argb >>> 24) & 0xFF;
        return (Math.clamp(Math.round(a * factor), 0, 255) << 24) | (argb & 0x00FFFFFF);
    }

    private static int lerpColor(final int c1, final int c2, final float t) {
        float k = Math.clamp(t, 0.0F, 1.0F);
        int a = Math.round(((c1 >>> 24) & 0xFF) + (((c2 >>> 24) & 0xFF) - ((c1 >>> 24) & 0xFF)) * k);
        int r = Math.round(((c1 >>> 16) & 0xFF) + (((c2 >>> 16) & 0xFF) - ((c1 >>> 16) & 0xFF)) * k);
        int g = Math.round(((c1 >>> 8) & 0xFF) + (((c2 >>> 8) & 0xFF) - ((c1 >>> 8) & 0xFF)) * k);
        int b = Math.round((c1 & 0xFF) + ((c2 & 0xFF) - (c1 & 0xFF)) * k);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    // ---- Row Entry Types ----

    private abstract static class OptionEntry {
        protected float hoverAnim = 0.0F;

        abstract int height();

        abstract boolean isModified();

        abstract void apply();

        abstract void resetFromOption();

        void updateAnimation(final boolean hovered, final float dt) {
            this.hoverAnim = lerpExp(this.hoverAnim, hovered ? 1.0F : 0.0F, 16.0F, dt);
        }

        boolean onClick(final int mx, final int my, final int x, final int y, final int w, final int h) {
            return false;
        }

        abstract void render(
            final GuiGraphicsExtractor g,
            final Font font,
            final int x,
            final int y,
            final int w,
            final int h,
            final int mx,
            final int my,
            final float alpha
        );

        protected void drawRowBase(
            final GuiGraphicsExtractor g,
            final int x,
            final int y,
            final int w,
            final int h,
            final boolean modified,
            final float alpha
        ) {
            int bg = lerpColor(CARD_BG, CARD_HOVER_BG, this.hoverAnim);
            int border = modified ? lerpColor(ACCENT_DIM, ACCENT, 0.5F + 0.5F * this.hoverAnim) : lerpColor(0xFF1F2735, 0xFF334258, this.hoverAnim);
            g.fill(x, y, x + w, y + h, multiplyAlpha(bg, alpha));
            g.outline(x, y, w, h, multiplyAlpha(border, alpha));
            if (modified) {
                g.fill(x + 1, y + 4, x + 3, y + h - 4, multiplyAlpha(ACCENT, alpha));
            }
        }
    }

    private static final class HeaderEntry extends OptionEntry {
        private final Component label;

        HeaderEntry(final Component label) {
            this.label = label;
        }

        @Override
        int height() {
            return HEADER_ROW_HEIGHT;
        }

        @Override
        boolean isModified() {
            return false;
        }

        @Override
        void apply() {
        }

        @Override
        void resetFromOption() {
        }

        @Override
        void render(
            final GuiGraphicsExtractor g,
            final Font font,
            final int x,
            final int y,
            final int w,
            final int h,
            final int mx,
            final int my,
            final float alpha
        ) {
            String text = this.label.getString();
            g.text(font, text, x + 2, y + 9, multiplyAlpha(ACCENT, alpha), true);
            int lineX = x + font.width(text) + 10;
            if (lineX < x + w) {
                g.fill(lineX, y + 13, x + w, y + 14, multiplyAlpha(BORDER_SUBTLE, alpha));
            }
        }
    }

    private static final class ToggleEntry extends OptionEntry {
        private final Component name;
        private final OptionInstance<Boolean> option;
        private boolean pendingValue;
        private float knobAnim;

        ToggleEntry(final Component name, final OptionInstance<Boolean> option) {
            this.name = name;
            this.option = option;
            this.pendingValue = option.get();
            this.knobAnim = this.pendingValue ? 1.0F : 0.0F;
        }

        @Override
        int height() {
            return ROW_HEIGHT;
        }

        @Override
        boolean isModified() {
            return this.pendingValue != this.option.get();
        }

        @Override
        void apply() {
            this.option.set(this.pendingValue);
        }

        @Override
        void resetFromOption() {
            this.pendingValue = this.option.get();
        }

        @Override
        void updateAnimation(final boolean hovered, final float dt) {
            super.updateAnimation(hovered, dt);
            this.knobAnim = lerpExp(this.knobAnim, this.pendingValue ? 1.0F : 0.0F, 18.0F, dt);
        }

        @Override
        boolean onClick(final int mx, final int my, final int x, final int y, final int w, final int h) {
            this.pendingValue = !this.pendingValue;
            return true;
        }

        @Override
        void render(
            final GuiGraphicsExtractor g,
            final Font font,
            final int x,
            final int y,
            final int w,
            final int h,
            final int mx,
            final int my,
            final float alpha
        ) {
            this.drawRowBase(g, x, y, w, h, this.isModified(), alpha);
            int labelColor = lerpColor(TEXT_PRIMARY, 0xFFFFFFFF, this.hoverAnim);
            g.text(font, this.name.getString(), x + 10, y + (h - 8) / 2, multiplyAlpha(labelColor, alpha), true);

            String state = tr(this.pendingValue ? "webgpu.video.value.on" : "webgpu.video.value.off");
            int stateColor = this.pendingValue ? ACCENT : TEXT_MUTED;
            int pillW = 36;
            int pillH = 14;
            int pillX = x + w - pillW - 10;
            int pillY = y + (h - pillH) / 2;
            g.text(font, state, pillX - font.width(state) - 8, y + (h - 8) / 2, multiplyAlpha(stateColor, alpha), false);

            int trackColor = lerpColor(0xFF283140, 0xFF1F6E4A, this.knobAnim);
            int borderColor = lerpColor(0xFF3A4659, ACCENT, this.knobAnim);
            g.fill(pillX, pillY, pillX + pillW, pillY + pillH, multiplyAlpha(trackColor, alpha));
            g.outline(pillX, pillY, pillW, pillH, multiplyAlpha(borderColor, alpha));

            int knobSize = 10;
            int knobX = pillX + 2 + Math.round(this.knobAnim * (pillW - knobSize - 4));
            int knobY = pillY + 2;
            g.fill(knobX, knobY, knobX + knobSize, knobY + knobSize, multiplyAlpha(TEXT_PRIMARY, alpha));
        }
    }

    private abstract static class SliderEntry extends OptionEntry {
        protected final Component name;
        protected float visualPct = 0.0F;

        SliderEntry(final Component name) {
            this.name = name;
        }

        abstract double normalizedValue();

        abstract void setNormalizedValue(double pct);

        abstract String formattedValue();

        @Override
        int height() {
            return ROW_HEIGHT;
        }

        @Override
        void updateAnimation(final boolean hovered, final float dt) {
            super.updateAnimation(hovered, dt);
            this.visualPct = lerpExp(this.visualPct, (float) this.normalizedValue(), 20.0F, dt);
        }

        @Override
        boolean onClick(final int mx, final int my, final int x, final int y, final int w, final int h) {
            this.onDrag(mx, x, w);
            return true;
        }

        void onDrag(final int mx, final int x, final int w) {
            int trackW = 136;
            int trackX = x + w - trackW - 10;
            double pct = Math.clamp((mx - trackX) / (double) trackW, 0.0, 1.0);
            this.setNormalizedValue(pct);
        }

        @Override
        void render(
            final GuiGraphicsExtractor g,
            final Font font,
            final int x,
            final int y,
            final int w,
            final int h,
            final int mx,
            final int my,
            final float alpha
        ) {
            this.drawRowBase(g, x, y, w, h, this.isModified(), alpha);
            int labelColor = lerpColor(TEXT_PRIMARY, 0xFFFFFFFF, this.hoverAnim);
            g.text(font, this.name.getString(), x + 10, y + (h - 8) / 2, multiplyAlpha(labelColor, alpha), true);

            int trackW = 136;
            int trackH = 6;
            int trackX = x + w - trackW - 10;
            int trackY = y + (h - trackH) / 2;

            String val = this.formattedValue();
            g.text(font, val, trackX - font.width(val) - 10, y + (h - 8) / 2,
                multiplyAlpha(this.isModified() ? ACCENT : TEXT_SECONDARY, alpha), false);

            g.fill(trackX, trackY, trackX + trackW, trackY + trackH, multiplyAlpha(0xFF252E3D, alpha));
            int fillW = Math.round(trackW * Math.clamp(this.visualPct, 0.0F, 1.0F));
            if (fillW > 0) {
                g.fill(trackX, trackY, trackX + fillW, trackY + trackH, multiplyAlpha(lerpColor(ACCENT_DIM, ACCENT, 0.65F + 0.35F * this.hoverAnim), alpha));
            }
            g.outline(trackX, trackY, trackW, trackH, multiplyAlpha(lerpColor(0xFF344054, ACCENT_DIM, this.hoverAnim), alpha));

            int thumbW = 6;
            int thumbH = 12 + Math.round(this.hoverAnim * 2.0F);
            int thumbX = trackX + Math.clamp(fillW - thumbW / 2, 0, trackW - thumbW);
            int thumbY = y + (h - thumbH) / 2;
            g.fill(thumbX, thumbY, thumbX + thumbW, thumbY + thumbH, multiplyAlpha(TEXT_PRIMARY, alpha));
            g.outline(thumbX, thumbY, thumbW, thumbH, multiplyAlpha(ACCENT, alpha));
        }
    }

    private static final class IntSliderEntry extends SliderEntry {
        private final OptionInstance<Integer> option;
        private final int min;
        private final int max;
        private final int step;
        private final Function<Integer, String> formatter;
        private int pendingValue;

        IntSliderEntry(
            final Component name,
            final OptionInstance<Integer> option,
            final int min,
            final int max,
            final int step,
            final Function<Integer, String> formatter
        ) {
            super(name);
            this.option = option;
            this.min = min;
            this.max = max;
            this.step = step;
            this.formatter = formatter;
            this.pendingValue = option.get();
            this.visualPct = (float) this.normalizedValue();
        }

        @Override
        boolean isModified() {
            return this.pendingValue != this.option.get();
        }

        @Override
        void apply() {
            this.option.set(this.pendingValue);
        }

        @Override
        void resetFromOption() {
            this.pendingValue = this.option.get();
        }

        @Override
        double normalizedValue() {
            return this.max == this.min ? 0.0 : Math.clamp((this.pendingValue - this.min) / (double) (this.max - this.min), 0.0, 1.0);
        }

        @Override
        void setNormalizedValue(final double pct) {
            double raw = this.min + pct * (this.max - this.min);
            int snapped = this.min + (int) Math.round((raw - this.min) / this.step) * this.step;
            this.pendingValue = Math.clamp(snapped, this.min, this.max);
        }

        @Override
        String formattedValue() {
            return this.formatter.apply(this.pendingValue);
        }
    }

    private static final class DoubleSliderEntry extends SliderEntry {
        private final OptionInstance<Double> option;
        private final double min;
        private final double max;
        private final Function<Double, String> formatter;
        private double pendingValue;

        DoubleSliderEntry(
            final Component name,
            final OptionInstance<Double> option,
            final double min,
            final double max,
            final Function<Double, String> formatter
        ) {
            super(name);
            this.option = option;
            this.min = min;
            this.max = max;
            this.formatter = formatter;
            this.pendingValue = option.get();
            this.visualPct = (float) this.normalizedValue();
        }

        @Override
        boolean isModified() {
            return Math.abs(this.pendingValue - this.option.get()) > 0.005;
        }

        @Override
        void apply() {
            this.option.set(this.pendingValue);
        }

        @Override
        void resetFromOption() {
            this.pendingValue = this.option.get();
        }

        @Override
        double normalizedValue() {
            return this.max == this.min ? 0.0 : Math.clamp((this.pendingValue - this.min) / (this.max - this.min), 0.0, 1.0);
        }

        @Override
        void setNormalizedValue(final double pct) {
            this.pendingValue = Math.clamp(this.min + pct * (this.max - this.min), this.min, this.max);
        }

        @Override
        String formattedValue() {
            return this.formatter.apply(this.pendingValue);
        }
    }

    private static final class CycleEntry<T> extends OptionEntry {
        private final Component name;
        private final OptionInstance<T> option;
        private final T[] values;
        private final Function<T, Component> labelFn;
        private int pendingIndex;
        private float flashAnim = 0.0F;

        CycleEntry(final Component name, final OptionInstance<T> option, final T[] values, final Function<T, Component> labelFn) {
            this.name = name;
            this.option = option;
            this.values = values;
            this.labelFn = labelFn;
            this.pendingIndex = this.findIndex(option.get());
        }

        private int findIndex(final T value) {
            for (int i = 0; i < this.values.length; i++) {
                if (this.values[i] == value || (value != null && value.equals(this.values[i]))) {
                    return i;
                }
            }
            return 0;
        }

        @Override
        int height() {
            return ROW_HEIGHT;
        }

        @Override
        boolean isModified() {
            return this.pendingIndex != this.findIndex(this.option.get());
        }

        @Override
        void apply() {
            this.option.set(this.values[this.pendingIndex]);
        }

        @Override
        void resetFromOption() {
            this.pendingIndex = this.findIndex(this.option.get());
        }

        @Override
        void updateAnimation(final boolean hovered, final float dt) {
            super.updateAnimation(hovered, dt);
            this.flashAnim = lerpExp(this.flashAnim, 0.0F, 9.0F, dt);
        }

        @Override
        boolean onClick(final int mx, final int my, final int x, final int y, final int w, final int h) {
            this.pendingIndex = (this.pendingIndex + 1) % this.values.length;
            this.flashAnim = 1.0F;
            return true;
        }

        @Override
        void render(
            final GuiGraphicsExtractor g,
            final Font font,
            final int x,
            final int y,
            final int w,
            final int h,
            final int mx,
            final int my,
            final float alpha
        ) {
            this.drawRowBase(g, x, y, w, h, this.isModified(), alpha);
            int labelColor = lerpColor(TEXT_PRIMARY, 0xFFFFFFFF, this.hoverAnim);
            g.text(font, this.name.getString(), x + 10, y + (h - 8) / 2, multiplyAlpha(labelColor, alpha), true);

            String text = this.labelFn.apply(this.values[this.pendingIndex]).getString();
            int pillW = Math.max(92, font.width(text) + 22);
            int pillH = 18;
            int pillX = x + w - pillW - 10;
            int pillY = y + (h - pillH) / 2;

            int pillBg = lerpColor(0xFF1F2735, 0xFF234036, Math.max(this.flashAnim, this.hoverAnim * 0.35F));
            int pillBorder = lerpColor(0xFF334054, ACCENT, Math.max(this.flashAnim, this.isModified() ? 0.65F : this.hoverAnim * 0.45F));
            g.fill(pillX, pillY, pillX + pillW, pillY + pillH, multiplyAlpha(pillBg, alpha));
            g.outline(pillX, pillY, pillW, pillH, multiplyAlpha(pillBorder, alpha));
            g.centeredText(font, text, pillX + pillW / 2, pillY + 5, multiplyAlpha(TEXT_PRIMARY, alpha));
        }
    }

    private static final class SimpleToggleEntry extends OptionEntry {
        private final Component name;
        private final java.util.function.BooleanSupplier getter;
        private final java.util.function.Consumer<Boolean> setter;
        private boolean pendingValue;
        private float knobAnim;

        SimpleToggleEntry(
            final Component name,
            final java.util.function.BooleanSupplier getter,
            final java.util.function.Consumer<Boolean> setter
        ) {
            this.name = name;
            this.getter = getter;
            this.setter = setter;
            this.pendingValue = getter.getAsBoolean();
            this.knobAnim = this.pendingValue ? 1.0F : 0.0F;
        }

        @Override
        int height() {
            return ROW_HEIGHT;
        }

        @Override
        boolean isModified() {
            return this.pendingValue != this.getter.getAsBoolean();
        }

        @Override
        void apply() {
            this.setter.accept(this.pendingValue);
        }

        @Override
        void resetFromOption() {
            this.pendingValue = this.getter.getAsBoolean();
        }

        @Override
        void updateAnimation(final boolean hovered, final float dt) {
            super.updateAnimation(hovered, dt);
            this.knobAnim = lerpExp(this.knobAnim, this.pendingValue ? 1.0F : 0.0F, 18.0F, dt);
        }

        @Override
        boolean onClick(final int mx, final int my, final int x, final int y, final int w, final int h) {
            this.pendingValue = !this.pendingValue;
            return true;
        }

        @Override
        void render(
            final GuiGraphicsExtractor g,
            final Font font,
            final int x,
            final int y,
            final int w,
            final int h,
            final int mx,
            final int my,
            final float alpha
        ) {
            this.drawRowBase(g, x, y, w, h, this.isModified(), alpha);
            int labelColor = lerpColor(TEXT_PRIMARY, 0xFFFFFFFF, this.hoverAnim);
            g.text(font, this.name.getString(), x + 10, y + (h - 8) / 2, multiplyAlpha(labelColor, alpha), true);

            String state = tr(this.pendingValue ? "webgpu.video.value.on" : "webgpu.video.value.off");
            int stateColor = this.pendingValue ? ACCENT : TEXT_MUTED;
            int pillW = 36;
            int pillH = 14;
            int pillX = x + w - pillW - 10;
            int pillY = y + (h - pillH) / 2;
            g.text(font, state, pillX - font.width(state) - 8, y + (h - 8) / 2, multiplyAlpha(stateColor, alpha), false);

            int trackColor = lerpColor(0xFF283140, 0xFF1F6E4A, this.knobAnim);
            int borderColor = lerpColor(0xFF3A4659, ACCENT, this.knobAnim);
            g.fill(pillX, pillY, pillX + pillW, pillY + pillH, multiplyAlpha(trackColor, alpha));
            g.outline(pillX, pillY, pillW, pillH, multiplyAlpha(borderColor, alpha));

            int knobSize = 10;
            int knobX = pillX + 2 + Math.round(this.knobAnim * (pillW - knobSize - 4));
            int knobY = pillY + 2;
            g.fill(knobX, knobY, knobX + knobSize, knobY + knobSize, multiplyAlpha(TEXT_PRIMARY, alpha));
        }
    }

    private static final class SimpleCycleEntry<T> extends OptionEntry {
        private final Component name;
        private final java.util.function.Supplier<T> getter;
        private final java.util.function.Consumer<T> setter;
        private final T[] values;
        private final Function<T, Component> labelFn;
        private int pendingIndex;
        private float flashAnim = 0.0F;

        SimpleCycleEntry(
            final Component name,
            final java.util.function.Supplier<T> getter,
            final java.util.function.Consumer<T> setter,
            final T[] values,
            final Function<T, Component> labelFn
        ) {
            this.name = name;
            this.getter = getter;
            this.setter = setter;
            this.values = values;
            this.labelFn = labelFn;
            this.pendingIndex = this.findIndex(getter.get());
        }

        private int findIndex(final T value) {
            for (int i = 0; i < this.values.length; i++) {
                if (this.values[i] == value || (value != null && value.equals(this.values[i]))) {
                    return i;
                }
            }
            return 0;
        }

        @Override
        int height() {
            return ROW_HEIGHT;
        }

        @Override
        boolean isModified() {
            return this.pendingIndex != this.findIndex(this.getter.get());
        }

        @Override
        void apply() {
            this.setter.accept(this.values[this.pendingIndex]);
        }

        @Override
        void resetFromOption() {
            this.pendingIndex = this.findIndex(this.getter.get());
        }

        @Override
        void updateAnimation(final boolean hovered, final float dt) {
            super.updateAnimation(hovered, dt);
            this.flashAnim = lerpExp(this.flashAnim, 0.0F, 9.0F, dt);
        }

        @Override
        boolean onClick(final int mx, final int my, final int x, final int y, final int w, final int h) {
            this.pendingIndex = (this.pendingIndex + 1) % this.values.length;
            this.flashAnim = 1.0F;
            return true;
        }

        @Override
        void render(
            final GuiGraphicsExtractor g,
            final Font font,
            final int x,
            final int y,
            final int w,
            final int h,
            final int mx,
            final int my,
            final float alpha
        ) {
            this.drawRowBase(g, x, y, w, h, this.isModified(), alpha);
            int labelColor = lerpColor(TEXT_PRIMARY, 0xFFFFFFFF, this.hoverAnim);
            g.text(font, this.name.getString(), x + 10, y + (h - 8) / 2, multiplyAlpha(labelColor, alpha), true);

            String text = this.labelFn.apply(this.values[this.pendingIndex]).getString();
            int pillW = Math.max(92, font.width(text) + 22);
            int pillH = 18;
            int pillX = x + w - pillW - 10;
            int pillY = y + (h - pillH) / 2;

            int pillBg = lerpColor(0xFF1F2735, 0xFF234036, Math.max(this.flashAnim, this.hoverAnim * 0.35F));
            int pillBorder = lerpColor(0xFF334054, ACCENT, Math.max(this.flashAnim, this.isModified() ? 0.65F : this.hoverAnim * 0.45F));
            g.fill(pillX, pillY, pillX + pillW, pillY + pillH, multiplyAlpha(pillBg, alpha));
            g.outline(pillX, pillY, pillW, pillH, multiplyAlpha(pillBorder, alpha));
            g.centeredText(font, text, pillX + pillW / 2, pillY + 5, multiplyAlpha(TEXT_PRIMARY, alpha));
        }
    }
}
