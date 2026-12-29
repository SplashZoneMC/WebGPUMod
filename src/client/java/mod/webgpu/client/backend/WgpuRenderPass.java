package mod.webgpu.client.backend;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.GpuQueryPool;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.backend.api.BackendRenderPipeline;
import com.mojang.renderpearl.backend.api.RenderPassBackend;
import java.lang.foreign.MemorySegment;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import mod.webgpu.client.config.WebGpuConfig;
import mod.webgpu.client.nativeapi.WgpuNative;
import org.jspecify.annotations.Nullable;
import org.lwjgl.PointerBuffer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * WebGPU-backed RenderPassBackend implementation forwarding commands to a native WGPURenderPassEncoder.
 * Uses precomputed pipeline binding plans, cached wrapper reflection, immediate bind group release
 * (keeping only the active group alive), redundant state filtering, and real drawIndexedIndirect /
 * multiDrawIndexed implementations.
 */
public final class WgpuRenderPass implements RenderPassBackend {
    private static final Logger LOGGER = LoggerFactory.getLogger("WebGPUMod/RenderPass");
    private static final Set<String> LOGGED_INCOMPLETE = ConcurrentHashMap.newKeySet();
    private static final Set<String> LOGGED_DRAW = ConcurrentHashMap.newKeySet();
    private static final Set<WgpuRenderPipeline> LOGGED_DRAW_PIPELINES_IDX = ConcurrentHashMap.newKeySet();
    private static final Set<WgpuRenderPipeline> LOGGED_DRAW_PIPELINES_ARR = ConcurrentHashMap.newKeySet();

    private static final Map<WgpuRenderPipeline, BindingPlan[]> PIPELINE_PLANS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Field[]> WRAPPER_FIELDS = new ConcurrentHashMap<>();
    private static final java.util.regex.Pattern WGSL_BINDING = java.util.regex.Pattern.compile(
        "@group\\s*\\(\\s*0\\s*\\)\\s*@binding\\s*\\(\\s*(\\d+)\\s*\\)\\s*var\\s*(?:<[^>]*>)?\\s*(\\w+)\\s*:\\s*(\\w+)"
    );

    private static int statPass, statNullPass, statDraw, statNotReady, statNoBind, statMulti;
    private static int statBgCreate, statBgSkip, statBgEvict;
    private static long statTime;

    private final WgpuDevice device;
    private final RenderPassDescriptor descriptor;
    private MemorySegment nativePass;
    private final int passWidth;
    private final int passHeight;

    private static final int FAST_UNIFORM_SLOTS = 32;
    private static final int MAX_VERTEX_SLOTS = 8;

    private final Object[] uniformSlots = new Object[FAST_UNIFORM_SLOTS];
    private @Nullable Map<Integer, @Nullable Object> extraUniforms;
    private @Nullable WgpuRenderPipeline currentPipeline;
    private @Nullable BindingPlan[] currentPlan;
    private boolean currentPipelineLoggedIdx;
    private boolean currentPipelineLoggedArr;
    private @Nullable GpuBuffer currentIndexBuffer;
    private @Nullable IndexType currentIndexType;
    private MemorySegment lastBoundPipelineHandle = MemorySegment.NULL;
    private MemorySegment lastBoundIndexHandle = MemorySegment.NULL;
    private @Nullable IndexType lastBoundIndexType;

    // Per-slot vertex buffer cache to skip redundant FFM calls
    private final long[] lastVbAddr = new long[MAX_VERTEX_SLOTS];
    private final long[] lastVbOffset = new long[MAX_VERTEX_SLOTS];
    private final long[] lastVbLength = new long[MAX_VERTEX_SLOTS];

    // Viewport & scissor cache to skip redundant FFM calls
    private int lastVpX = -1, lastVpY = -1, lastVpW = -1, lastVpH = -1;
    private int lastScX = -1, lastScY = -1, lastScW = -1, lastScH = -1;

    // Reusable scratch arrays for zero-allocation bind group creation & dynamic uniform offsets
    private int[] bgBindings = new int[16];
    private MemorySegment[] bgBuffers = new MemorySegment[16];
    private long[] bgOffsets = new long[16];
    private long[] bgSizes = new long[16];
    private MemorySegment[] bgSamplers = new MemorySegment[16];
    private MemorySegment[] bgTexViews = new MemorySegment[16];
    private int[] bgDynOffsets = new int[16];

    // Snapshot of the currently alive lastBindGroup so dynamic offset changes never recreate it
    private int lastBgEntryCount;
    private long[] lastBgHandles = new long[16];
    private long[] lastBgSizes = new long[16];
    private int lastBgDynCount;
    private int[] lastBgDynOffsets = new int[16];

    // 4096-slot (1024 sets x 4-way) cross-pass bind group cache (zero allocation on hit).
    private static final int BG_CACHE_WAYS = 4;
    private static final int BG_CACHE_SETS = 1024;
    private static final int BG_CACHE_SET_MASK = BG_CACHE_SETS - 1;
    private static final int BG_CACHE_SIZE = BG_CACHE_SETS * BG_CACHE_WAYS;
    private static final CachedBindGroup[] BG_CACHE = new CachedBindGroup[BG_CACHE_SIZE];
    private static final int[] BG_CACHE_VICTIM = new int[BG_CACHE_SETS];

    private static final class CachedBindGroup {
        MemorySegment handle = MemorySegment.NULL;
        long layoutAddr;
        int count;
        int dynCount;
        long[] handles = new long[16];
        long[] sizes = new long[16];

