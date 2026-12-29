package mod.webgpu.client.backend;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.GpuQueryPool;
import com.mojang.renderpearl.api.device.BackendCreationException;
import com.mojang.renderpearl.api.device.DeviceFeatures;
import com.mojang.renderpearl.api.device.DeviceInfo;
import com.mojang.renderpearl.api.device.DeviceLimits;
import com.mojang.renderpearl.api.device.DeviceType;
import com.mojang.renderpearl.api.device.GpuDebugOptions;
import com.mojang.renderpearl.api.device.HintsAndWorkarounds;
import com.mojang.renderpearl.api.pipeline.BlendEquation;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.pipeline.SpvModule;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.backend.api.BackendRenderPipeline;
import com.mojang.renderpearl.backend.api.CommandEncoderBackend;
import com.mojang.renderpearl.backend.api.GpuDeviceBackend;
import com.mojang.renderpearl.backend.api.GpuSurfaceBackend;
import java.lang.foreign.MemorySegment;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import mod.webgpu.client.config.WebGpuConfig;
import mod.webgpu.client.nativeapi.WgpuConstants;
import mod.webgpu.client.nativeapi.WgpuNative;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * WebGPU-backed GpuDeviceBackend implementation for Minecraft 26.4 RenderPearl.
 */
public final class WgpuDevice implements GpuDeviceBackend {
    private static final Logger LOGGER = LoggerFactory.getLogger("WebGPUMod/Device");

    private final WgpuBackend backend;
    private final WgpuNative nativeApi;
    private final WgpuShaderLibrary shaderLibrary;
    private final MemorySegment instance;
    private MemorySegment adapter = MemorySegment.NULL;
    private MemorySegment device = MemorySegment.NULL;
    private MemorySegment queue = MemorySegment.NULL;
    private MemorySegment defaultSampler = MemorySegment.NULL;
    private final GpuDebugOptions debugOptions;
    private final DeviceInfo deviceInfo;
    private final List<String> debugMessages = Collections.synchronizedList(new ArrayList<>());
    private boolean gpuInitialized;
    private boolean closed;

        public WgpuDevice(
        final WgpuBackend backend,
        final WgpuNative nativeApi,
        final GpuDebugOptions debugOptions
    ) throws BackendCreationException {
        this.backend = backend;
        this.nativeApi = nativeApi;
        this.shaderLibrary = new WgpuShaderLibrary(nativeApi);
        this.debugOptions = debugOptions;

        this.instance = nativeApi.createInstance();
        if (WgpuNative.isNull(this.instance)) {
            throw new BackendCreationException(
                "wgpuCreateInstance returned null",
                BackendCreationException.Reason.OTHER
            );
        }

        int version = nativeApi.getVersion();
        String versionString = version != 0 ? "0x" + Integer.toHexString(version) : "unknown";
        LOGGER.info("Initialized WebGPU instance via wgpu_native (version {})", versionString);

        // Buffer/texture oluşturulmadan ve feature limitleri belirlenmeden önce device hazır olmalı.
        if (!ensureGpuReady(MemorySegment.NULL)) {
            throw new BackendCreationException(
                "Failed to acquire WebGPU device",
                BackendCreationException.Reason.OTHER
            );
        }

        boolean configMultiDraw = WebGpuConfig.isMultiDrawIndirect();
        boolean hasIndirectFirst = nativeApi.hasIndirectFirstInstance();
        boolean hasMultiDraw = configMultiDraw && nativeApi.hasMultiDrawIndirectFeature();
        boolean hasDrawIndirect = configMultiDraw && hasIndirectFirst && nativeApi.supportsDrawIndexedIndirect();
        int maxDrawIndirect = (hasDrawIndirect && hasMultiDraw) ? 16384 : 0;
        LOGGER.info("Configuring DeviceInfo: configMultiDraw={}, drawIndirect={}, multiDrawIndirect={}, maxDrawIndirectDrawCount={}",
            configMultiDraw, hasDrawIndirect, hasMultiDraw, maxDrawIndirect);

        DeviceLimits limits = new DeviceLimits(16, 256, 8192, 256L * 1024L * 1024L, 0, maxDrawIndirect, 65536);
        DeviceFeatures features = new DeviceFeatures(false, false, false, false, false, hasMultiDraw, hasDrawIndirect, hasIndirectFirst, false);
        HintsAndWorkarounds hints = new HintsAndWorkarounds(false, false, true, !hasMultiDraw);

        this.deviceInfo = new DeviceInfo(
            "WebGPU (wgpu-native " + versionString + ")",
            "wgpu-native",
            "wgpu-native " + versionString,
            true,
            "WebGPU",
            1.0F,
            limits,
            features,
            Set.of("webgpu", "wgpu-native"),
            hints,
            DeviceType.OTHER
        );
    }

