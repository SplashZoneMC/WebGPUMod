package mod.webgpu.client.backend;

import com.mojang.renderpearl.api.device.GpuSurface;
import com.mojang.renderpearl.api.device.SurfaceException;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.backend.api.CommandEncoderBackend;
import com.mojang.renderpearl.backend.api.GpuSurfaceBackend;
import java.lang.foreign.MemorySegment;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import mod.webgpu.client.nativeapi.WgpuConstants;
import mod.webgpu.client.nativeapi.WgpuNative;
import org.lwjgl.sdl.SDLProperties;
import org.lwjgl.sdl.SDLVideo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * WebGPU-backed GpuSurfaceBackend connected to an SDL3 native window handle.
 * Configures a real swapchain, blits Minecraft's rendered GpuTextureView to the screen,
 * and falls back to a live WGSL triangle only if no rendered texture is available yet.
 */
public final class WgpuSurface implements GpuSurfaceBackend {
    private static final Logger LOGGER = LoggerFactory.getLogger("WebGPUMod/Surface");
    private static final Set<GpuSurface.PresentMode> SUPPORTED_PRESENT_MODES = EnumSet.of(
        GpuSurface.PresentMode.FIFO,
        GpuSurface.PresentMode.IMMEDIATE,
        GpuSurface.PresentMode.MAILBOX
    );

    private static final int SWAPCHAIN_FORMAT = WgpuConstants.TEXTURE_FORMAT_BGRA8_UNORM;

    private static final String TRIANGLE_WGSL = """
        struct VertexOut {
            @builtin(position) pos: vec4<f32>,
            @location(0) color: vec3<f32>,
        };

        @vertex
        fn vs_main(@builtin(vertex_index) idx: u32) -> VertexOut {
            var positions = array<vec2<f32>, 3>(
                vec2<f32>(0.0, 0.58),
                vec2<f32>(-0.56, -0.45),
                vec2<f32>(0.56, -0.45)
            );
            var colors = array<vec3<f32>, 3>(
                vec3<f32>(0.15, 0.85, 1.0),
                vec3<f32>(0.45, 0.35, 1.0),
                vec3<f32>(0.25, 1.0, 0.55)
            );
            var out: VertexOut;
            out.pos = vec4<f32>(positions[idx], 0.0, 1.0);
            out.color = colors[idx];
            return out;
        }

        @fragment
        fn fs_main(in: VertexOut) -> @location(0) vec4<f32> {
            return vec4<f32>(in.color, 1.0);
        }
        """;

    private static final String BLIT_WGSL = """
        @group(0) @binding(0) var srcTex: texture_2d<f32>;
        @group(0) @binding(1) var srcSampler: sampler;

        struct VertexOut {
            @builtin(position) pos: vec4<f32>,
            @location(0) uv: vec2<f32>,
        };

        @vertex
        fn vs_main(@builtin(vertex_index) idx: u32) -> VertexOut {
            var positions = array<vec2<f32>, 3>(
                vec2<f32>(-1.0, -1.0),
                vec2<f32>(3.0, -1.0),
                vec2<f32>(-1.0, 3.0)
            );
            var uvs = array<vec2<f32>, 3>(
                vec2<f32>(0.0, 0.0),
                vec2<f32>(2.0, 0.0),
                vec2<f32>(0.0, 2.0)
            );
            var out: VertexOut;
            out.pos = vec4<f32>(positions[idx], 0.0, 1.0);
            out.uv = uvs[idx];
            return out;
        }

        @fragment
        fn fs_main(in: VertexOut) -> @location(0) vec4<f32> {
            return textureSample(srcTex, srcSampler, in.uv);
        }
        """;

    private final WgpuDevice device;
    private final long windowHandle;
    private final BooleanSupplier isIconified;
    private final MemorySegment nativeSurface;
    private final boolean dxgi;
    private int width;
    private int height;
    private GpuSurface.PresentMode presentMode = GpuSurface.PresentMode.FIFO;
    private MemorySegment demoShader = MemorySegment.NULL;
    private MemorySegment demoPipeline = MemorySegment.NULL;
    private MemorySegment blitShader = MemorySegment.NULL;
    private MemorySegment blitBindGroupLayout = MemorySegment.NULL;
    private MemorySegment blitPipelineLayout = MemorySegment.NULL;
    private MemorySegment blitSampler = MemorySegment.NULL;
    private MemorySegment blitPipeline = MemorySegment.NULL;
    private MemorySegment cachedBlitBindGroup = MemorySegment.NULL;
    private long cachedBlitSrcViewAddr;
    private MemorySegment pendingSurfaceTexture = MemorySegment.NULL;
    private boolean configured;
    private boolean loggedFirstFrame;
    private boolean loggedFirstBlit;
    private long frameStartNanos = System.nanoTime();
    private boolean closed;