        boolean matches(
            final long layoutAddr,
            final int count,
            final int dynCount,
            final MemorySegment[] buffers,
            final MemorySegment[] texViews,
            final MemorySegment[] samplers,
            final long[] sizes
        ) {
            if (WgpuNative.isNull(this.handle) || this.layoutAddr != layoutAddr
                || this.count != count || this.dynCount != dynCount) {
                return false;
            }
            for (int i = 0; i < count; i++) {
                long addr = !WgpuNative.isNull(buffers[i]) ? buffers[i].address()
                    : (!WgpuNative.isNull(texViews[i]) ? texViews[i].address() : samplers[i].address());
                if (addr != this.handles[i] || sizes[i] != this.sizes[i]) {
                    return false;
                }
            }
            return true;
        }

        void set(
            final MemorySegment handle,
            final long layoutAddr,
            final int count,
            final int dynCount,
            final MemorySegment[] buffers,
            final MemorySegment[] texViews,
            final MemorySegment[] samplers,
            final long[] sizes
        ) {
            if (count > this.handles.length) {
                this.handles = new long[count];
                this.sizes = new long[count];
            }
            this.handle = handle;
            this.layoutAddr = layoutAddr;
            this.count = count;
            this.dynCount = dynCount;
            for (int i = 0; i < count; i++) {
                this.handles[i] = !WgpuNative.isNull(buffers[i]) ? buffers[i].address()
                    : (!WgpuNative.isNull(texViews[i]) ? texViews[i].address() : samplers[i].address());
                this.sizes[i] = sizes[i];
            }
        }
    }

    public static void clearBindGroupCache(final @Nullable WgpuDevice device) {
        for (int i = 0; i < BG_CACHE_SIZE; i++) {
            CachedBindGroup entry = BG_CACHE[i];
            if (entry != null && !WgpuNative.isNull(entry.handle)) {
                if (device != null) {
                    device.releaseBindGroupHandle(entry.handle);
                }
                entry.handle = MemorySegment.NULL;
            }
        }
    }

    private static long mix64(long x) {
        x = (x ^ (x >>> 30)) * 0xbf58476d1ce4e5b9L;
        x = (x ^ (x >>> 27)) * 0x94d049bb133111ebL;
        return x ^ (x >>> 31);
    }

    private boolean bindGroupDirty = true;
    private MemorySegment lastBindGroup = MemorySegment.NULL;
    private long lastBgLayoutAddr;
    private boolean lastBindGroupFromCache;
    private long lastNativeBoundBgAddr;
    private int lastNativeBoundDynCount = -1;
    private final int[] lastNativeBoundDynOffsets = new int[16];
    private final boolean reuseActiveBindGroup;

    public WgpuRenderPass(final RenderPassDescriptor descriptor) {
        this(null, descriptor, MemorySegment.NULL);
    }

    public WgpuRenderPass(final @Nullable WgpuDevice device, final RenderPassDescriptor descriptor, final MemorySegment nativePass) {
        this.device = device;
        this.descriptor = descriptor;
        this.nativePass = nativePass;
        this.reuseActiveBindGroup = WebGpuConfig.isBindGroupCache();
        int w = 0;
        int h = 0;
        if (descriptor != null && descriptor.attachments() != null) {
            for (RenderPassDescriptor.Attachment att : descriptor.attachments()) {
                if (att.textureView() != null && att.textureView().texture() != null) {
                    w = att.textureView().texture().getWidth(att.textureView().baseMipLevel());
                    h = att.textureView().texture().getHeight(att.textureView().baseMipLevel());
                    if (w > 0 && h > 0) {
                        break;
                    }
                }
            }
        }
        this.passWidth = w;
        this.passHeight = h;
    }

    public RenderPassDescriptor descriptor() {
        return this.descriptor;
    }

    public @Nullable WgpuRenderPipeline currentPipeline() {
        return this.currentPipeline;
    }

    public Map<Integer, @Nullable Object> boundUniforms() {
        Map<Integer, @Nullable Object> map = new HashMap<>();
        for (int i = 0; i < FAST_UNIFORM_SLOTS; i++) {
            if (this.uniformSlots[i] != null) {
                map.put(i, this.uniformSlots[i]);
            }
        }
        if (this.extraUniforms != null) {
            map.putAll(this.extraUniforms);
        }
        return map;
    }

    private @Nullable Object getUniform(final int index) {
        if (index >= 0 && index < FAST_UNIFORM_SLOTS) {
            return this.uniformSlots[index];
        }
        return this.extraUniforms != null ? this.extraUniforms.get(index) : null;
    }

    private void ensureBgScratch(final int count) {
        if (count > this.bgBindings.length) {
            int newCap = Math.max(count, this.bgBindings.length * 2);
            this.bgBindings = new int[newCap];
            this.bgBuffers = new MemorySegment[newCap];
            this.bgOffsets = new long[newCap];
            this.bgSizes = new long[newCap];
            this.bgSamplers = new MemorySegment[newCap];
            this.bgTexViews = new MemorySegment[newCap];
            this.bgDynOffsets = new int[newCap];
            this.lastBgHandles = new long[newCap];
            this.lastBgSizes = new long[newCap];
            this.lastBgDynOffsets = new int[newCap];
        }
    }

    public void endNativePass() {
        statPass++;
        if (WgpuNative.isNull(this.nativePass)) {
            statNullPass++;
        }
        if (System.currentTimeMillis() - statTime > 3000L) {
            statTime = System.currentTimeMillis();
            LOGGER.info("STATS pass={} nullPass={} draw={} notReady={} noBind={} multiOrIndirect={} bgCreate={} bgSkip={} bgEvict={}",
                statPass, statNullPass, statDraw, statNotReady, statNoBind, statMulti, statBgCreate, statBgSkip, statBgEvict);
            statPass = statNullPass = statDraw = statNotReady = statNoBind = statMulti = 0;
            statBgCreate = statBgSkip = statBgEvict = 0;
        }
        if (this.device != null && !WgpuNative.isNull(this.nativePass)) {
            WgpuNative api = this.device.nativeApi();
            api.renderPassEncoderEnd(this.nativePass);
            api.renderPassEncoderRelease(this.nativePass);
            this.nativePass = MemorySegment.NULL;
        }
        this.lastNativeBoundBgAddr = 0L;
        this.lastNativeBoundDynCount = -1;
        releaseLastBindGroup();
    }