    public synchronized boolean ensureGpuReady(final MemorySegment compatibleSurface) {
        if (this.gpuInitialized) {
            return !WgpuNative.isNull(this.device) && !WgpuNative.isNull(this.queue);
        }
        this.gpuInitialized = true;

        this.adapter = this.nativeApi.requestAdapter(this.instance, compatibleSurface);
        if (WgpuNative.isNull(this.adapter)) {
            LOGGER.error("Failed to acquire WebGPU adapter");
            return false;
        }
        LOGGER.info("Acquired WebGPU adapter: 0x{}", Long.toHexString(this.adapter.address()));

        this.device = this.nativeApi.requestDevice(this.instance, this.adapter);
        if (WgpuNative.isNull(this.device)) {
            LOGGER.error("Failed to acquire WebGPU device");
            return false;
        }
        LOGGER.info("Acquired WebGPU device: 0x{}", Long.toHexString(this.device.address()));

        this.queue = this.nativeApi.deviceGetQueue(this.device);
        if (WgpuNative.isNull(this.queue)) {
            LOGGER.error("Failed to acquire WebGPU queue");
            return false;
        }
        LOGGER.info("Acquired WebGPU queue: 0x{}", Long.toHexString(this.queue.address()));
        return true;
    }

    public WgpuNative nativeApi() {
        return this.nativeApi;
    }

    public WgpuShaderLibrary shaderLibrary() {
        return this.shaderLibrary;
    }

    public MemorySegment nativeInstance() {
        return this.instance;
    }

    public MemorySegment nativeDevice() {
        return this.device;
    }

    public MemorySegment nativeQueue() {
        return this.queue;
    }

    MemorySegment defaultSampler() {
        if (WgpuNative.isNull(this.defaultSampler) && !WgpuNative.isNull(this.device)) {
            this.defaultSampler = this.nativeApi.createSampler(
                this.device,
                WgpuConstants.ADDRESS_MODE_CLAMP_TO_EDGE,
                WgpuConstants.ADDRESS_MODE_CLAMP_TO_EDGE,
                WgpuConstants.FILTER_MODE_LINEAR,
                WgpuConstants.FILTER_MODE_LINEAR,
                1.0F,
                1
            );
        }
        return this.defaultSampler;
    }

    void processEvents() {
        if (!this.closed) {
            this.nativeApi.instanceProcessEvents(this.instance);
        }
    }

    void uploadBufferSlice(final MemorySegment bufferHandle, final long offset, final ByteBuffer data) {
        if (WgpuNative.isNull(this.queue) || WgpuNative.isNull(bufferHandle) || data.remaining() == 0) {
            return;
        }
        ByteBuffer dup = data.duplicate();
        if (!dup.isDirect()) {
            ByteBuffer direct = ByteBuffer.allocateDirect(dup.remaining());
            direct.put(dup).flip();
            dup = direct;
        }
        MemorySegment segment = MemorySegment.ofBuffer(dup);
        long size = dup.remaining();
        // WebGPU queueWriteBuffer requires size to be a multiple of 4 bytes.
        long alignedSize = size & ~3L;
        if (alignedSize > 0L) {
            this.nativeApi.queueWriteBuffer(this.queue, bufferHandle, offset, segment, alignedSize);
        }
    }

    void uploadTextureSlice(
        final WgpuTexture destination,
        final ByteBuffer source,
        final int mipLevel,
        final int depthOrLayer,
        final int destX,
        final int destY,
        final int width,
        final int height
    ) {
        MemorySegment texHandle = destination.nativeHandle();
        if (WgpuNative.isNull(this.queue) || WgpuNative.isNull(texHandle) || source.remaining() == 0 || width <= 0 || height <= 0) {
            return;
        }
        ByteBuffer dup = source.duplicate();
        if (!dup.isDirect()) {
            ByteBuffer direct = ByteBuffer.allocateDirect(dup.remaining());
            direct.put(dup).flip();
            dup = direct;
        }
        int blockSize = Math.max(1, destination.getFormat().blockSize());
        int bytesPerRow = width * blockSize;
        MemorySegment segment = MemorySegment.ofBuffer(dup);
        this.nativeApi.queueWriteTexture(
            this.queue,
            texHandle,
            mipLevel,
            destX,
            destY,
            Math.max(0, depthOrLayer),
            segment,
            dup.remaining(),
            bytesPerRow,
            height,
            width,
            height,
            1
        );
    }