    public WgpuSurface(
        final WgpuDevice device,
        final long windowHandle,
        final BooleanSupplier isIconified,
        final boolean dxgi
    ) {
        this.device = device;
        this.windowHandle = windowHandle;
        this.isIconified = isIconified;
        this.dxgi = dxgi;
        this.nativeSurface = createNativeSurface(device, windowHandle);
        if (!WgpuNative.isNull(this.nativeSurface) && device.ensureGpuReady(this.nativeSurface)) {
            initDemoPipeline();
            initBlitPipeline();
        }
    }

    private static MemorySegment createNativeSurface(final WgpuDevice device, final long windowHandle) {
        try {
            int props = SDLVideo.SDL_GetWindowProperties(windowHandle);
            long hwnd = SDLProperties.SDL_GetPointerProperty(props, "SDL.window.win32.hwnd", 0L);
            long hinstance = SDLProperties.SDL_GetPointerProperty(props, "SDL.window.win32.instance", 0L);
            if (hwnd != 0L) {
                MemorySegment surface = device.nativeApi().instanceCreateSurfaceWin32(device.nativeInstance(), hinstance, hwnd);
                if (!WgpuNative.isNull(surface)) {
                    LOGGER.info("Created WebGPU Win32 surface for HWND 0x{}", Long.toHexString(hwnd));
                    return surface;
                }
            }
        } catch (Throwable t) {
            LOGGER.warn("Failed to create native WebGPU surface from SDL3 window properties", t);
        }
        return MemorySegment.NULL;
    }

    private void initDemoPipeline() {
        WgpuNative api = this.device.nativeApi();
        this.demoShader = api.createShaderModuleWGSL(this.device.nativeDevice(), TRIANGLE_WGSL);
        if (WgpuNative.isNull(this.demoShader)) {
            LOGGER.error("Failed to compile WGSL demo shader");
            return;
        }
        this.demoPipeline = api.createSimpleRenderPipeline(this.device.nativeDevice(), this.demoShader, SWAPCHAIN_FORMAT);
        if (WgpuNative.isNull(this.demoPipeline)) {
            LOGGER.error("Failed to create WebGPU demo render pipeline");
            return;
        }
        LOGGER.info("Created live WebGPU WGSL render pipeline successfully!");
    }

    private void initBlitPipeline() {
        WgpuNative api = this.device.nativeApi();
        MemorySegment gpuDevice = this.device.nativeDevice();
        this.blitShader = api.createShaderModuleWGSL(gpuDevice, BLIT_WGSL);
        if (WgpuNative.isNull(this.blitShader)) {
            LOGGER.warn("Failed to compile WGSL blit shader");
            return;
        }
        this.blitSampler = api.createSampler(
            gpuDevice,
            WgpuConstants.ADDRESS_MODE_CLAMP_TO_EDGE,
            WgpuConstants.ADDRESS_MODE_CLAMP_TO_EDGE,
            WgpuConstants.FILTER_MODE_LINEAR,
            WgpuConstants.FILTER_MODE_LINEAR,
            1.0F,
            1
        );
        List<WgpuNative.BindGroupLayoutEntryDesc> entries = List.of(
            new WgpuNative.BindGroupLayoutEntryDesc(
                0, WgpuConstants.SHADER_STAGE_FRAGMENT, WgpuNative.BindGroupLayoutEntryDesc.KIND_TEXTURE, WgpuConstants.TEXTURE_VIEW_DIMENSION_2D
            ),
            new WgpuNative.BindGroupLayoutEntryDesc(
                1, WgpuConstants.SHADER_STAGE_FRAGMENT, WgpuNative.BindGroupLayoutEntryDesc.KIND_SAMPLER, WgpuConstants.TEXTURE_VIEW_DIMENSION_UNDEFINED
            )
        );
        this.blitBindGroupLayout = api.createBindGroupLayout(gpuDevice, entries);
        this.blitPipelineLayout = api.createPipelineLayout(gpuDevice, this.blitBindGroupLayout);
        this.blitPipeline = api.createRenderPipeline(
            gpuDevice,
            this.blitShader,
            this.blitShader,
            "vs_main",
            "fs_main",
            List.of(),
            WgpuConstants.PRIMITIVE_TRIANGLE_LIST,
            WgpuConstants.FRONT_FACE_CCW,
            WgpuConstants.CULL_MODE_NONE,
            List.of(new WgpuNative.ColorTargetDesc(SWAPCHAIN_FORMAT, null, WgpuConstants.COLOR_WRITE_MASK_ALL)),
            null,
            this.blitPipelineLayout
        );
        if (!WgpuNative.isNull(this.blitPipeline)) {
            LOGGER.info("Created WebGPU swapchain blit pipeline successfully!");
        }
    }