    private void bindGroupIfChanged(final WgpuNative api, final MemorySegment bg, final int dynCount) {
        long addr = bg.address();
        if (addr == this.lastNativeBoundBgAddr && dynCount == this.lastNativeBoundDynCount) {
            boolean same = true;
            for (int i = 0; i < dynCount; i++) {
                if (this.bgDynOffsets[i] != this.lastNativeBoundDynOffsets[i]) {
                    same = false;
                    break;
                }
            }
            if (same) {
                return;
            }
        }
        api.renderPassSetBindGroup(this.nativePass, 0, bg, dynCount, this.bgDynOffsets);
        this.lastNativeBoundBgAddr = addr;
        this.lastNativeBoundDynCount = dynCount;
        if (dynCount > 0) {
            System.arraycopy(this.bgDynOffsets, 0, this.lastNativeBoundDynOffsets, 0, dynCount);
        }
    }

    private void releaseLastBindGroup() {
        if (this.device != null && !WgpuNative.isNull(this.lastBindGroup) && !this.lastBindGroupFromCache) {
            this.device.releaseBindGroupHandle(this.lastBindGroup);
        }
        this.lastBindGroup = MemorySegment.NULL;
        this.lastBindGroupFromCache = false;
        this.lastBgLayoutAddr = 0L;
        this.lastBgEntryCount = 0;
        this.lastBgDynCount = 0;
        this.bindGroupDirty = true;
    }

    private static final class BindingPlan {
        final int binding;
        final int kind;
        final int uniformSlot; // -1 if unmatched
        final boolean hasDynamicOffset;
        final String wgslName;
        final String wgslType;

        BindingPlan(
            final int binding,
            final int kind,
            final int uniformSlot,
            final boolean hasDynamicOffset,
            final String wgslName,
            final String wgslType
        ) {
            this.binding = binding;
            this.kind = kind;
            this.uniformSlot = uniformSlot;
            this.hasDynamicOffset = hasDynamicOffset;
            this.wgslName = wgslName;
            this.wgslType = wgslType;
        }
    }

    private static BindingPlan[] getOrBuildPlan(final WgpuRenderPipeline pipeline) {
        return PIPELINE_PLANS.computeIfAbsent(pipeline, p -> {
            Map<Integer, String[]> names = readWgslNames(p);
            Map<String, Integer> nameToSlot = new HashMap<>();
            for (CompiledRenderPipeline.CreateInfo.Uniform uniform : p.createInfo().uniforms()) {
                nameToSlot.put(String.valueOf(uniform.name()), uniform.binding());
            }
            List<WgpuNative.BindGroupLayoutEntryDesc> expectedList = p.bindGroupLayoutEntries();
            BindingPlan[] plans = new BindingPlan[expectedList.size()];
            for (int i = 0; i < expectedList.size(); i++) {
                WgpuNative.BindGroupLayoutEntryDesc expected = expectedList.get(i);
                int binding = expected.binding();
                int kind = expected.kind();
                String[] wgsl = names.getOrDefault(binding, new String[]{"?", "?"});
                String key = wgsl[0];
                if (kind == WgpuNative.BindGroupLayoutEntryDesc.KIND_SAMPLER && key.endsWith("Sampler")) {
                    key = key.substring(0, key.length() - "Sampler".length());
                }
                Integer slot = nameToSlot.get(key);
                if (slot == null) {
                    slot = nameToSlot.get(wgsl[1]);
                }
                boolean dyn = kind == WgpuNative.BindGroupLayoutEntryDesc.KIND_UNIFORM_BUFFER && expected.hasDynamicOffset();
                plans[i] = new BindingPlan(binding, kind, slot != null ? slot : -1, dyn, wgsl[0], wgsl[1]);
            }
            return plans;
        });
    }