    void releaseBufferHandle(final MemorySegment handle) {
        // Use release (ref-count decrement) instead of destroy so in-flight command buffers stay valid until submit.
        this.nativeApi.bufferRelease(handle);
    }

    void releaseTextureHandle(final MemorySegment handle) {
        this.nativeApi.textureRelease(handle);
    }

    void releaseTextureViewHandle(final MemorySegment handle) {
        this.nativeApi.textureViewRelease(handle);
    }

    void releaseSamplerHandle(final MemorySegment handle) {
        this.nativeApi.samplerRelease(handle);
    }

    void releaseRenderPipelineHandle(final MemorySegment handle) {
        this.nativeApi.renderPipelineRelease(handle);
    }

    void releaseBindGroupLayoutHandle(final MemorySegment handle) {
        this.nativeApi.bindGroupLayoutRelease(handle);
    }

    void releasePipelineLayoutHandle(final MemorySegment handle) {
        this.nativeApi.pipelineLayoutRelease(handle);
    }

    void releaseBindGroupHandle(final MemorySegment handle) {
        this.nativeApi.bindGroupRelease(handle);
    }

    void releaseQuerySetHandle(final MemorySegment handle) {
        this.nativeApi.querySetRelease(handle);
    }

    @Override
    public GpuSurfaceBackend createSurface(final long windowHandle, final BooleanSupplier isIconified, final boolean dxgi) {
        return new WgpuSurface(this, windowHandle, isIconified, dxgi);
    }

    @Override
    public CommandEncoderBackend createCommandEncoder() {
        return new WgpuCommandEncoder(this);
    }

    @Override
    public GpuSampler createSampler(
        final AddressMode addressModeU,
        final AddressMode addressModeV,
        final FilterMode minFilter,
        final FilterMode magFilter,
        final int maxAnisotropy,
        final OptionalDouble maxLod
    ) {
        MemorySegment handle = MemorySegment.NULL;
        if (!WgpuNative.isNull(this.device)) {
            int addrU = WgpuFormat.toWgpuAddressMode(addressModeU);
            int addrV = WgpuFormat.toWgpuAddressMode(addressModeV);
            int minF = WgpuFormat.toWgpuFilterMode(minFilter);
            int magF = WgpuFormat.toWgpuFilterMode(magFilter);
            float lodMax = maxLod.isPresent() ? (float) maxLod.getAsDouble() : 32.0F;
            handle = this.nativeApi.createSampler(this.device, addrU, addrV, magF, minF, lodMax, maxAnisotropy);
        }
        return new WgpuSampler(this, addressModeU, addressModeV, minFilter, magFilter, maxAnisotropy, maxLod, handle);
    }

    @Override
    public GpuTexture createTexture(
        final @Nullable String label,
        final @GpuTexture.Usage int usage,
        final GpuFormat format,
        final int width,
        final int height,
        final int depthOrLayers,
        final int mipLevels
    ) {
        int maxMips = (width > 0 && height > 0) ? (32 - Integer.numberOfLeadingZeros(Math.max(width, height))) : 1;
        int clampedMips = Math.max(1, Math.min(mipLevels, maxMips));
        MemorySegment handle = MemorySegment.NULL;
        if (!WgpuNative.isNull(this.device) && width > 0 && height > 0 && depthOrLayers > 0) {
            long wgpuUsage = WgpuFormat.toWgpuTextureUsage(usage) | WgpuConstants.TEXTURE_USAGE_COPY_DST;
            int wgpuFormat = WgpuFormat.toWgpuTextureFormat(format);
            int dimension = WgpuConstants.TEXTURE_DIMENSION_2D;
            handle = this.nativeApi.createTexture(this.device, wgpuUsage, dimension, width, height, depthOrLayers, wgpuFormat, clampedMips);
        }
        return new WgpuTexture(this, label, usage, format, width, height, depthOrLayers, clampedMips, handle);
    }