    @Override
    public boolean isDXGI() {
        return this.dxgi;
    }

    @Override
    public void configure(final GpuSurface.Configuration config) throws SurfaceException {
        if (config.width() <= 0 || config.height() <= 0) {
            throw new SurfaceException("Invalid surface dimensions: " + config.width() + "x" + config.height());
        }
        this.width = config.width();
        this.height = config.height();
        this.presentMode = switch (mod.webgpu.client.config.WebGpuConfig.getPresentMode()) {
            case FIFO -> GpuSurface.PresentMode.FIFO;
            case MAILBOX -> GpuSurface.PresentMode.MAILBOX;
            case IMMEDIATE -> GpuSurface.PresentMode.IMMEDIATE;
        };

        if (!WgpuNative.isNull(this.pendingSurfaceTexture)) {
            this.device.nativeApi().textureRelease(this.pendingSurfaceTexture);
            this.pendingSurfaceTexture = MemorySegment.NULL;
        }

        if (!WgpuNative.isNull(this.nativeSurface) && this.device.ensureGpuReady(this.nativeSurface)) {
            this.device.nativeApi().surfaceConfigure(
                this.nativeSurface,
                this.device.nativeDevice(),
                this.width,
                this.height,
                SWAPCHAIN_FORMAT,
                WgpuFormat.toWgpuPresentMode(this.presentMode)
            );
            this.configured = true;
            LOGGER.info("Configured WebGPU swapchain: {}x{} ({})", this.width, this.height, this.presentMode);
        }
    }

    @Override
    public boolean isSuboptimal() {
        return false;
    }

    @Override
    public void acquireNextTexture() throws SurfaceException {
        if (this.isIconified.getAsBoolean()) {
            throw new SurfaceException("Cannot acquire minimized window");
        }
    }

    @Override
    public void blitFromTexture(final CommandEncoderBackend commandEncoder, final GpuTextureView textureView) {
        if (this.closed || !this.configured || WgpuNative.isNull(this.nativeSurface)) {
            return;
        }
        if (commandEncoder instanceof WgpuCommandEncoder wgpuEncoder) {
            wgpuEncoder.flush();
        }
        WgpuNative api = this.device.nativeApi();
        MemorySegment gpuDevice = this.device.nativeDevice();
        MemorySegment gpuQueue = this.device.nativeQueue();
        if (WgpuNative.isNull(gpuDevice) || WgpuNative.isNull(gpuQueue)) {
            return;
        }

        if (!WgpuNative.isNull(this.pendingSurfaceTexture)) {
            api.textureRelease(this.pendingSurfaceTexture);
            this.pendingSurfaceTexture = MemorySegment.NULL;
        }

        MemorySegment surfaceTexture = api.surfaceGetCurrentTexture(this.nativeSurface);
        if (WgpuNative.isNull(surfaceTexture)) {
            if (!this.loggedFirstFrame) {
                LOGGER.warn("surfaceGetCurrentTexture returned NULL!");
            }
            return;
        }
        MemorySegment colorView = api.textureCreateViewDefault(surfaceTexture);
        if (WgpuNative.isNull(colorView)) {
            api.textureRelease(surfaceTexture);
            return;
        }

        boolean canBlit = textureView instanceof WgpuTextureView wgpuView
            && !wgpuView.isClosed()
            && !WgpuNative.isNull(wgpuView.nativeHandle())
            && wgpuView.texture() != null
            && (wgpuView.texture().usage() & com.mojang.renderpearl.api.textures.GpuTexture.USAGE_TEXTURE_BINDING) != 0
            && wgpuView.texture().getDepthOrLayers() == 1
            && !wgpuView.texture().getFormat().hasDepthAspect()
            && !WgpuNative.isNull(this.blitPipeline)
            && !WgpuNative.isNull(this.blitBindGroupLayout)
            && !WgpuNative.isNull(this.blitSampler);

        double r = 0.0, g = 0.0, b = 0.0;
        if (!canBlit) {
            double t = (System.nanoTime() - this.frameStartNanos) * 1.0e-9;
            r = 0.08 + 0.06 * Math.sin(t * 0.9);
            g = 0.16 + 0.10 * Math.sin(t * 1.2 + 1.0);
            b = 0.34 + 0.14 * Math.sin(t * 0.7 + 2.0);
        }

        MemorySegment encoder = api.createCommandEncoder(gpuDevice);
        if (!WgpuNative.isNull(encoder)) {
            MemorySegment pass = api.beginRenderPassClear(encoder, colorView, r, g, b, 1.0);
            if (!WgpuNative.isNull(pass)) {
                if (canBlit) {
                    WgpuTextureView srcView = (WgpuTextureView) textureView;
                    long srcAddr = srcView.nativeHandle().address();
                    if (srcAddr != this.cachedBlitSrcViewAddr || WgpuNative.isNull(this.cachedBlitBindGroup)) {
                        if (!WgpuNative.isNull(this.cachedBlitBindGroup)) {
                            api.bindGroupRelease(this.cachedBlitBindGroup);
                        }
                        this.cachedBlitBindGroup = api.createBindGroup(
                            gpuDevice,
                            this.blitBindGroupLayout,
                            List.of(
                                new WgpuNative.BindGroupEntryDesc(0, MemorySegment.NULL, 0L, 0L, MemorySegment.NULL, srcView.nativeHandle()),
                                new WgpuNative.BindGroupEntryDesc(1, MemorySegment.NULL, 0L, 0L, this.blitSampler, MemorySegment.NULL)
                            )
                        );
                        this.cachedBlitSrcViewAddr = srcAddr;
                    }
                    if (!WgpuNative.isNull(this.cachedBlitBindGroup)) {
                        api.renderPassSetPipeline(pass, this.blitPipeline);
                        api.renderPassSetBindGroup(pass, 0, this.cachedBlitBindGroup);
                        api.renderPassDraw(pass, 3, 1, 0, 0);
                        if (!this.loggedFirstBlit) {
                            this.loggedFirstBlit = true;
                            LOGGER.info("Blitted first real Minecraft GpuTextureView to WebGPU swapchain ({}x{})!", this.width, this.height);
                        }
                    } else if (!WgpuNative.isNull(this.demoPipeline)) {
                        api.renderPassSetPipeline(pass, this.demoPipeline);
                        api.renderPassDraw(pass, 3, 1, 0, 0);
                    }
                } else if (!WgpuNative.isNull(this.demoPipeline)) {
                    api.renderPassSetPipeline(pass, this.demoPipeline);
                    api.renderPassDraw(pass, 3, 1, 0, 0);
                }
                api.renderPassEncoderEnd(pass);
                api.renderPassEncoderRelease(pass);
            }
            MemorySegment cmd = api.commandEncoderFinish(encoder);
            api.commandEncoderRelease(encoder);
            if (!WgpuNative.isNull(cmd)) {
                api.queueSubmitOne(gpuQueue, cmd);
                api.commandBufferRelease(cmd);
            }
        }

        api.textureViewRelease(colorView);
        // Keep surfaceTexture alive until AFTER wgpuSurfacePresent() in wgpu-native v29!
        // Dropping it early discards the frame (gfx-rs/wgpu-native#614).
        this.pendingSurfaceTexture = surfaceTexture;
    }