    private static Field[] getWrapperFields(final Class<?> cls) {
        return WRAPPER_FIELDS.computeIfAbsent(cls, c -> {
            List<Field> list = new ArrayList<>();
            for (Field field : c.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers())) {
                    try {
                        field.setAccessible(true);
                        list.add(field);
                    } catch (RuntimeException ex) {
                        LOGGER.warn("Cannot access field {}", field.getName(), ex);
                    }
                }
            }
            return list.toArray(new Field[0]);
        });
    }

    private static @Nullable WgpuTextureView extractTextureView(final @Nullable Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof WgpuTextureView view) {
            return (!view.isClosed() && !WgpuNative.isNull(view.nativeHandle())) ? view : null;
        }
        WgpuTextureView found = null;
        for (Field field : getWrapperFields(value.getClass())) {
            try {
                Object part = field.get(value);
                if (part instanceof WgpuTextureView view && !view.isClosed() && !WgpuNative.isNull(view.nativeHandle())) {
                    found = view;
                }
            } catch (IllegalAccessException | RuntimeException ex) {
                LOGGER.warn("Cannot read field {}", field.getName(), ex);
            }
        }
        return found;
    }

    private static MemorySegment extractSamplerHandle(final @Nullable Object value, final MemorySegment fallback) {
        if (value == null) {
            return fallback;
        }
        if (value instanceof WgpuSampler sampler) {
            return (!sampler.isClosed() && !WgpuNative.isNull(sampler.nativeHandle())) ? sampler.nativeHandle() : fallback;
        }
        MemorySegment found = fallback;
        for (Field field : getWrapperFields(value.getClass())) {
            try {
                Object part = field.get(value);
                if (part instanceof WgpuSampler sampler && !sampler.isClosed() && !WgpuNative.isNull(sampler.nativeHandle())) {
                    found = sampler.nativeHandle();
                }
            } catch (IllegalAccessException | RuntimeException ex) {
                LOGGER.warn("Cannot read field {}", field.getName(), ex);
            }
        }
        return found;
    }

    private int resolveBindGroupScratch(final WgpuDevice device) {
        if (this.currentPipeline == null) {
            return -1;
        }
        MemorySegment layout = this.currentPipeline.bindGroupLayout();
        if (WgpuNative.isNull(layout) || WgpuNative.isNull(device.nativeDevice())) {
            return -1;
        }
        BindingPlan[] plans = this.currentPlan != null ? this.currentPlan : getOrBuildPlan(this.currentPipeline);
        int count = plans.length;
        if (count == 0) {
            return 0;
        }
        ensureBgScratch(count);

        int dynIdx = 0;
        for (int i = 0; i < count; i++) {
            BindingPlan p = plans[i];
            Object value = p.uniformSlot >= 0 ? getUniform(p.uniformSlot) : null;
            int binding = p.binding;
            int kind = p.kind;

            this.bgBindings[i] = binding;
            this.bgBuffers[i] = MemorySegment.NULL;
            this.bgOffsets[i] = 0L;
            this.bgSizes[i] = 0L;
            this.bgSamplers[i] = MemorySegment.NULL;
            this.bgTexViews[i] = MemorySegment.NULL;

            boolean matched = false;
            if (kind == WgpuNative.BindGroupLayoutEntryDesc.KIND_UNIFORM_BUFFER
                || kind == WgpuNative.BindGroupLayoutEntryDesc.KIND_STORAGE_BUFFER) {
                WgpuBuffer buffer = null;
                long offset = 0L;
                long length = 0L;
                if (value instanceof GpuBufferSlice slice && slice.buffer() instanceof WgpuBuffer b) {
                    buffer = b;
                    offset = slice.offset();
                    length = slice.length();
                } else if (value instanceof WgpuBuffer b) {
                    buffer = b;
                    length = b.size();
                }
                if (buffer != null) {
                    long bound = (length + 15L) & ~15L;
                    boolean aligned = kind != WgpuNative.BindGroupLayoutEntryDesc.KIND_UNIFORM_BUFFER || offset % 256L == 0L;
                    if (!buffer.isClosed() && !WgpuNative.isNull(buffer.nativeHandle()) && length > 0L && aligned
                        && offset + bound <= ((buffer.size() + 15L) & ~15L)) {
                        this.bgBuffers[i] = buffer.nativeHandle();
                        if (p.hasDynamicOffset) {
                            // Bind group entry uses base offset 0; dynamic offset is passed to setBindGroup.
                            this.bgOffsets[i] = 0L;
                            this.bgDynOffsets[dynIdx++] = (int) offset;
                        } else {
                            this.bgOffsets[i] = offset;
                        }
                        this.bgSizes[i] = bound;
                        matched = true;
                    }
                }
            } else if (kind == WgpuNative.BindGroupLayoutEntryDesc.KIND_TEXTURE) {
                WgpuTextureView view = extractTextureView(value);
                if (view != null) {
                    this.bgTexViews[i] = view.nativeHandle();
                    matched = true;
                }
            } else {
                MemorySegment handle = extractSamplerHandle(value, device.defaultSampler());
                if (!WgpuNative.isNull(handle)) {
                    this.bgSamplers[i] = handle;
                    matched = true;
                }
            }

            if (!matched) {
                String name = String.valueOf(this.currentPipeline.createInfo().name());
                if (LOGGED_INCOMPLETE.add(name)) {
                    LOGGER.warn("Skipping draw for '{}': binding {} ({}: {}) unmatched, value={}, bound={}",
                        name, binding, p.wgslName, p.wgslType, value, describeBoundUniforms());
                }
                return -1;
            }
        }
        return (count << 8) | (dynIdx & 0xFF);
    }

    public MemorySegment buildBindGroup(final WgpuDevice device) {
        int packed = resolveBindGroupScratch(device);
        if (packed <= 0) {
            return MemorySegment.NULL;
        }
        int count = packed >>> 8;
        statBgCreate++;
        return device.nativeApi().createBindGroupDirect(
            device.nativeDevice(),
            this.currentPipeline.bindGroupLayout(),
            count,
            this.bgBindings,
            this.bgBuffers,
            this.bgOffsets,
            this.bgSizes,
            this.bgSamplers,
            this.bgTexViews
        );
    }

    private static Map<Integer, String[]> readWgslNames(final WgpuRenderPipeline pipeline) {
        Map<Integer, String[]> names = new HashMap<>();
        for (var shader : pipeline.createInfo().shaders()) {
            String path = WgpuShaderLibrary.resolveResourcePath(shader.name(), shader.type());
            String[] candidates = path.contains("/") ? new String[]{path} : new String[]{path, "core/" + path, "post/" + path};
            for (String candidate : candidates) {
                try (var in = WgpuRenderPass.class.getResourceAsStream("/assets/webgpumod/shaders/" + candidate)) {
                    if (in == null) {
                        continue;
                    }
                    var matcher = WGSL_BINDING.matcher(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
                    while (matcher.find()) {
                        names.put(Integer.parseInt(matcher.group(1)), new String[]{matcher.group(2), matcher.group(3)});
                    }
                    break;
                } catch (java.io.IOException e) {
                    LOGGER.warn("Cannot read WGSL {}", candidate, e);
                }
            }
        }
        return names;
    }

    private static WgpuNative.@Nullable BindGroupEntryDesc toBufferEntry(
        final int binding, final int kind, final @Nullable Object value
    ) {
        WgpuBuffer buffer;
        long offset = 0L;
        long length;
        if (value instanceof GpuBufferSlice slice && slice.buffer() instanceof WgpuBuffer b) {
            buffer = b;
            offset = slice.offset();
            length = slice.length();
        } else if (value instanceof WgpuBuffer b) {
            buffer = b;
            length = b.size();
        } else {
            return null;
        }
        long bound = (length + 15L) & ~15L;
        boolean aligned = kind != WgpuNative.BindGroupLayoutEntryDesc.KIND_UNIFORM_BUFFER || offset % 256L == 0L;
        if (buffer.isClosed() || WgpuNative.isNull(buffer.nativeHandle()) || length <= 0L || !aligned
            || offset + bound > ((buffer.size() + 15L) & ~15L)) {
            return null;
        }
        return new WgpuNative.BindGroupEntryDesc(
            binding, buffer.nativeHandle(), offset, bound, MemorySegment.NULL, MemorySegment.NULL);
    }

    private String describeBoundUniforms() {
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<Integer, @Nullable Object> e : new TreeMap<>(boundUniforms()).entrySet()) {
            if (!first) {
                sb.append(", ");
            }
            first = false;
            Object v = e.getValue();
            sb.append(e.getKey()).append('=').append(v == null ? "null" : v.getClass().getSimpleName());
            if (v instanceof GpuBufferSlice slice) {
                sb.append("[offset=").append(slice.offset()).append(", length=").append(slice.length());
                if (slice.buffer() instanceof WgpuBuffer buf) {
                    sb.append(", size=").append(buf.size()).append(", closed=").append(buf.isClosed());
                }
                sb.append(']');
            }
        }
        sb.append('}');
        return sb.toString();
    }

    private boolean bindGroupRequired() {
        return this.currentPipeline != null && !WgpuNative.isNull(this.currentPipeline.bindGroupLayout());
    }

    private boolean ensureCurrentBindGroupBound() {
        if (this.device == null || WgpuNative.isNull(this.nativePass) || this.currentPipeline == null) {
            return false;
        }
        if (!bindGroupRequired()) {
            return true;
        }
        if (this.reuseActiveBindGroup && !this.bindGroupDirty && !WgpuNative.isNull(this.lastBindGroup)) {
            statBgSkip++;
            return true;
        }

        int packed = resolveBindGroupScratch(this.device);
        if (packed <= 0) {
            return false;
        }
        int count = packed >>> 8;
        int dynCount = packed & 0xFF;

        long layoutAddr = this.currentPipeline.bindGroupLayout().address();

        // Fast 1-slot check: if the active bind group already holds the exact same resource handles and buffer sizes,
        // reuse it without touching the global cache (updating dynamic uniform offsets only when changed).
        boolean canReuse = this.reuseActiveBindGroup
            && !WgpuNative.isNull(this.lastBindGroup)
            && layoutAddr == this.lastBgLayoutAddr
            && count == this.lastBgEntryCount
            && dynCount == this.lastBgDynCount;
        if (canReuse) {
            for (int i = 0; i < count; i++) {
                long addr = !WgpuNative.isNull(this.bgBuffers[i]) ? this.bgBuffers[i].address()
                    : (!WgpuNative.isNull(this.bgTexViews[i]) ? this.bgTexViews[i].address() : this.bgSamplers[i].address());
                if (addr != this.lastBgHandles[i] || this.bgSizes[i] != this.lastBgSizes[i]) {
                    canReuse = false;
                    break;
                }
            }
        }

        WgpuNative api = this.device.nativeApi();
        if (canReuse) {
            boolean dynChanged = false;
            for (int i = 0; i < dynCount; i++) {
                if (this.bgDynOffsets[i] != this.lastBgDynOffsets[i]) {
                    dynChanged = true;
                    this.lastBgDynOffsets[i] = this.bgDynOffsets[i];
                }
            }
            if (dynChanged) {
                api.renderPassSetBindGroup(this.nativePass, 0, this.lastBindGroup, dynCount, this.bgDynOffsets);
            }
            statBgSkip++;
            this.bindGroupDirty = false;
            return true;
        }

        // 4096-slot (1024 sets x 4-way) zero-allocation cross-pass cache.
        if (this.reuseActiveBindGroup) {
            long h = mix64(layoutAddr ^ (((long) count << 16) | dynCount));
            for (int i = 0; i < count; i++) {
                long addr = !WgpuNative.isNull(this.bgBuffers[i]) ? this.bgBuffers[i].address()
                    : (!WgpuNative.isNull(this.bgTexViews[i]) ? this.bgTexViews[i].address() : this.bgSamplers[i].address());
                h = mix64(h ^ addr ^ (this.bgSizes[i] * 0x9e3779b97f4a7c15L));
            }
            int set = (int) ((h ^ (h >>> 32)) & BG_CACHE_SET_MASK);
            int base = set << 2;
            CachedBindGroup entry = null;
            int hitSlot = -1;
            for (int w = 0; w < BG_CACHE_WAYS; w++) {
                CachedBindGroup cand = BG_CACHE[base + w];
                if (cand != null && cand.matches(layoutAddr, count, dynCount, this.bgBuffers, this.bgTexViews, this.bgSamplers, this.bgSizes)) {
                    hitSlot = base + w;
                    entry = cand;
                    break;
                }
            }
            if (hitSlot >= 0) {
                releaseLastBindGroup();
                bindGroupIfChanged(api, entry.handle, dynCount);
                this.lastBindGroup = entry.handle;
                this.lastBindGroupFromCache = true;
                this.lastBgLayoutAddr = layoutAddr;
                this.lastBgEntryCount = count;
                this.lastBgDynCount = dynCount;
                System.arraycopy(entry.handles, 0, this.lastBgHandles, 0, count);
                System.arraycopy(entry.sizes, 0, this.lastBgSizes, 0, count);
                if (dynCount > 0) {
                    System.arraycopy(this.bgDynOffsets, 0, this.lastBgDynOffsets, 0, dynCount);
                }
                statBgSkip++;
                this.bindGroupDirty = false;
                return true;
            }

            releaseLastBindGroup();
            MemorySegment bg = api.createBindGroupDirect(
                this.device.nativeDevice(),
                this.currentPipeline.bindGroupLayout(),
                count,
                this.bgBindings,
                this.bgBuffers,
                this.bgOffsets,
                this.bgSizes,
                this.bgSamplers,
                this.bgTexViews
            );
            if (WgpuNative.isNull(bg)) {
                return false;
            }
            statBgCreate++;
            // Prefer an empty way; otherwise evict via per-set round-robin cursor.
            int slot = -1;
            for (int w = 0; w < BG_CACHE_WAYS; w++) {
                CachedBindGroup cand = BG_CACHE[base + w];
                if (cand == null || WgpuNative.isNull(cand.handle)) {
                    slot = base + w;
                    break;
                }
            }
            if (slot < 0) {
                int victim = (BG_CACHE_VICTIM[set]++) & (BG_CACHE_WAYS - 1);
                slot = base + victim;
                statBgEvict++;
            }
            entry = BG_CACHE[slot];
            if (entry != null && !WgpuNative.isNull(entry.handle)) {
                this.device.releaseBindGroupHandle(entry.handle);
            } else if (entry == null) {
                entry = new CachedBindGroup();
                BG_CACHE[slot] = entry;
            }
            entry.set(bg, layoutAddr, count, dynCount, this.bgBuffers, this.bgTexViews, this.bgSamplers, this.bgSizes);
            api.renderPassSetBindGroup(this.nativePass, 0, bg, dynCount, this.bgDynOffsets);
            this.lastBindGroup = bg;
            this.lastBindGroupFromCache = true;
            this.lastBgLayoutAddr = layoutAddr;
            this.lastBgEntryCount = count;
            this.lastBgDynCount = dynCount;
            for (int i = 0; i < count; i++) {
                this.lastBgHandles[i] = entry.handles[i];
                this.lastBgSizes[i] = entry.sizes[i];
            }
            for (int i = 0; i < dynCount; i++) {
                this.lastBgDynOffsets[i] = this.bgDynOffsets[i];
            }
            this.bindGroupDirty = false;
            return true;
        }

        releaseLastBindGroup();
        MemorySegment bg = api.createBindGroupDirect(
            this.device.nativeDevice(),
            this.currentPipeline.bindGroupLayout(),
            count,
            this.bgBindings,
            this.bgBuffers,
            this.bgOffsets,
            this.bgSizes,
            this.bgSamplers,
            this.bgTexViews
        );
        if (WgpuNative.isNull(bg)) {
            return false;
        }
        statBgCreate++;
        api.renderPassSetBindGroup(this.nativePass, 0, bg, dynCount, this.bgDynOffsets);
        this.lastBindGroup = bg;
        this.lastBindGroupFromCache = false;
        this.lastBgLayoutAddr = layoutAddr;
        this.lastBgEntryCount = count;
        this.lastBgDynCount = dynCount;
        for (int i = 0; i < count; i++) {
            this.lastBgHandles[i] = !WgpuNative.isNull(this.bgBuffers[i]) ? this.bgBuffers[i].address()
                : (!WgpuNative.isNull(this.bgTexViews[i]) ? this.bgTexViews[i].address() : this.bgSamplers[i].address());
            this.lastBgSizes[i] = this.bgSizes[i];
        }
        for (int i = 0; i < dynCount; i++) {
            this.lastBgDynOffsets[i] = this.bgDynOffsets[i];
        }
        this.bindGroupDirty = false;
        return true;
    }

    private boolean canDrawNative() {
        return this.device != null
            && !WgpuNative.isNull(this.nativePass)
            && this.currentPipeline != null
            && !WgpuNative.isNull(this.currentPipeline.nativeHandle());
    }

    @Override
    public void nextSubpass() {
    }

    @Override
    public void pushDebugGroup(final Supplier<String> label) {
    }

    @Override
    public void popDebugGroup() {
    }

    @Override
    public void setPipeline(final BackendRenderPipeline pipeline) {
        WgpuRenderPipeline wp = (WgpuRenderPipeline) pipeline;
        if (this.currentPipeline != wp) {
            this.currentPipeline = wp;
            this.currentPlan = getOrBuildPlan(wp);
            this.currentPipelineLoggedIdx = true;
            this.currentPipelineLoggedArr = true;
            releaseLastBindGroup();
        }
        if (canDrawNative()) {
            MemorySegment handle = this.currentPipeline.nativeHandle();
            if (handle.address() != this.lastBoundPipelineHandle.address()) {
                this.device.nativeApi().renderPassSetPipeline(this.nativePass, handle);
                this.lastBoundPipelineHandle = handle;
            }
        }
    }

    @Override
    public void setUniform(final int index, final @Nullable Object value) {
        if (index >= 0 && index < FAST_UNIFORM_SLOTS) {
            Object prev = this.uniformSlots[index];
            if (prev != value) {
                this.uniformSlots[index] = value;
                this.bindGroupDirty = true;
            }
            return;
        }
        if (this.extraUniforms == null) {
            if (value == null) {
                return;
            }
            this.extraUniforms = new HashMap<>(4);
        }
        Object prev = value == null ? this.extraUniforms.remove(index) : this.extraUniforms.put(index, value);
        if (prev != value) {
            this.bindGroupDirty = true;
        }
    }

    @Override
    public void pushConstants(final ByteBuffer value) {
    }

    @Override
    public void setViewport(final int x, final int y, final int width, final int height) {
        if (this.device != null && !WgpuNative.isNull(this.nativePass) && width > 0 && height > 0) {
            if (x != this.lastVpX || y != this.lastVpY || width != this.lastVpW || height != this.lastVpH) {
                this.device.nativeApi().renderPassSetViewport(this.nativePass, (float) x, (float) y, (float) width, (float) height, 0.0F, 1.0F);
                this.lastVpX = x;
                this.lastVpY = y;
                this.lastVpW = width;
                this.lastVpH = height;
            }
        }
    }

    @Override
    public void enableScissor(final int x, final int y, final int width, final int height) {
        if (this.device != null && !WgpuNative.isNull(this.nativePass) && width > 0 && height > 0) {
            int cx = Math.max(0, x);
            int cy = Math.max(0, y);
            int cw = this.passWidth > 0 ? Math.min(width, Math.max(0, this.passWidth - cx)) : width;
            int ch = this.passHeight > 0 ? Math.min(height, Math.max(0, this.passHeight - cy)) : height;
            if (cw > 0 && ch > 0 && (cx != this.lastScX || cy != this.lastScY || cw != this.lastScW || ch != this.lastScH)) {
                this.device.nativeApi().renderPassSetScissorRect(this.nativePass, cx, cy, cw, ch);
                this.lastScX = cx;
                this.lastScY = cy;
                this.lastScW = cw;
                this.lastScH = ch;
            }
        }
    }

    @Override
    public void disableScissor() {
        if (this.device != null && !WgpuNative.isNull(this.nativePass) && this.passWidth > 0 && this.passHeight > 0) {
            if (this.lastScX != 0 || this.lastScY != 0 || this.lastScW != this.passWidth || this.lastScH != this.passHeight) {
                this.device.nativeApi().renderPassSetScissorRect(this.nativePass, 0, 0, this.passWidth, this.passHeight);
                this.lastScX = 0;
                this.lastScY = 0;
                this.lastScW = this.passWidth;
                this.lastScH = this.passHeight;
            }
        }
    }

    @Override
    public void setVertexBuffer(final int slot, final @Nullable GpuBufferSlice vertexBuffer) {
        if (this.device != null && !WgpuNative.isNull(this.nativePass) && vertexBuffer != null
            && vertexBuffer.buffer() instanceof WgpuBuffer wgpuBuf && !wgpuBuf.isClosed()
            && !WgpuNative.isNull(wgpuBuf.nativeHandle())
            && vertexBuffer.offset() >= 0L && vertexBuffer.length() > 0L
            && vertexBuffer.offset() + vertexBuffer.length() <= wgpuBuf.size()) {
            MemorySegment handle = wgpuBuf.nativeHandle();
            long addr = handle.address();
            long offset = vertexBuffer.offset();
            long length = vertexBuffer.length();
            if (slot >= 0 && slot < MAX_VERTEX_SLOTS) {
                if (this.lastVbAddr[slot] == addr && this.lastVbOffset[slot] == offset && this.lastVbLength[slot] == length) {
                    return;
                }
                this.lastVbAddr[slot] = addr;
                this.lastVbOffset[slot] = offset;
                this.lastVbLength[slot] = length;
            }
            this.device.nativeApi().renderPassSetVertexBuffer(this.nativePass, slot, handle, offset, length);
        }
    }

    @Override
    public void setIndexBuffer(final GpuBuffer indexBuffer, final IndexType indexType) {
        this.currentIndexBuffer = indexBuffer;
        this.currentIndexType = indexType;
        if (this.device != null && !WgpuNative.isNull(this.nativePass)
            && indexBuffer instanceof WgpuBuffer wgpuBuf && !wgpuBuf.isClosed()
            && !WgpuNative.isNull(wgpuBuf.nativeHandle()) && wgpuBuf.size() > 0L) {
            MemorySegment handle = wgpuBuf.nativeHandle();
            if (handle.address() != this.lastBoundIndexHandle.address() || indexType != this.lastBoundIndexType) {
                this.device.nativeApi().renderPassSetIndexBuffer(
                    this.nativePass, handle, WgpuFormat.toWgpuIndexFormat(indexType), 0L, wgpuBuf.size()
                );
                this.lastBoundIndexHandle = handle;
                this.lastBoundIndexType = indexType;
            }
        }
    }

    private void logDraw(final boolean indexed, final int a, final int b, final int c, final int d, final int e) {
        if (indexed ? this.currentPipelineLoggedIdx : this.currentPipelineLoggedArr) {
            return;
        }
        if (indexed) {
            this.currentPipelineLoggedIdx = true;
            LOGGED_DRAW_PIPELINES_IDX.add(this.currentPipeline);
        } else {
            this.currentPipelineLoggedArr = true;
            LOGGED_DRAW_PIPELINES_ARR.add(this.currentPipeline);
        }
        String type = indexed ? "indexed" : "array";
        String name = String.valueOf(this.currentPipeline.createInfo().name());
        if (LOGGED_DRAW.add(type + name)) {
            LOGGER.info("DRAW {} '{}' args={},{},{},{},{}", type, name, a, b, c, d, e);
        }
    }

    @Override
    public void drawIndexed(final int indexCount, final int instanceCount, final int firstIndex, final int vertexOffset, final int firstInstance) {
        if (!canDrawNative() || this.currentIndexBuffer == null) {
            statNotReady++;
            return;
        }
        logDraw(true, indexCount, instanceCount, firstIndex, vertexOffset, firstInstance);
        if (indexCount > 0 && instanceCount > 0) {
            if (!ensureCurrentBindGroupBound()) {
                statNoBind++;
                return;
            }
            this.device.nativeApi().renderPassDrawIndexed(this.nativePass, indexCount, instanceCount, firstIndex, vertexOffset, firstInstance);
            statDraw++;
            if (!this.reuseActiveBindGroup) {
                releaseLastBindGroup();
            }
        }
    }

    @Override
    public void multiDrawIndexed(final IntBuffer drawParameters, final int instanceCount, final int firstInstance, final int drawCount) {
        if (!canDrawNative() || this.currentIndexBuffer == null || drawCount <= 0 || drawParameters == null) {
            statNotReady++;
            return;
        }
        if (!ensureCurrentBindGroupBound()) {
            statNoBind++;
            return;
        }
        WgpuNative api = this.device.nativeApi();
        int base = drawParameters.position();
        for (int i = 0; i < drawCount; i++) {
            int offset = base + i * 3;
            if (offset + 2 >= drawParameters.limit()) {
                break;
            }
            int indexCount = drawParameters.get(offset);
            int firstIndex = drawParameters.get(offset + 1);
            int vertexOffset = drawParameters.get(offset + 2);
            if (indexCount > 0 && instanceCount > 0) {
                api.renderPassDrawIndexed(this.nativePass, indexCount, instanceCount, firstIndex, vertexOffset, firstInstance);
                statDraw++;
            }
        }
        statMulti++;
    }

    @Override
    public void multiDrawIndexed(final PointerBuffer firstIndexOffsets, final IntBuffer indexCounts, final IntBuffer vertexOffsets, final int drawCount) {
        if (!canDrawNative() || this.currentIndexBuffer == null || drawCount <= 0
            || firstIndexOffsets == null || indexCounts == null || vertexOffsets == null) {
            statNotReady++;
            return;
        }
        if (!ensureCurrentBindGroupBound()) {
            statNoBind++;
            return;
        }
        WgpuNative api = this.device.nativeApi();
        int bytesPerIndex = this.currentIndexType == IndexType.INT ? 4 : 2;
        int fiBase = firstIndexOffsets.position();
        int icBase = indexCounts.position();
        int voBase = vertexOffsets.position();
        for (int i = 0; i < drawCount; i++) {
            int indexCount = indexCounts.get(icBase + i);
            if (indexCount > 0) {
                int firstIndex = (int) (firstIndexOffsets.get(fiBase + i) / bytesPerIndex);
                int vertexOffset = vertexOffsets.get(voBase + i);
                api.renderPassDrawIndexed(this.nativePass, indexCount, 1, firstIndex, vertexOffset, 0);
                statDraw++;
            }
        }
        statMulti++;
    }

    @Override
    public void drawIndexedIndirect(final GpuBufferSlice commands, final int drawCount) {
        if (!canDrawNative() || this.currentIndexBuffer == null || drawCount <= 0 || commands == null
            || !(commands.buffer() instanceof WgpuBuffer wgpuBuf) || wgpuBuf.isClosed()
            || WgpuNative.isNull(wgpuBuf.nativeHandle())) {
            statNotReady++;
            return;
        }
        if (!ensureCurrentBindGroupBound()) {
            statNoBind++;
            return;
        }
        WgpuNative api = this.device.nativeApi();
        long startOffset = commands.offset();
        MemorySegment bufHandle = wgpuBuf.nativeHandle();
        if (WebGpuConfig.isMultiDrawIndirect() && api.supportsMultiDrawIndexedIndirect()) {
            api.renderPassMultiDrawIndexedIndirect(this.nativePass, bufHandle, startOffset, drawCount);
            statDraw++;
        } else if (api.supportsDrawIndexedIndirect()) {
            for (int i = 0; i < drawCount; i++) {
                api.renderPassDrawIndexedIndirect(this.nativePass, bufHandle, startOffset + i * 20L);
                statDraw++;
            }
        }
        statMulti++;
    }

    @Override
    public void draw(final int vertexCount, final int instanceCount, final int firstVertex, final int firstInstance) {
        if (!canDrawNative()) {
            statNotReady++;
            return;
        }
        logDraw(false, vertexCount, instanceCount, firstVertex, firstInstance, 0);
        if (vertexCount > 0 && instanceCount > 0) {
            if (!ensureCurrentBindGroupBound()) {
                statNoBind++;
                return;
            }
            this.device.nativeApi().renderPassDraw(this.nativePass, vertexCount, instanceCount, firstVertex, firstInstance);
            statDraw++;
            if (!this.reuseActiveBindGroup) {
                releaseLastBindGroup();
            }
        }
    }

    @Override
    public void multiDraw(final IntBuffer drawParameters, final int instanceCount, final int firstInstance, final int drawCount) {
        statMulti++;
    }

    @Override
    public void multiDraw(final IntBuffer firstVertices, final IntBuffer vertexCounts, final int drawCount) {
        statMulti++;
    }

    @Override
    public void drawIndirect(final GpuBufferSlice commands, final int drawCount) {
        statMulti++;
    }

    @Override
    public void writeTimestamp(final GpuQueryPool pool, final int index) {
        if (pool instanceof WgpuQueryPool wgpuPool) {
            wgpuPool.recordTimestamp(index, System.nanoTime());
        }
    }
}