    @Override
    public GpuTextureView createTextureView(final GpuTexture texture, final int baseMipLevel, final int mipLevels) {
        MemorySegment handle = MemorySegment.NULL;
        if (texture instanceof WgpuTexture wgpuTexture && !WgpuNative.isNull(wgpuTexture.nativeHandle())) {
            int totalMips = Math.max(1, wgpuTexture.getMipLevels());
            int safeBaseMip = Math.max(0, Math.min(baseMipLevel, totalMips - 1));
            int safeMipCount = Math.max(1, Math.min(mipLevels, totalMips - safeBaseMip));
            int layers = Math.max(1, wgpuTexture.getDepthOrLayers());
            int viewDim = layers > 1
                ? ((wgpuTexture.usage() & GpuTexture.USAGE_CUBEMAP_COMPATIBLE) != 0 && layers == 6
                    ? WgpuConstants.TEXTURE_VIEW_DIMENSION_CUBE
                    : WgpuConstants.TEXTURE_VIEW_DIMENSION_2D_ARRAY)
                : WgpuConstants.TEXTURE_VIEW_DIMENSION_2D;
            handle = this.nativeApi.textureCreateView(
                wgpuTexture.nativeHandle(),
                wgpuTexture.wgpuFormat(),
                viewDim,
                safeBaseMip,
                safeMipCount,
                0,
                layers,
                WgpuConstants.TEXTURE_ASPECT_ALL
            );
        }
        return new WgpuTextureView(this, texture, baseMipLevel, mipLevels, handle);
    }

    @Override
    public GpuBuffer createBuffer(final @Nullable Supplier<String> label, final @GpuBuffer.Usage int usage, final long size) {
        MemorySegment handle = MemorySegment.NULL;
        if (!WgpuNative.isNull(this.device) && size > 0L) {
            long wgpuUsage = WgpuFormat.toWgpuBufferUsage(usage) | WgpuConstants.BUFFER_USAGE_COPY_DST;
            handle = this.nativeApi.createBuffer(this.device, wgpuUsage, size);
        }
        return new WgpuBuffer(this, label, usage, size, handle);
    }

    @Override
    public GpuBuffer createBuffer(final @Nullable Supplier<String> label, final @GpuBuffer.Usage int usage, final ByteBuffer data) {
        long size = data.remaining();
        MemorySegment handle = MemorySegment.NULL;
        if (!WgpuNative.isNull(this.device) && size > 0L) {
            long wgpuUsage = WgpuFormat.toWgpuBufferUsage(usage) | WgpuConstants.BUFFER_USAGE_COPY_DST;
            handle = this.nativeApi.createBuffer(this.device, wgpuUsage, size);
            if (!WgpuNative.isNull(handle)) {
                this.uploadBufferSlice(handle, 0L, data);
            }
        }
        return new WgpuBuffer(this, label, usage, data, handle);
    }

    @Override
    public List<String> getLastDebugMessages() {
        synchronized (this.debugMessages) {
            List<String> copy = List.copyOf(this.debugMessages);
            this.debugMessages.clear();
            return copy;
        }
    }

    @Override
    public boolean isDebuggingEnabled() {
        return this.debugOptions.useValidationLayers();
    }