    @Override
    public void present() {
        if (!this.closed && this.configured && !WgpuNative.isNull(this.nativeSurface)) {
            WgpuNative api = this.device.nativeApi();
            int presentStatus = api.surfacePresent(this.nativeSurface);
            if (!WgpuNative.isNull(this.pendingSurfaceTexture)) {
                api.textureRelease(this.pendingSurfaceTexture);
                this.pendingSurfaceTexture = MemorySegment.NULL;
            }
            if (!this.loggedFirstFrame) {
                this.loggedFirstFrame = true;
                LOGGER.info("Presented first live WebGPU frame ({}x{}, presentStatus={})!", this.width, this.height, presentStatus);
            }
        }
    }

    @Override
    public Collection<GpuSurface.PresentMode> supportedPresentModes() {
        return SUPPORTED_PRESENT_MODES;
    }

    @Override
    public void close() {
        if (!this.closed) {
            this.closed = true;
            WgpuNative api = this.device.nativeApi();
            if (!WgpuNative.isNull(this.pendingSurfaceTexture)) {
                api.textureRelease(this.pendingSurfaceTexture);
                this.pendingSurfaceTexture = MemorySegment.NULL;
            }
            if (!WgpuNative.isNull(this.cachedBlitBindGroup)) {
                api.bindGroupRelease(this.cachedBlitBindGroup);
                this.cachedBlitBindGroup = MemorySegment.NULL;
                this.cachedBlitSrcViewAddr = 0L;
            }
            api.renderPipelineRelease(this.blitPipeline);
            api.pipelineLayoutRelease(this.blitPipelineLayout);
            api.bindGroupLayoutRelease(this.blitBindGroupLayout);
            api.samplerRelease(this.blitSampler);
            api.shaderModuleRelease(this.blitShader);
            api.renderPipelineRelease(this.demoPipeline);
            api.shaderModuleRelease(this.demoShader);
            api.surfaceRelease(this.nativeSurface);
        }
    }
}