    @Override
    public BackendRenderPipeline.Pending compilePipeline(final CompiledRenderPipeline.CreateInfo pipelineCreateInfo) {
        return () -> {
            MemorySegment vsModule = MemorySegment.NULL;
            MemorySegment fsModule = MemorySegment.NULL;
            String vsSource = null;
            String fsSource = null;

            String pipelineName = String.valueOf(pipelineCreateInfo.name());
            float alphaCutout = 0.0F;
            if (pipelineName.contains("terrain_cutout")) {
                alphaCutout = 0.5F;
            } else if (pipelineName.contains("terrain_translucent")) {
                alphaCutout = 0.1F;
            } else if (pipelineName.contains("entity_cutout") || pipelineName.contains("item_cutout")) {
                alphaCutout = 0.1F;
            }

            boolean isMultiDrawTerrain = pipelineName.contains("_multi_draw") && pipelineName.contains("terrain");
            for (SpvModule shader : pipelineCreateInfo.shaders()) {
                if (shader.type() == ShaderType.VERTEX) {
                    if (isMultiDrawTerrain && String.valueOf(shader.name()).contains("terrain")) {
                        String rel = "core/terrain_multidraw.vsh.wgsl";
                        vsModule = this.shaderLibrary.getOrCompileByRelativePath(this.device, rel, shader.name());
                        vsSource = this.shaderLibrary.loadSourceByRelativePath(rel, shader.name());
                    } else {
                        vsModule = this.shaderLibrary.getOrCompile(this.device, shader);
                        vsSource = this.shaderLibrary.loadSource(shader);
                    }
                } else if (shader.type() == ShaderType.FRAGMENT) {
                    fsModule = alphaCutout > 0.0F
                        ? this.shaderLibrary.getOrCompileWithAlphaCutout(this.device, shader, alphaCutout)
                        : this.shaderLibrary.getOrCompile(this.device, shader);
                    fsSource = this.shaderLibrary.loadSource(shader);
                }
            }

            MemorySegment bindGroupLayout = MemorySegment.NULL;
            MemorySegment pipelineLayout = MemorySegment.NULL;
            MemorySegment pipelineHandle = MemorySegment.NULL;
            List<WgpuNative.BindGroupLayoutEntryDesc> bglEntries = List.of();
            if (!WgpuNative.isNull(this.device) && !WgpuNative.isNull(vsModule)) {
                bglEntries = WgpuShaderLibrary.extractGroup0Bindings(vsSource, fsSource);
                if (bglEntries.isEmpty()) {
                    bglEntries = buildBindGroupLayoutEntries(pipelineCreateInfo);
                }
                if (!bglEntries.isEmpty()) {
                    bglEntries = promoteDynamicUniforms(bglEntries);
                    bindGroupLayout = this.nativeApi.createBindGroupLayout(this.device, bglEntries);
                    if (!WgpuNative.isNull(bindGroupLayout)) {
                        pipelineLayout = this.nativeApi.createPipelineLayout(this.device, bindGroupLayout);
                    }
                }

                List<WgpuNative.VertexBufferDesc> vertexBuffers = buildVertexBufferDescs(pipelineCreateInfo);
                List<WgpuNative.ColorTargetDesc> colorTargets = buildColorTargetDescs(pipelineCreateInfo);
                int topology = WgpuFormat.toWgpuPrimitiveTopology(pipelineCreateInfo.primitiveTopology());
                WgpuNative.DepthStencilDesc depthStencil = buildDepthStencilDesc(pipelineCreateInfo, topology);
                int cullMode = WgpuFormat.toWgpuCullMode(pipelineCreateInfo.cull());

                if (!colorTargets.isEmpty() || depthStencil != null) {
                    pipelineHandle = this.nativeApi.createRenderPipeline(
                        this.device,
                        vsModule,
                        fsModule,
                        "vs_main",
                        "fs_main",
                        vertexBuffers,
                        topology,
                        WgpuConstants.FRONT_FACE_CW,
                        cullMode,
                        colorTargets,
                        depthStencil,
                        pipelineLayout
                    );
                }
                if (!WgpuNative.isNull(pipelineHandle)) {
                    LOGGER.info(
                        "Created WGPURenderPipeline '{}' -> handle 0x{} (vb={}, color={}, depth={}, uniforms={})",
                        pipelineCreateInfo.name(),
                        Long.toHexString(pipelineHandle.address()),
                        vertexBuffers.size(),
                        colorTargets.size(),
                        depthStencil != null,
                        bglEntries.size()
                    );
                } else {
                    LOGGER.debug(
                        "WGPURenderPipeline creation returned null for '{}' (uniforms={})",
                        pipelineCreateInfo.name(),
                        bglEntries.size()
                    );
                }
            }

            return new WgpuRenderPipeline(this, pipelineCreateInfo, pipelineHandle, bindGroupLayout, pipelineLayout, bglEntries, vsModule, fsModule);
        };
    }

    private static final int MAX_DYNAMIC_UNIFORM_BUFFERS = 8;

    private static List<WgpuNative.BindGroupLayoutEntryDesc> promoteDynamicUniforms(final List<WgpuNative.BindGroupLayoutEntryDesc> entries) {
        int dynCount = 0;
        List<WgpuNative.BindGroupLayoutEntryDesc> result = null;
        for (int i = 0; i < entries.size(); i++) {
            WgpuNative.BindGroupLayoutEntryDesc e = entries.get(i);
            if (e.kind() == WgpuNative.BindGroupLayoutEntryDesc.KIND_UNIFORM_BUFFER
                && !e.hasDynamicOffset()
                && dynCount < MAX_DYNAMIC_UNIFORM_BUFFERS) {
                if (result == null) {
                    result = new ArrayList<>(entries);
                }
                result.set(i, new WgpuNative.BindGroupLayoutEntryDesc(e.binding(), e.visibility(), e.kind(), e.viewDimension(), true));
                dynCount++;
            }
        }
        return result != null ? result : entries;
    }

    private static List<WgpuNative.BindGroupLayoutEntryDesc> buildBindGroupLayoutEntries(final CompiledRenderPipeline.CreateInfo info) {
        List<CompiledRenderPipeline.CreateInfo.Uniform> uniforms = info.uniforms();
        if (uniforms == null || uniforms.isEmpty()) {
            return List.of();
        }
        long visibility = WgpuConstants.SHADER_STAGE_VERTEX | WgpuConstants.SHADER_STAGE_FRAGMENT;
        Set<Integer> usedBindings = new HashSet<>();
        List<WgpuNative.BindGroupLayoutEntryDesc> entries = new ArrayList<>();
        for (CompiledRenderPipeline.CreateInfo.Uniform u : uniforms) {
            int binding = u.binding();
            if (u.type() == UniformType.UNIFORM_BUFFER) {
                if (usedBindings.add(binding)) {
                    entries.add(new WgpuNative.BindGroupLayoutEntryDesc(
                        binding, visibility, WgpuNative.BindGroupLayoutEntryDesc.KIND_UNIFORM_BUFFER, WgpuConstants.TEXTURE_VIEW_DIMENSION_UNDEFINED
                    ));
                }
            } else if (u.type() == UniformType.TEXEL_BUFFER) {
                if (usedBindings.add(binding)) {
                    entries.add(new WgpuNative.BindGroupLayoutEntryDesc(
                        binding, visibility, WgpuNative.BindGroupLayoutEntryDesc.KIND_STORAGE_BUFFER, WgpuConstants.TEXTURE_VIEW_DIMENSION_UNDEFINED
                    ));
                }
            } else if (u.type() == UniformType.INPUT_ATTACHMENT) {
                if (usedBindings.add(binding)) {
                    entries.add(new WgpuNative.BindGroupLayoutEntryDesc(
                        binding, WgpuConstants.SHADER_STAGE_FRAGMENT, WgpuNative.BindGroupLayoutEntryDesc.KIND_TEXTURE, WgpuConstants.TEXTURE_VIEW_DIMENSION_2D
                    ));
                }
            } else if (u.type() == UniformType.COMBINED_IMAGE_SAMPLER) {
                if (usedBindings.add(binding)) {
                    entries.add(new WgpuNative.BindGroupLayoutEntryDesc(
                        binding, visibility, WgpuNative.BindGroupLayoutEntryDesc.KIND_TEXTURE, WgpuConstants.TEXTURE_VIEW_DIMENSION_2D
                    ));
                }
                int samplerBinding = binding + 1;
                if (usedBindings.add(samplerBinding)) {
                    entries.add(new WgpuNative.BindGroupLayoutEntryDesc(
                        samplerBinding, visibility, WgpuNative.BindGroupLayoutEntryDesc.KIND_SAMPLER, WgpuConstants.TEXTURE_VIEW_DIMENSION_UNDEFINED
                    ));
                }
            }
        }
        return entries;
    }

    private static List<WgpuNative.VertexBufferDesc> buildVertexBufferDescs(final CompiledRenderPipeline.CreateInfo info) {
        List<CompiledRenderPipeline.CreateInfo.VertexBuffer> rawBuffers = info.vertexBuffers();
        List<CompiledRenderPipeline.CreateInfo.AttribBinding> rawAttribs = info.attribBindings();
        if (rawBuffers.isEmpty()) {
            return List.of();
        }
        int maxSlot = -1;
        for (CompiledRenderPipeline.CreateInfo.VertexBuffer vb : rawBuffers) {
            maxSlot = Math.max(maxSlot, vb.bufferSlot());
        }
        if (maxSlot < 0) {
            return List.of();
        }
        List<WgpuNative.VertexBufferDesc> result = new ArrayList<>(Collections.nCopies(maxSlot + 1, null));
        for (CompiledRenderPipeline.CreateInfo.VertexBuffer vb : rawBuffers) {
            List<WgpuNative.VertexAttribDesc> attrs = new ArrayList<>();
            for (CompiledRenderPipeline.CreateInfo.AttribBinding ab : rawAttribs) {
                if (ab.bufferSlot() == vb.bufferSlot()) {
                    attrs.add(new WgpuNative.VertexAttribDesc(
                        ab.location(),
                        ab.offset(),
                        WgpuFormat.toWgpuVertexFormat(ab.format())
                    ));
                }
            }
            int stepMode = vb.stepRate() > 0
                ? WgpuConstants.VERTEX_STEP_MODE_INSTANCE
                : WgpuConstants.VERTEX_STEP_MODE_VERTEX;
            result.set(vb.bufferSlot(), new WgpuNative.VertexBufferDesc(stepMode, vb.stride(), attrs));
        }
        return result;
    }

    private static List<WgpuNative.ColorTargetDesc> buildColorTargetDescs(final CompiledRenderPipeline.CreateInfo info) {
        RenderPassLayout.Subpass subpass = info.subpass();
        if (subpass == null) {
            return List.of();
        }
        List<GpuFormat> attachmentFormats = subpass.renderPassLayout().attachmentFormats();
        List<ColorTargetState> colorStates = info.colorTargetStates();
        int count = subpass.colorAttachments().size();
        List<WgpuNative.ColorTargetDesc> result = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int attachmentIdx = subpass.colorAttachments().getByte(i);
            if (attachmentIdx < 0 || attachmentIdx >= attachmentFormats.size()) {
                continue;
            }
            int wgpuFormat = WgpuFormat.toWgpuTextureFormat(attachmentFormats.get(attachmentIdx));
            ColorTargetState state = i < colorStates.size() ? colorStates.get(i) : null;
            WgpuNative.BlendStateDesc blendDesc = null;
            long writeMask = WgpuConstants.COLOR_WRITE_MASK_ALL;
            if (state != null) {
                writeMask = state.writeMask();
                if (state.blendFunction().isPresent() && writeMask != WgpuConstants.COLOR_WRITE_MASK_NONE && isBlendableFormat(wgpuFormat)) {
                    BlendFunction bf = state.blendFunction().get();
                    BlendEquation c = bf.color();
                    BlendEquation a = bf.alpha();
                    blendDesc = new WgpuNative.BlendStateDesc(
                        new WgpuNative.BlendComponentDesc(
                            WgpuFormat.toWgpuBlendOp(c.op()),
                            WgpuFormat.toWgpuBlendFactor(c.sourceFactor()),
                            WgpuFormat.toWgpuBlendFactor(c.destFactor())
                        ),
                        new WgpuNative.BlendComponentDesc(
                            WgpuFormat.toWgpuBlendOp(a.op()),
                            WgpuFormat.toWgpuBlendFactor(a.sourceFactor()),
                            WgpuFormat.toWgpuBlendFactor(a.destFactor())
                        )
                    );
                }
            }
            result.add(new WgpuNative.ColorTargetDesc(wgpuFormat, blendDesc, writeMask));
        }
        return result;
    }

    private static boolean isBlendableFormat(final int wgpuFormat) {
        return switch (wgpuFormat) {
            case WgpuConstants.TEXTURE_FORMAT_R32_FLOAT,
                 WgpuConstants.TEXTURE_FORMAT_RG32_FLOAT,
                 WgpuConstants.TEXTURE_FORMAT_RGBA32_FLOAT,
                 WgpuConstants.TEXTURE_FORMAT_R8_UINT,
                 WgpuConstants.TEXTURE_FORMAT_R8_SINT,
                 WgpuConstants.TEXTURE_FORMAT_RG8_UINT,
                 WgpuConstants.TEXTURE_FORMAT_RG8_SINT,
                 WgpuConstants.TEXTURE_FORMAT_RGBA8_UINT,
                 WgpuConstants.TEXTURE_FORMAT_RGBA8_SINT,
                 WgpuConstants.TEXTURE_FORMAT_R16_UINT,
                 WgpuConstants.TEXTURE_FORMAT_R16_SINT,
                 WgpuConstants.TEXTURE_FORMAT_RG16_UINT,
                 WgpuConstants.TEXTURE_FORMAT_RG16_SINT,
                 WgpuConstants.TEXTURE_FORMAT_RGBA16_UINT,
                 WgpuConstants.TEXTURE_FORMAT_RGBA16_SINT,
                 WgpuConstants.TEXTURE_FORMAT_R32_UINT,
                 WgpuConstants.TEXTURE_FORMAT_R32_SINT,
                 WgpuConstants.TEXTURE_FORMAT_RG32_UINT,
                 WgpuConstants.TEXTURE_FORMAT_RG32_SINT,
                 WgpuConstants.TEXTURE_FORMAT_RGBA32_UINT,
                 WgpuConstants.TEXTURE_FORMAT_RGBA32_SINT,
                 WgpuConstants.TEXTURE_FORMAT_RGB10A2_UINT -> false;
            default -> true;
        };
    }

    private static WgpuNative.@Nullable DepthStencilDesc buildDepthStencilDesc(final CompiledRenderPipeline.CreateInfo info, final int topology) {
        RenderPassLayout.Subpass subpass = info.subpass();
        if (subpass == null) {
            return null;
        }
        int depthIdx = subpass.depthStencilAttachment();
        List<GpuFormat> attachmentFormats = subpass.renderPassLayout().attachmentFormats();
        if (depthIdx < 0 || depthIdx >= attachmentFormats.size()) {
            return null;
        }
        int wgpuFormat = WgpuFormat.toWgpuTextureFormat(attachmentFormats.get(depthIdx));
        if (!isDepthStencilFormat(wgpuFormat)) {
            return null;
        }
        DepthStencilState ds = info.depthStencilState();
        if (ds == null) {
            // WebGPU requires a matching depthStencil state whenever the render pass has a depth attachment.
            return new WgpuNative.DepthStencilDesc(
                wgpuFormat,
                false,
                WgpuConstants.COMPARE_ALWAYS,
                0,
                0.0F
            );
        }
        boolean isTriangleTopology = topology == WgpuConstants.PRIMITIVE_TRIANGLE_LIST
            || topology == WgpuConstants.PRIMITIVE_TRIANGLE_STRIP;
        int depthBias = isTriangleTopology ? Math.round(ds.depthBiasConstant()) : 0;
        float depthBiasSlope = (isTriangleTopology && Float.isFinite(ds.depthBiasScaleFactor())) ? ds.depthBiasScaleFactor() : 0.0F;
        return new WgpuNative.DepthStencilDesc(
            wgpuFormat,
            ds.writeDepth(),
            WgpuFormat.toWgpuCompareFunction(ds.depthTest()),
            depthBias,
            depthBiasSlope
        );
    }

    private static boolean isDepthStencilFormat(final int wgpuFormat) {
        return switch (wgpuFormat) {
            case WgpuConstants.TEXTURE_FORMAT_STENCIL8,
                 WgpuConstants.TEXTURE_FORMAT_DEPTH16_UNORM,
                 WgpuConstants.TEXTURE_FORMAT_DEPTH24_PLUS,
                 WgpuConstants.TEXTURE_FORMAT_DEPTH24_PLUS_STENCIL8,
                 WgpuConstants.TEXTURE_FORMAT_DEPTH32_FLOAT,
                 WgpuConstants.TEXTURE_FORMAT_DEPTH32_FLOAT_STENCIL8 -> true;
            default -> false;
        };
    }

    @Override
    public GpuQueryPool createTimestampQueryPool(final int size) {
        return new WgpuQueryPool(this, size, MemorySegment.NULL);
    }

    @Override
    public long getTimestampCalibrationOffset() {
        return 0L;
    }

    @Override
    public DeviceInfo getDeviceInfo() {
        return this.deviceInfo;
    }

    @Override
    public void close() {
        if (!this.closed) {
            this.closed = true;
            WgpuRenderPass.clearBindGroupCache(this);
            this.shaderLibrary.closeAll();
            if (!WgpuNative.isNull(this.defaultSampler)) {
                this.nativeApi.samplerRelease(this.defaultSampler);
                this.defaultSampler = MemorySegment.NULL;
            }
            this.nativeApi.queueRelease(this.queue);
            this.nativeApi.deviceRelease(this.device);
            this.nativeApi.adapterRelease(this.adapter);
            this.nativeApi.instanceRelease(this.instance);
            LOGGER.info("Closed WebGPU device");
        }
    }
}