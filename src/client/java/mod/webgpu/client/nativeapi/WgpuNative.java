package mod.webgpu.client.nativeapi;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.StructLayout;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Java 25 Foreign Function & Memory (FFM) bindings for wgpu_native v29.x rendering.
 */
public final class WgpuNative {
    private static final Logger LOGGER = LoggerFactory.getLogger("WebGPUMod/WgpuNative");
    private static final Linker LINKER = Linker.nativeLinker();

    private static final StructLayout STRING_VIEW_LAYOUT = MemoryLayout.structLayout(
        ValueLayout.ADDRESS.withName("data"),
        ValueLayout.JAVA_LONG.withName("length")
    );

    private static final StructLayout CALLBACK_INFO_LAYOUT = MemoryLayout.structLayout(
        ValueLayout.ADDRESS.withName("nextInChain"),
        ValueLayout.JAVA_INT.withName("mode"),
        MemoryLayout.paddingLayout(4),
        ValueLayout.ADDRESS.withName("callback"),
        ValueLayout.ADDRESS.withName("userdata1"),
        ValueLayout.ADDRESS.withName("userdata2")
    );

    // WGPUFuture { uint64_t id; }
    private static final StructLayout FUTURE_LAYOUT = MemoryLayout.structLayout(
        ValueLayout.JAVA_LONG.withName("id")
    );

    private static final FunctionDescriptor ADAPTER_CALLBACK_DESC = FunctionDescriptor.ofVoid(
        ValueLayout.JAVA_INT,
        ValueLayout.ADDRESS,
        STRING_VIEW_LAYOUT,
        ValueLayout.ADDRESS,
        ValueLayout.ADDRESS
    );

    private static final FunctionDescriptor DEVICE_CALLBACK_DESC = FunctionDescriptor.ofVoid(
        ValueLayout.JAVA_INT,
        ValueLayout.ADDRESS,
        STRING_VIEW_LAYOUT,
        ValueLayout.ADDRESS,
        ValueLayout.ADDRESS
    );

    private final SymbolLookup lookup;

    private final MethodHandle wgpuGetVersion;
    private final MethodHandle wgpuSetLogLevel;
    private final MethodHandle wgpuCreateInstance;
    private final MethodHandle wgpuInstanceRelease;
    private final MethodHandle wgpuInstanceProcessEvents;
    private final MethodHandle wgpuInstanceCreateSurface;
    private final MethodHandle wgpuInstanceRequestAdapter;
    private final MethodHandle wgpuAdapterRequestDevice;
    private final MethodHandle wgpuAdapterRelease;
    private final MethodHandle wgpuDeviceGetQueue;
    private final MethodHandle wgpuDeviceCreateBuffer;
    private final MethodHandle wgpuDeviceCreateTexture;
    private final MethodHandle wgpuDeviceCreateSampler;
    private final MethodHandle wgpuDeviceCreateShaderModule;
    private final MethodHandle wgpuDeviceCreateRenderPipeline;
    private final MethodHandle wgpuDeviceCreateCommandEncoder;
    private final MethodHandle wgpuDeviceRelease;
    private final MethodHandle wgpuQueueSubmit;
    private final MethodHandle wgpuQueueWriteBuffer;
    private final MethodHandle wgpuQueueWriteTexture;
    private final MethodHandle wgpuQueueRelease;
    private final MethodHandle wgpuBufferDestroy;
    private final MethodHandle wgpuBufferRelease;
    private final MethodHandle wgpuTextureCreateView;
    private final MethodHandle wgpuTextureDestroy;
    private final MethodHandle wgpuTextureRelease;
    private final MethodHandle wgpuTextureViewRelease;
    private final MethodHandle wgpuSamplerRelease;
    private final MethodHandle wgpuShaderModuleRelease;
    private final MethodHandle wgpuRenderPipelineRelease;
    private final MethodHandle wgpuCommandEncoderBeginRenderPass;
    private final MethodHandle wgpuCommandEncoderFinish;
    private final MethodHandle wgpuCommandEncoderRelease;
    private final MethodHandle wgpuCommandBufferRelease;
    private final MethodHandle wgpuRenderPassEncoderSetPipeline;
    private final MethodHandle wgpuRenderPassEncoderSetVertexBuffer;
    private final MethodHandle wgpuRenderPassEncoderSetIndexBuffer;
    private final MethodHandle wgpuRenderPassEncoderSetViewport;
    private final MethodHandle wgpuRenderPassEncoderSetScissorRect;
    private final MethodHandle wgpuRenderPassEncoderDraw;
    private final MethodHandle wgpuRenderPassEncoderDrawIndexed;
    private final MethodHandle wgpuRenderPassEncoderEnd;
    private final MethodHandle wgpuRenderPassEncoderRelease;
    private final MethodHandle wgpuSurfaceConfigure;
    private final MethodHandle wgpuSurfaceGetCurrentTexture;
    private final MethodHandle wgpuSurfacePresent;
    private final MethodHandle wgpuSurfaceRelease;
    private final MethodHandle wgpuDeviceCreateBindGroupLayout;
    private final MethodHandle wgpuBindGroupLayoutRelease;
    private final MethodHandle wgpuDeviceCreatePipelineLayout;
    private final MethodHandle wgpuPipelineLayoutRelease;
    private final MethodHandle wgpuDeviceCreateBindGroup;
    private final MethodHandle wgpuBindGroupRelease;
    private final MethodHandle wgpuRenderPassEncoderSetBindGroup;
    private final MethodHandle wgpuRenderPassEncoderDrawIndexedIndirect;
    private final MethodHandle wgpuRenderPassEncoderMultiDrawIndexedIndirect;
    private final MethodHandle wgpuAdapterHasFeature;
    private final MethodHandle wgpuQuerySetRelease;
    private volatile boolean indirectFirstInstanceEnabled;
    private volatile boolean multiDrawIndirectEnabled;

    public WgpuNative(final SymbolLookup lookup) {
        this.lookup = lookup;
        this.wgpuGetVersion = findOptional("wgpuGetVersion", FunctionDescriptor.of(ValueLayout.JAVA_INT));
        this.wgpuSetLogLevel = findOptional("wgpuSetLogLevel", FunctionDescriptor.ofVoid(ValueLayout.JAVA_INT));
        this.wgpuCreateInstance = findOptional("wgpuCreateInstance", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        this.wgpuInstanceRelease = findOptional("wgpuInstanceRelease", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
        this.wgpuInstanceProcessEvents = findOptional("wgpuInstanceProcessEvents", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
        this.wgpuInstanceCreateSurface = findOptional("wgpuInstanceCreateSurface", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        this.wgpuInstanceRequestAdapter = findOptional("wgpuInstanceRequestAdapter", FunctionDescriptor.of(FUTURE_LAYOUT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, CALLBACK_INFO_LAYOUT));
        this.wgpuAdapterHasFeature = findOptional("wgpuAdapterHasFeature", FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
        this.wgpuAdapterRequestDevice = findOptional("wgpuAdapterRequestDevice", FunctionDescriptor.of(FUTURE_LAYOUT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, CALLBACK_INFO_LAYOUT));
        this.wgpuAdapterRelease = findOptional("wgpuAdapterRelease", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
        this.wgpuDeviceGetQueue = findOptional("wgpuDeviceGetQueue", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        this.wgpuDeviceCreateBuffer = findOptional("wgpuDeviceCreateBuffer", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        this.wgpuDeviceCreateTexture = findOptional("wgpuDeviceCreateTexture", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        this.wgpuDeviceCreateSampler = findOptional("wgpuDeviceCreateSampler", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        this.wgpuDeviceCreateShaderModule = findOptional("wgpuDeviceCreateShaderModule", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        this.wgpuDeviceCreateRenderPipeline = findOptional("wgpuDeviceCreateRenderPipeline", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        this.wgpuDeviceCreateCommandEncoder = findOptional("wgpuDeviceCreateCommandEncoder", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        this.wgpuDeviceRelease = findOptional("wgpuDeviceRelease", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
        this.wgpuQueueSubmit = findOptional("wgpuQueueSubmit", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.JAVA_LONG, ValueLayout.ADDRESS));
        this.wgpuQueueWriteBuffer = findOptional("wgpuQueueWriteBuffer", FunctionDescriptor.ofVoid(
            ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG
        ));
        this.wgpuQueueWriteTexture = findOptional("wgpuQueueWriteTexture", FunctionDescriptor.ofVoid(
            ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG, ValueLayout.ADDRESS, ValueLayout.ADDRESS
        ));
        this.wgpuQueueRelease = findOptional("wgpuQueueRelease", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
        this.wgpuBufferDestroy = findOptional("wgpuBufferDestroy", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
        this.wgpuBufferRelease = findOptional("wgpuBufferRelease", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
        this.wgpuTextureCreateView = findOptional("wgpuTextureCreateView", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        this.wgpuTextureDestroy = findOptional("wgpuTextureDestroy", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
        this.wgpuTextureRelease = findOptional("wgpuTextureRelease", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
        this.wgpuTextureViewRelease = findOptional("wgpuTextureViewRelease", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
        this.wgpuSamplerRelease = findOptional("wgpuSamplerRelease", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
        this.wgpuShaderModuleRelease = findOptional("wgpuShaderModuleRelease", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
        this.wgpuRenderPipelineRelease = findOptional("wgpuRenderPipelineRelease", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
        this.wgpuCommandEncoderBeginRenderPass = findOptional("wgpuCommandEncoderBeginRenderPass", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        this.wgpuCommandEncoderFinish = findOptional("wgpuCommandEncoderFinish", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        this.wgpuCommandEncoderRelease = findOptional("wgpuCommandEncoderRelease", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
        this.wgpuCommandBufferRelease = findOptional("wgpuCommandBufferRelease", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
        this.wgpuRenderPassEncoderSetPipeline = findOptional("wgpuRenderPassEncoderSetPipeline", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        this.wgpuRenderPassEncoderSetVertexBuffer = findOptional("wgpuRenderPassEncoderSetVertexBuffer", FunctionDescriptor.ofVoid(
            ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG
        ));
        this.wgpuRenderPassEncoderSetIndexBuffer = findOptional("wgpuRenderPassEncoderSetIndexBuffer", FunctionDescriptor.ofVoid(
            ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG
        ));
        this.wgpuRenderPassEncoderSetViewport = findOptional("wgpuRenderPassEncoderSetViewport", FunctionDescriptor.ofVoid(
            ValueLayout.ADDRESS, ValueLayout.JAVA_FLOAT, ValueLayout.JAVA_FLOAT, ValueLayout.JAVA_FLOAT, ValueLayout.JAVA_FLOAT, ValueLayout.JAVA_FLOAT, ValueLayout.JAVA_FLOAT
        ));
        this.wgpuRenderPassEncoderSetScissorRect = findOptional("wgpuRenderPassEncoderSetScissorRect", FunctionDescriptor.ofVoid(
            ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT
        ));
        this.wgpuRenderPassEncoderDraw = findOptional("wgpuRenderPassEncoderDraw", FunctionDescriptor.ofVoid(
            ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT
        ));
        this.wgpuRenderPassEncoderDrawIndexed = findOptional("wgpuRenderPassEncoderDrawIndexed", FunctionDescriptor.ofVoid(
            ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT
        ));
        this.wgpuRenderPassEncoderEnd = findOptional("wgpuRenderPassEncoderEnd", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
        this.wgpuRenderPassEncoderRelease = findOptional("wgpuRenderPassEncoderRelease", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
        this.wgpuSurfaceConfigure = findOptional("wgpuSurfaceConfigure", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        this.wgpuSurfaceGetCurrentTexture = findOptional("wgpuSurfaceGetCurrentTexture", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        this.wgpuSurfacePresent = findOptional("wgpuSurfacePresent", FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
        this.wgpuSurfaceRelease = findOptional("wgpuSurfaceRelease", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
        this.wgpuDeviceCreateBindGroupLayout = findOptional("wgpuDeviceCreateBindGroupLayout", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        this.wgpuBindGroupLayoutRelease = findOptional("wgpuBindGroupLayoutRelease", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
        this.wgpuDeviceCreatePipelineLayout = findOptional("wgpuDeviceCreatePipelineLayout", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        this.wgpuPipelineLayoutRelease = findOptional("wgpuPipelineLayoutRelease", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
        this.wgpuDeviceCreateBindGroup = findOptional("wgpuDeviceCreateBindGroup", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        this.wgpuBindGroupRelease = findOptional("wgpuBindGroupRelease", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
        this.wgpuRenderPassEncoderSetBindGroup = findOptional("wgpuRenderPassEncoderSetBindGroup", FunctionDescriptor.ofVoid(
            ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG, ValueLayout.ADDRESS
        ));
        this.wgpuRenderPassEncoderDrawIndexedIndirect = findOptional("wgpuRenderPassEncoderDrawIndexedIndirect", FunctionDescriptor.ofVoid(
            ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG
        ));
        this.wgpuRenderPassEncoderMultiDrawIndexedIndirect = findOptional("wgpuRenderPassEncoderMultiDrawIndexedIndirect", FunctionDescriptor.ofVoid(
            ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG, ValueLayout.JAVA_INT
        ));
        this.wgpuQuerySetRelease = findOptional("wgpuQuerySetRelease", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
    }

    private MethodHandle findOptional(final String name, final FunctionDescriptor descriptor) {
        Optional<MemorySegment> symbol = this.lookup.find(name);
        if (symbol.isEmpty()) {
            LOGGER.warn("Optional wgpu_native symbol '{}' not found", name);
            return null;
        }
        return LINKER.downcallHandle(symbol.get(), descriptor);
    }

    public boolean hasCoreSymbols() {
        return this.wgpuCreateInstance != null && this.wgpuInstanceRelease != null;
    }

    public int getVersion() {
        if (this.wgpuGetVersion == null) {
            return 0;
        }
        try {
            return (int) this.wgpuGetVersion.invokeExact();
        } catch (Throwable t) {
            LOGGER.warn("wgpuGetVersion failed", t);
            return 0;
        }
    }

    public MemorySegment createInstance() {
        if (this.wgpuCreateInstance == null) {
            return MemorySegment.NULL;
        }
        try {
            return (MemorySegment) this.wgpuCreateInstance.invokeExact(MemorySegment.NULL);
        } catch (Throwable t) {
            LOGGER.error("wgpuCreateInstance failed", t);
            return MemorySegment.NULL;
        }
    }

    public MemorySegment requestAdapter(final MemorySegment instance, final MemorySegment compatibleSurface) {
        if (this.wgpuInstanceRequestAdapter == null || isNull(instance)) {
            return MemorySegment.NULL;
        }
        AtomicReference<MemorySegment> resultRef = new AtomicReference<>(MemorySegment.NULL);
        AtomicInteger statusRef = new AtomicInteger(0);
        try (Arena arena = Arena.ofConfined()) {
            // WGPURequestAdapterOptions (32 bytes)
            MemorySegment options = arena.allocate(32L, 8L);
            options.set(ValueLayout.ADDRESS, 0L, MemorySegment.NULL);
            options.set(ValueLayout.JAVA_INT, 8L, WgpuConstants.FEATURE_LEVEL_UNDEFINED);
            options.set(ValueLayout.JAVA_INT, 12L, WgpuConstants.POWER_PREFERENCE_HIGH_PERFORMANCE);
            options.set(ValueLayout.JAVA_INT, 16L, 0);
            options.set(ValueLayout.JAVA_INT, 20L, mod.webgpu.client.config.WebGpuConfig.getSubBackend().wgpuBackendType());
            options.set(ValueLayout.ADDRESS, 24L, isNull(compatibleSurface) ? MemorySegment.NULL : compatibleSurface);

            MethodHandle cbHandle = MethodHandles.insertArguments(
                MethodHandles.lookup().findStatic(
                    WgpuNative.class,
                    "onRequestCallback",
                    MethodType.methodType(
                        void.class,
                        AtomicInteger.class,
                        AtomicReference.class,
                        int.class,
                        MemorySegment.class,
                        MemorySegment.class,
                        MemorySegment.class,
                        MemorySegment.class
                    )
                ),
                0,
                statusRef,
                resultRef
            );
            MemorySegment stub = LINKER.upcallStub(cbHandle, ADAPTER_CALLBACK_DESC, arena);

            MemorySegment cbInfo = arena.allocate(CALLBACK_INFO_LAYOUT);
            cbInfo.set(ValueLayout.ADDRESS, 0L, MemorySegment.NULL);
            cbInfo.set(ValueLayout.JAVA_INT, 8L, WgpuConstants.CALLBACK_MODE_ALLOW_PROCESS_EVENTS);
            cbInfo.set(ValueLayout.ADDRESS, 16L, stub);
            cbInfo.set(ValueLayout.ADDRESS, 24L, MemorySegment.NULL);
            cbInfo.set(ValueLayout.ADDRESS, 32L, MemorySegment.NULL);

            MemorySegment ignoredFuture = (MemorySegment) this.wgpuInstanceRequestAdapter.invokeExact(
                (java.lang.foreign.SegmentAllocator) arena, instance, options, cbInfo
            );
            for (int i = 0; i < 100 && statusRef.get() == 0; i++) {
                instanceProcessEvents(instance);
                if (statusRef.get() == 0) {
                    Thread.sleep(5L);
                }
            }
            if (statusRef.get() != WgpuConstants.STATUS_SUCCESS) {
                LOGGER.error("wgpuInstanceRequestAdapter failed with status={}", statusRef.get());
                return MemorySegment.NULL;
            }
            return resultRef.get();
        } catch (Throwable t) {
            LOGGER.error("wgpuInstanceRequestAdapter threw", t);
            return MemorySegment.NULL;
        }
    }

    public boolean adapterHasFeature(final MemorySegment adapter, final int feature) {
        if (this.wgpuAdapterHasFeature == null || isNull(adapter)) {
            return false;
        }
        try {
            return ((int) this.wgpuAdapterHasFeature.invokeExact(adapter, feature)) != 0;
        } catch (Throwable t) {
            LOGGER.warn("wgpuAdapterHasFeature failed for feature=0x{}", Integer.toHexString(feature), t);
            return false;
        }
    }

    public boolean hasIndirectFirstInstance() {
        return this.indirectFirstInstanceEnabled;
    }

    public boolean hasMultiDrawIndirectFeature() {
        return this.multiDrawIndirectEnabled;
    }

    public MemorySegment requestDevice(final MemorySegment instance, final MemorySegment adapter) {
        if (this.wgpuAdapterRequestDevice == null || isNull(instance) || isNull(adapter)) {
            return MemorySegment.NULL;
        }
        boolean wantIndirectFirst = adapterHasFeature(adapter, WgpuConstants.FEATURE_INDIRECT_FIRST_INSTANCE);
        boolean hasMultiDrawSymbol = supportsMultiDrawIndexedIndirect();
        boolean hasMultiDrawAdapterFeature = adapterHasFeature(adapter, WgpuConstants.NATIVE_FEATURE_MULTI_DRAW_INDIRECT_COUNT);
        boolean wantMultiDraw = hasMultiDrawSymbol && hasMultiDrawAdapterFeature;
        LOGGER.info("Adapter feature check: indirectFirstInstance={}, multiDrawIndirect={} (symbol={}, adapterFeature={})",
            wantIndirectFirst, wantMultiDraw, hasMultiDrawSymbol, hasMultiDrawAdapterFeature);

        MemorySegment device = requestDeviceInternal(instance, adapter, wantIndirectFirst, wantMultiDraw);
        if (!isNull(device)) {
            this.indirectFirstInstanceEnabled = wantIndirectFirst;
            this.multiDrawIndirectEnabled = wantMultiDraw;
            return device;
        }
        if (wantIndirectFirst || wantMultiDraw) {
            LOGGER.warn("Retrying wgpuAdapterRequestDevice without optional indirect features");
            this.indirectFirstInstanceEnabled = false;
            this.multiDrawIndirectEnabled = false;
            return requestDeviceInternal(instance, adapter, false, false);
        }
        return MemorySegment.NULL;
    }

    private MemorySegment requestDeviceInternal(
        final MemorySegment instance,
        final MemorySegment adapter,
        final boolean reqIndirectFirst,
        final boolean reqMultiDraw
    ) {
        AtomicReference<MemorySegment> resultRef = new AtomicReference<>(MemorySegment.NULL);
        AtomicInteger statusRef = new AtomicInteger(0);
        try (Arena arena = Arena.ofConfined()) {
            MethodHandle cbHandle = MethodHandles.insertArguments(
                MethodHandles.lookup().findStatic(
                    WgpuNative.class,
                    "onRequestCallback",
                    MethodType.methodType(
                        void.class,
                        AtomicInteger.class,
                        AtomicReference.class,
                        int.class,
                        MemorySegment.class,
                        MemorySegment.class,
                        MemorySegment.class,
                        MemorySegment.class
                    )
                ),
                0,
                statusRef,
                resultRef
            );
            MemorySegment stub = LINKER.upcallStub(cbHandle, DEVICE_CALLBACK_DESC, arena);

            MemorySegment cbInfo = arena.allocate(CALLBACK_INFO_LAYOUT);
            cbInfo.set(ValueLayout.ADDRESS, 0L, MemorySegment.NULL);
            cbInfo.set(ValueLayout.JAVA_INT, 8L, WgpuConstants.CALLBACK_MODE_ALLOW_PROCESS_EVENTS);
            cbInfo.set(ValueLayout.ADDRESS, 16L, stub);
            cbInfo.set(ValueLayout.ADDRESS, 24L, MemorySegment.NULL);
            cbInfo.set(ValueLayout.ADDRESS, 32L, MemorySegment.NULL);

            MemorySegment desc = MemorySegment.NULL;
            int featureCount = (reqIndirectFirst ? 1 : 0) + (reqMultiDraw ? 1 : 0);
            if (featureCount > 0) {
                MemorySegment features = arena.allocate(4L * featureCount, 4L);
                int idx = 0;
                if (reqIndirectFirst) {
                    features.set(ValueLayout.JAVA_INT, (idx++) * 4L, WgpuConstants.FEATURE_INDIRECT_FIRST_INSTANCE);
                }
                if (reqMultiDraw) {
                    features.set(ValueLayout.JAVA_INT, (idx++) * 4L, WgpuConstants.NATIVE_FEATURE_MULTI_DRAW_INDIRECT_COUNT);
                }
                // WGPUDeviceDescriptor (144 bytes, align 8, webgpu.h v24+/v29)
                desc = arena.allocate(144L, 8L);
                desc.set(ValueLayout.ADDRESS, 0L, MemorySegment.NULL);   // nextInChain
                desc.set(ValueLayout.ADDRESS, 8L, MemorySegment.NULL);   // label.data
                desc.set(ValueLayout.JAVA_LONG, 16L, 0L);                // label.length
                desc.set(ValueLayout.JAVA_LONG, 24L, featureCount);      // requiredFeatureCount
                desc.set(ValueLayout.ADDRESS, 32L, features);            // requiredFeatures
                desc.set(ValueLayout.ADDRESS, 40L, MemorySegment.NULL);  // requiredLimits
                // defaultQueue (48..71): all zero
                // deviceLostCallbackInfo (72..111): mode at offset 80
                desc.set(ValueLayout.JAVA_INT, 80L, WgpuConstants.CALLBACK_MODE_ALLOW_PROCESS_EVENTS);
                // uncapturedErrorCallbackInfo (112..143): all zero
            }

            MemorySegment ignoredFuture = (MemorySegment) this.wgpuAdapterRequestDevice.invokeExact(
                (java.lang.foreign.SegmentAllocator) arena, adapter, desc, cbInfo
            );
            for (int i = 0; i < 100 && statusRef.get() == 0; i++) {
                instanceProcessEvents(instance);
                if (statusRef.get() == 0) {
                    Thread.sleep(5L);
                }
            }
            if (statusRef.get() != WgpuConstants.STATUS_SUCCESS) {
                LOGGER.error("wgpuAdapterRequestDevice failed with status={}", statusRef.get());
                return MemorySegment.NULL;
            }
            return resultRef.get();
        } catch (Throwable t) {
            LOGGER.error("wgpuAdapterRequestDevice threw", t);
            return MemorySegment.NULL;
        }
    }

    private static void onRequestCallback(
        final AtomicInteger statusRef,
        final AtomicReference<MemorySegment> resultRef,
        final int status,
        final MemorySegment handle,
        final MemorySegment message,
        final MemorySegment userdata1,
        final MemorySegment userdata2
    ) {
        statusRef.set(status);
        if (status == WgpuConstants.STATUS_SUCCESS && !isNull(handle)) {
            resultRef.set(handle);
        }
    }

    public void instanceProcessEvents(final MemorySegment instance) {
        invokeVoidHandle(this.wgpuInstanceProcessEvents, instance);
    }

    public void instanceRelease(final MemorySegment instance) {
        invokeVoidHandle(this.wgpuInstanceRelease, instance);
    }

    public MemorySegment instanceCreateSurfaceWin32(final MemorySegment instance, final long hinstance, final long hwnd) {
        if (this.wgpuInstanceCreateSurface == null || isNull(instance) || hwnd == 0L) {
            return MemorySegment.NULL;
        }
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment win32Source = arena.allocate(32L, 8L);
            win32Source.set(ValueLayout.ADDRESS, 0L, MemorySegment.NULL);
            win32Source.set(ValueLayout.JAVA_INT, 8L, WgpuConstants.STYPE_SURFACE_SOURCE_WINDOWS_HWND);
            win32Source.set(ValueLayout.ADDRESS, 16L, MemorySegment.ofAddress(hinstance));
            win32Source.set(ValueLayout.ADDRESS, 24L, MemorySegment.ofAddress(hwnd));

            MemorySegment desc = arena.allocate(24L, 8L);
            desc.set(ValueLayout.ADDRESS, 0L, win32Source);
            desc.set(ValueLayout.ADDRESS, 8L, MemorySegment.NULL);
            desc.set(ValueLayout.JAVA_LONG, 16L, 0L);

            return (MemorySegment) this.wgpuInstanceCreateSurface.invokeExact(instance, desc);
        } catch (Throwable t) {
            LOGGER.error("wgpuInstanceCreateSurface (Win32) failed", t);
            return MemorySegment.NULL;
        }
    }

    public void surfaceConfigure(
        final MemorySegment surface,
        final MemorySegment device,
        final int width,
        final int height,
        final int format,
        final int presentMode
    ) {
        if (this.wgpuSurfaceConfigure == null || isNull(surface) || isNull(device)) {
            return;
        }
        try (Arena arena = Arena.ofConfined()) {
            // WGPUSurfaceConfiguration (64 bytes)
            MemorySegment config = arena.allocate(64L, 8L);
            config.set(ValueLayout.ADDRESS, 0L, MemorySegment.NULL);
            config.set(ValueLayout.ADDRESS, 8L, device);
            config.set(ValueLayout.JAVA_INT, 16L, format);
            config.set(ValueLayout.JAVA_LONG, 24L, WgpuConstants.TEXTURE_USAGE_RENDER_ATTACHMENT);
            config.set(ValueLayout.JAVA_INT, 32L, width);
            config.set(ValueLayout.JAVA_INT, 36L, height);
            config.set(ValueLayout.JAVA_LONG, 40L, 0L);
            config.set(ValueLayout.ADDRESS, 48L, MemorySegment.NULL);
            config.set(ValueLayout.JAVA_INT, 56L, WgpuConstants.COMPOSITE_ALPHA_MODE_AUTO);
            config.set(ValueLayout.JAVA_INT, 60L, presentMode);
            this.wgpuSurfaceConfigure.invokeExact(surface, config);
        } catch (Throwable t) {
            LOGGER.error("wgpuSurfaceConfigure failed", t);
        }
    }

    public MemorySegment surfaceGetCurrentTexture(final MemorySegment surface) {
        if (this.wgpuSurfaceGetCurrentTexture == null || isNull(surface)) {
            return MemorySegment.NULL;
        }
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(24L, 8L);
            this.wgpuSurfaceGetCurrentTexture.invokeExact(surface, out);
            int status = out.get(ValueLayout.JAVA_INT, 16L);
            if (status != WgpuConstants.SURFACE_TEXTURE_STATUS_SUCCESS_OPTIMAL
                && status != WgpuConstants.SURFACE_TEXTURE_STATUS_SUCCESS_SUBOPTIMAL) {
                return MemorySegment.NULL;
            }
            return out.get(ValueLayout.ADDRESS, 8L);
        } catch (Throwable t) {
            LOGGER.error("wgpuSurfaceGetCurrentTexture failed", t);
            return MemorySegment.NULL;
        }
    }

    public int surfacePresent(final MemorySegment surface) {
        if (this.wgpuSurfacePresent == null || isNull(surface)) {
            return 0;
        }
        try {
            return (int) this.wgpuSurfacePresent.invokeExact(surface);
        } catch (Throwable t) {
            LOGGER.warn("wgpuSurfacePresent failed", t);
            return 0;
        }
    }

    public MemorySegment textureCreateViewDefault(final MemorySegment texture) {
        if (this.wgpuTextureCreateView == null || isNull(texture)) {
            return MemorySegment.NULL;
        }
        try {
            return (MemorySegment) this.wgpuTextureCreateView.invokeExact(texture, MemorySegment.NULL);
        } catch (Throwable t) {
            LOGGER.error("wgpuTextureCreateView failed", t);
            return MemorySegment.NULL;
        }
    }

    public MemorySegment createShaderModuleWGSL(final MemorySegment device, final String wgslSource) {
        if (this.wgpuDeviceCreateShaderModule == null || isNull(device)) {
            return MemorySegment.NULL;
        }
        try (Arena arena = Arena.ofConfined()) {
            byte[] bytes = wgslSource.getBytes(StandardCharsets.UTF_8);
            MemorySegment codeSeg = arena.allocate(bytes.length + 1L, 1L);
            codeSeg.copyFrom(MemorySegment.ofArray(bytes));
            codeSeg.set(ValueLayout.JAVA_BYTE, bytes.length, (byte) 0);

            // WGPUShaderSourceWGSL (32 bytes)
            MemorySegment wgsl = arena.allocate(32L, 8L);
            wgsl.set(ValueLayout.ADDRESS, 0L, MemorySegment.NULL);
            wgsl.set(ValueLayout.JAVA_INT, 8L, WgpuConstants.STYPE_SHADER_SOURCE_WGSL);
            wgsl.set(ValueLayout.ADDRESS, 16L, codeSeg);
            wgsl.set(ValueLayout.JAVA_LONG, 24L, bytes.length);

            // WGPUShaderModuleDescriptor (24 bytes)
            MemorySegment desc = arena.allocate(24L, 8L);
            desc.set(ValueLayout.ADDRESS, 0L, wgsl);
            desc.set(ValueLayout.ADDRESS, 8L, MemorySegment.NULL);
            desc.set(ValueLayout.JAVA_LONG, 16L, 0L);

            return (MemorySegment) this.wgpuDeviceCreateShaderModule.invokeExact(device, desc);
        } catch (Throwable t) {
            LOGGER.error("wgpuDeviceCreateShaderModule failed", t);
            return MemorySegment.NULL;
        }
    }

    public MemorySegment createSimpleRenderPipeline(
        final MemorySegment device,
        final MemorySegment shaderModule,
        final int colorFormat
    ) {
        if (this.wgpuDeviceCreateRenderPipeline == null || isNull(device) || isNull(shaderModule)) {
            return MemorySegment.NULL;
        }
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment vsName = allocString(arena, "vs_main");
            MemorySegment fsName = allocString(arena, "fs_main");

            // WGPUColorTargetState (32 bytes)
            MemorySegment colorTarget = arena.allocate(32L, 8L);
            colorTarget.set(ValueLayout.ADDRESS, 0L, MemorySegment.NULL);
            colorTarget.set(ValueLayout.JAVA_INT, 8L, colorFormat);
            colorTarget.set(ValueLayout.ADDRESS, 16L, MemorySegment.NULL);
            colorTarget.set(ValueLayout.JAVA_LONG, 24L, WgpuConstants.COLOR_WRITE_MASK_ALL);

            // WGPUFragmentState (64 bytes)
            MemorySegment frag = arena.allocate(64L, 8L);
            frag.set(ValueLayout.ADDRESS, 0L, MemorySegment.NULL);
            frag.set(ValueLayout.ADDRESS, 8L, shaderModule);
            frag.set(ValueLayout.ADDRESS, 16L, fsName);
            frag.set(ValueLayout.JAVA_LONG, 24L, 7L);
            frag.set(ValueLayout.JAVA_LONG, 32L, 0L);
            frag.set(ValueLayout.ADDRESS, 40L, MemorySegment.NULL);
            frag.set(ValueLayout.JAVA_LONG, 48L, 1L);
            frag.set(ValueLayout.ADDRESS, 56L, colorTarget);

            // WGPURenderPipelineDescriptor (168 bytes)
            MemorySegment desc = arena.allocate(168L, 8L);
            desc.set(ValueLayout.ADDRESS, 0L, MemorySegment.NULL);   // nextInChain
            desc.set(ValueLayout.ADDRESS, 8L, MemorySegment.NULL);   // label.data
            desc.set(ValueLayout.JAVA_LONG, 16L, 0L);                // label.length
            desc.set(ValueLayout.ADDRESS, 24L, MemorySegment.NULL);  // layout (auto)

            // vertex (WGPUVertexState at offset 32, size 64)
            desc.set(ValueLayout.ADDRESS, 32L, MemorySegment.NULL);
            desc.set(ValueLayout.ADDRESS, 40L, shaderModule);
            desc.set(ValueLayout.ADDRESS, 48L, vsName);
            desc.set(ValueLayout.JAVA_LONG, 56L, 7L);
            desc.set(ValueLayout.JAVA_LONG, 64L, 0L);
            desc.set(ValueLayout.ADDRESS, 72L, MemorySegment.NULL);
            desc.set(ValueLayout.JAVA_LONG, 80L, 0L);
            desc.set(ValueLayout.ADDRESS, 88L, MemorySegment.NULL);

            // primitive (WGPUPrimitiveState at offset 96, size 32)
            desc.set(ValueLayout.ADDRESS, 96L, MemorySegment.NULL);
            desc.set(ValueLayout.JAVA_INT, 104L, WgpuConstants.PRIMITIVE_TRIANGLE_LIST);
            desc.set(ValueLayout.JAVA_INT, 108L, 0);
            desc.set(ValueLayout.JAVA_INT, 112L, WgpuConstants.FRONT_FACE_CCW);
            desc.set(ValueLayout.JAVA_INT, 116L, WgpuConstants.CULL_MODE_NONE);
            desc.set(ValueLayout.JAVA_INT, 120L, 0);

            // depthStencil (offset 128)
            desc.set(ValueLayout.ADDRESS, 128L, MemorySegment.NULL);

            // multisample (WGPUMultisampleState at offset 136, size 24)
            desc.set(ValueLayout.ADDRESS, 136L, MemorySegment.NULL);
            desc.set(ValueLayout.JAVA_INT, 144L, 1);
            desc.set(ValueLayout.JAVA_INT, 148L, 0xFFFFFFFF);
            desc.set(ValueLayout.JAVA_INT, 152L, 0);

            // fragment (offset 160)
            desc.set(ValueLayout.ADDRESS, 160L, frag);

            return (MemorySegment) this.wgpuDeviceCreateRenderPipeline.invokeExact(device, desc);
        } catch (Throwable t) {
            LOGGER.error("wgpuDeviceCreateRenderPipeline failed", t);
            return MemorySegment.NULL;
        }
    }

    public record VertexAttribDesc(int shaderLocation, int offset, int format) {}

    public record VertexBufferDesc(int stepMode, long arrayStride, List<VertexAttribDesc> attributes) {}

    public record BlendComponentDesc(int operation, int srcFactor, int dstFactor) {}

    public record BlendStateDesc(BlendComponentDesc color, BlendComponentDesc alpha) {}

    public record ColorTargetDesc(int format, BlendStateDesc blend, long writeMask) {}

    public record DepthStencilDesc(int format, boolean depthWriteEnabled, int depthCompare, int depthBias, float depthBiasSlopeScale) {}

    public record BindGroupLayoutEntryDesc(int binding, long visibility, int kind, int viewDimension, boolean hasDynamicOffset) {
        public static final int KIND_UNIFORM_BUFFER = 0;
        public static final int KIND_STORAGE_BUFFER = 1;
        public static final int KIND_TEXTURE = 2;
        public static final int KIND_SAMPLER = 3;

        public BindGroupLayoutEntryDesc(final int binding, final long visibility, final int kind, final int viewDimension) {
            this(binding, visibility, kind, viewDimension, false);
        }
    }

    public record BindGroupEntryDesc(
        int binding,
        MemorySegment buffer,
        long offset,
        long size,
        MemorySegment sampler,
        MemorySegment textureView
    ) {}

    public MemorySegment createRenderPipeline(
        final MemorySegment device,
        final MemorySegment vertexModule,
        final MemorySegment fragmentModule,
        final String vertexEntry,
        final String fragmentEntry,
        final List<VertexBufferDesc> vertexBuffers,
        final int topology,
        final int frontFace,
        final int cullMode,
        final List<ColorTargetDesc> colorTargets,
        final DepthStencilDesc depthStencil
    ) {
        return createRenderPipeline(
            device, vertexModule, fragmentModule, vertexEntry, fragmentEntry,
            vertexBuffers, topology, frontFace, cullMode, colorTargets, depthStencil, MemorySegment.NULL
        );
    }

    public MemorySegment createRenderPipeline(
        final MemorySegment device,
        final MemorySegment vertexModule,
        final MemorySegment fragmentModule,
        final String vertexEntry,
        final String fragmentEntry,
        final List<VertexBufferDesc> vertexBuffers,
        final int topology,
        final int frontFace,
        final int cullMode,
        final List<ColorTargetDesc> colorTargets,
        final DepthStencilDesc depthStencil,
        final MemorySegment pipelineLayout
    ) {
        if (this.wgpuDeviceCreateRenderPipeline == null || isNull(device) || isNull(vertexModule)) {
            return MemorySegment.NULL;
        }
        try (Arena arena = Arena.ofConfined()) {
            byte[] vsBytes = vertexEntry.getBytes(StandardCharsets.UTF_8);
            MemorySegment vsName = allocString(arena, vertexEntry);

            // Vertex buffer layouts (WGPUVertexBufferLayout = 40 bytes each, WGPUVertexAttribute = 32 bytes each)
            int vbCount = vertexBuffers != null ? vertexBuffers.size() : 0;
            MemorySegment vbArray = MemorySegment.NULL;
            if (vbCount > 0) {
                vbArray = arena.allocate(40L * vbCount, 8L);
                for (int i = 0; i < vbCount; i++) {
                    VertexBufferDesc vb = vertexBuffers.get(i);
                    long base = i * 40L;
                    vbArray.set(ValueLayout.ADDRESS, base, MemorySegment.NULL);
                    if (vb == null) {
                        vbArray.set(ValueLayout.JAVA_INT, base + 8L, WgpuConstants.VERTEX_STEP_MODE_UNDEFINED);
                        vbArray.set(ValueLayout.JAVA_LONG, base + 16L, 0L);
                        vbArray.set(ValueLayout.JAVA_LONG, base + 24L, 0L);
                        vbArray.set(ValueLayout.ADDRESS, base + 32L, MemorySegment.NULL);
                        continue;
                    }
                    int attrCount = vb.attributes() != null ? vb.attributes().size() : 0;
                    MemorySegment attrArray = MemorySegment.NULL;
                    if (attrCount > 0) {
                        attrArray = arena.allocate(32L * attrCount, 8L);
                        for (int j = 0; j < attrCount; j++) {
                            VertexAttribDesc attr = vb.attributes().get(j);
                            long abase = j * 32L;
                            attrArray.set(ValueLayout.ADDRESS, abase, MemorySegment.NULL);
                            attrArray.set(ValueLayout.JAVA_INT, abase + 8L, attr.format());
                            attrArray.set(ValueLayout.JAVA_LONG, abase + 16L, attr.offset());
                            attrArray.set(ValueLayout.JAVA_INT, abase + 24L, attr.shaderLocation());
                        }
                    }
                    vbArray.set(ValueLayout.JAVA_INT, base + 8L, vb.stepMode());
                    vbArray.set(ValueLayout.JAVA_LONG, base + 16L, vb.arrayStride());
                    vbArray.set(ValueLayout.JAVA_LONG, base + 24L, attrCount);
                    vbArray.set(ValueLayout.ADDRESS, base + 32L, attrArray);
                }
            }

            // Optional depth-stencil state (WGPUDepthStencilState = 72 bytes, align 8)
            MemorySegment depthSeg = MemorySegment.NULL;
            if (depthStencil != null) {
                depthSeg = arena.allocate(72L, 8L);
                depthSeg.set(ValueLayout.ADDRESS, 0L, MemorySegment.NULL);
                depthSeg.set(ValueLayout.JAVA_INT, 8L, depthStencil.format());
                depthSeg.set(
                    ValueLayout.JAVA_INT,
                    12L,
                    depthStencil.depthWriteEnabled() ? WgpuConstants.OPTIONAL_BOOL_TRUE : WgpuConstants.OPTIONAL_BOOL_FALSE
                );
                depthSeg.set(ValueLayout.JAVA_INT, 16L, depthStencil.depthCompare());
                // stencilFront (offset 20, 16 bytes)
                depthSeg.set(ValueLayout.JAVA_INT, 20L, WgpuConstants.COMPARE_ALWAYS);
                depthSeg.set(ValueLayout.JAVA_INT, 24L, WgpuConstants.STENCIL_OP_KEEP);
                depthSeg.set(ValueLayout.JAVA_INT, 28L, WgpuConstants.STENCIL_OP_KEEP);
                depthSeg.set(ValueLayout.JAVA_INT, 32L, WgpuConstants.STENCIL_OP_KEEP);
                // stencilBack (offset 36, 16 bytes)
                depthSeg.set(ValueLayout.JAVA_INT, 36L, WgpuConstants.COMPARE_ALWAYS);
                depthSeg.set(ValueLayout.JAVA_INT, 40L, WgpuConstants.STENCIL_OP_KEEP);
                depthSeg.set(ValueLayout.JAVA_INT, 44L, WgpuConstants.STENCIL_OP_KEEP);
                depthSeg.set(ValueLayout.JAVA_INT, 48L, WgpuConstants.STENCIL_OP_KEEP);
                depthSeg.set(ValueLayout.JAVA_INT, 52L, 0xFFFFFFFF);
                depthSeg.set(ValueLayout.JAVA_INT, 56L, 0xFFFFFFFF);
                depthSeg.set(ValueLayout.JAVA_INT, 60L, depthStencil.depthBias());
                depthSeg.set(ValueLayout.JAVA_FLOAT, 64L, depthStencil.depthBiasSlopeScale());
                depthSeg.set(ValueLayout.JAVA_FLOAT, 68L, 0.0F);
            }

            // Optional fragment state (WGPUFragmentState = 64 bytes)
            MemorySegment fragSeg = MemorySegment.NULL;
            if (!isNull(fragmentModule) && colorTargets != null && !colorTargets.isEmpty()) {
                byte[] fsBytes = fragmentEntry.getBytes(StandardCharsets.UTF_8);
                MemorySegment fsName = allocString(arena, fragmentEntry);

                int ctCount = colorTargets.size();
                MemorySegment ctArray = arena.allocate(32L * ctCount, 8L);
                for (int i = 0; i < ctCount; i++) {
                    ColorTargetDesc ct = colorTargets.get(i);
                    long cbase = i * 32L;
                    ctArray.set(ValueLayout.ADDRESS, cbase, MemorySegment.NULL);
                    ctArray.set(ValueLayout.JAVA_INT, cbase + 8L, ct.format());
                    MemorySegment blendSeg = MemorySegment.NULL;
                    if (ct.blend() != null) {
                        blendSeg = arena.allocate(24L, 4L);
                        BlendComponentDesc c = ct.blend().color();
                        BlendComponentDesc a = ct.blend().alpha();
                        blendSeg.set(ValueLayout.JAVA_INT, 0L, c.operation());
                        blendSeg.set(ValueLayout.JAVA_INT, 4L, c.srcFactor());
                        blendSeg.set(ValueLayout.JAVA_INT, 8L, c.dstFactor());
                        blendSeg.set(ValueLayout.JAVA_INT, 12L, a.operation());
                        blendSeg.set(ValueLayout.JAVA_INT, 16L, a.srcFactor());
                        blendSeg.set(ValueLayout.JAVA_INT, 20L, a.dstFactor());
                    }
                    ctArray.set(ValueLayout.ADDRESS, cbase + 16L, blendSeg);
                    ctArray.set(ValueLayout.JAVA_LONG, cbase + 24L, ct.writeMask());
                }

                fragSeg = arena.allocate(64L, 8L);
                fragSeg.set(ValueLayout.ADDRESS, 0L, MemorySegment.NULL);
                fragSeg.set(ValueLayout.ADDRESS, 8L, fragmentModule);
                fragSeg.set(ValueLayout.ADDRESS, 16L, fsName);
                fragSeg.set(ValueLayout.JAVA_LONG, 24L, fsBytes.length);
                fragSeg.set(ValueLayout.JAVA_LONG, 32L, 0L);
                fragSeg.set(ValueLayout.ADDRESS, 40L, MemorySegment.NULL);
                fragSeg.set(ValueLayout.JAVA_LONG, 48L, ctCount);
                fragSeg.set(ValueLayout.ADDRESS, 56L, ctArray);
            }

            // WGPURenderPipelineDescriptor (168 bytes)
            MemorySegment desc = arena.allocate(168L, 8L);
            desc.set(ValueLayout.ADDRESS, 0L, MemorySegment.NULL);
            desc.set(ValueLayout.ADDRESS, 8L, MemorySegment.NULL);
            desc.set(ValueLayout.JAVA_LONG, 16L, 0L);
            desc.set(ValueLayout.ADDRESS, 24L, isNull(pipelineLayout) ? MemorySegment.NULL : pipelineLayout);

            // vertex (WGPUVertexState at offset 32, size 64)
            desc.set(ValueLayout.ADDRESS, 32L, MemorySegment.NULL);
            desc.set(ValueLayout.ADDRESS, 40L, vertexModule);
            desc.set(ValueLayout.ADDRESS, 48L, vsName);
            desc.set(ValueLayout.JAVA_LONG, 56L, vsBytes.length);
            desc.set(ValueLayout.JAVA_LONG, 64L, 0L);
            desc.set(ValueLayout.ADDRESS, 72L, MemorySegment.NULL);
            desc.set(ValueLayout.JAVA_LONG, 80L, vbCount);
            desc.set(ValueLayout.ADDRESS, 88L, vbArray);

            // primitive (WGPUPrimitiveState at offset 96, size 32)
            desc.set(ValueLayout.ADDRESS, 96L, MemorySegment.NULL);
            desc.set(ValueLayout.JAVA_INT, 104L, topology);
            desc.set(ValueLayout.JAVA_INT, 108L, 0);
            desc.set(ValueLayout.JAVA_INT, 112L, frontFace);
            desc.set(ValueLayout.JAVA_INT, 116L, cullMode);
            desc.set(ValueLayout.JAVA_INT, 120L, 0);

            // depthStencil (offset 128)
            desc.set(ValueLayout.ADDRESS, 128L, depthSeg);

            // multisample (WGPUMultisampleState at offset 136, size 24)
            desc.set(ValueLayout.ADDRESS, 136L, MemorySegment.NULL);
            desc.set(ValueLayout.JAVA_INT, 144L, 1);
            desc.set(ValueLayout.JAVA_INT, 148L, 0xFFFFFFFF);
            desc.set(ValueLayout.JAVA_INT, 152L, 0);

            // fragment (offset 160)
            desc.set(ValueLayout.ADDRESS, 160L, fragSeg);

            return (MemorySegment) this.wgpuDeviceCreateRenderPipeline.invokeExact(device, desc);
        } catch (Throwable t) {
            LOGGER.error("wgpuDeviceCreateRenderPipeline (full) failed", t);
            return MemorySegment.NULL;
        }
    }

        public MemorySegment createBuffer(final MemorySegment device, final long usage, final long size) {
        if (this.wgpuDeviceCreateBuffer == null || isNull(device) || size <= 0L) {
            return MemorySegment.NULL;
        }
        long alignedSize = Math.max(16L, (size + 15L) & ~15L);
        long effectiveUsage = usage != 0L ? usage : (WgpuConstants.BUFFER_USAGE_COPY_DST | WgpuConstants.BUFFER_USAGE_COPY_SRC);
        try (Arena arena = Arena.ofConfined()) {
            // WGPUBufferDescriptor (48 bytes, align 8)
            MemorySegment desc = arena.allocate(48L, 8L);
            desc.set(ValueLayout.ADDRESS, 0L, MemorySegment.NULL);
            desc.set(ValueLayout.ADDRESS, 8L, MemorySegment.NULL);
            desc.set(ValueLayout.JAVA_LONG, 16L, 0L);
            desc.set(ValueLayout.JAVA_LONG, 24L, effectiveUsage);
            desc.set(ValueLayout.JAVA_LONG, 32L, alignedSize);
            desc.set(ValueLayout.JAVA_INT, 40L, 0);
            return (MemorySegment) this.wgpuDeviceCreateBuffer.invokeExact(device, desc);
        } catch (Throwable t) {
            LOGGER.error("wgpuDeviceCreateBuffer failed (size={}, usage=0x{})", alignedSize, Long.toHexString(effectiveUsage), t);
            return MemorySegment.NULL;
        }
    }

    public MemorySegment createTexture(
        final MemorySegment device,
        final long usage,
        final int dimension,
        final int width,
        final int height,
        final int depthOrLayers,
        final int format,
        final int mipLevelCount
    ) {
        if (this.wgpuDeviceCreateTexture == null || isNull(device) || width <= 0 || height <= 0 || depthOrLayers <= 0) {
            return MemorySegment.NULL;
        }
        long effectiveUsage = usage != 0L ? usage : (WgpuConstants.TEXTURE_USAGE_TEXTURE_BINDING | WgpuConstants.TEXTURE_USAGE_COPY_DST);
        try (Arena arena = Arena.ofConfined()) {
            // WGPUTextureDescriptor (80 bytes, align 8)
            MemorySegment desc = arena.allocate(80L, 8L);
            desc.set(ValueLayout.ADDRESS, 0L, MemorySegment.NULL);
            desc.set(ValueLayout.ADDRESS, 8L, MemorySegment.NULL);
            desc.set(ValueLayout.JAVA_LONG, 16L, 0L);
            desc.set(ValueLayout.JAVA_LONG, 24L, effectiveUsage);
            desc.set(ValueLayout.JAVA_INT, 32L, dimension);
            desc.set(ValueLayout.JAVA_INT, 36L, width);
            desc.set(ValueLayout.JAVA_INT, 40L, height);
            desc.set(ValueLayout.JAVA_INT, 44L, depthOrLayers);
            desc.set(ValueLayout.JAVA_INT, 48L, format);
            desc.set(ValueLayout.JAVA_INT, 52L, Math.max(1, mipLevelCount));
            desc.set(ValueLayout.JAVA_INT, 56L, 1);
            desc.set(ValueLayout.JAVA_LONG, 64L, 0L);
            desc.set(ValueLayout.ADDRESS, 72L, MemorySegment.NULL);
            return (MemorySegment) this.wgpuDeviceCreateTexture.invokeExact(device, desc);
        } catch (Throwable t) {
            LOGGER.error("wgpuDeviceCreateTexture failed ({}x{}x{}, format={})", width, height, depthOrLayers, format, t);
            return MemorySegment.NULL;
        }
    }

    public MemorySegment textureCreateView(
        final MemorySegment texture,
        final int format,
        final int dimension,
        final int baseMipLevel,
        final int mipLevelCount,
        final int baseArrayLayer,
        final int arrayLayerCount,
        final int aspect
    ) {
        if (this.wgpuTextureCreateView == null || isNull(texture)) {
            return MemorySegment.NULL;
        }
        try (Arena arena = Arena.ofConfined()) {
            // WGPUTextureViewDescriptor (64 bytes, align 8)
            MemorySegment desc = arena.allocate(64L, 8L);
            desc.set(ValueLayout.ADDRESS, 0L, MemorySegment.NULL);
            desc.set(ValueLayout.ADDRESS, 8L, MemorySegment.NULL);
            desc.set(ValueLayout.JAVA_LONG, 16L, 0L);
            desc.set(ValueLayout.JAVA_INT, 24L, format);
            desc.set(ValueLayout.JAVA_INT, 28L, dimension);
            desc.set(ValueLayout.JAVA_INT, 32L, Math.max(0, baseMipLevel));
            desc.set(ValueLayout.JAVA_INT, 36L, Math.max(1, mipLevelCount));
            desc.set(ValueLayout.JAVA_INT, 40L, Math.max(0, baseArrayLayer));
            desc.set(ValueLayout.JAVA_INT, 44L, Math.max(1, arrayLayerCount));
            desc.set(ValueLayout.JAVA_INT, 48L, aspect);
            desc.set(ValueLayout.JAVA_LONG, 56L, 0L);
            return (MemorySegment) this.wgpuTextureCreateView.invokeExact(texture, desc);
        } catch (Throwable t) {
            LOGGER.error("wgpuTextureCreateView failed", t);
            return MemorySegment.NULL;
        }
    }

    public MemorySegment createSampler(
        final MemorySegment device,
        final int addressModeU,
        final int addressModeV,
        final int magFilter,
        final int minFilter,
        final float lodMaxClamp,
        final int maxAnisotropy
    ) {
        if (this.wgpuDeviceCreateSampler == null || isNull(device)) {
            return MemorySegment.NULL;
        }
        int effectiveMaxAniso = Math.max(1, Math.min(16, maxAnisotropy));
        int effectiveMag = effectiveMaxAniso > 1 ? WgpuConstants.FILTER_MODE_LINEAR : magFilter;
        int effectiveMin = effectiveMaxAniso > 1 ? WgpuConstants.FILTER_MODE_LINEAR : minFilter;
        int effectiveMip = effectiveMaxAniso > 1 ? WgpuConstants.FILTER_MODE_LINEAR : minFilter;
        float effectiveLodMax = Float.isFinite(lodMaxClamp) ? Math.max(0.0F, lodMaxClamp) : 32.0F;
        try (Arena arena = Arena.ofConfined()) {
            // WGPUSamplerDescriptor (64 bytes, align 8)
            MemorySegment desc = arena.allocate(64L, 8L);
            desc.set(ValueLayout.ADDRESS, 0L, MemorySegment.NULL);
            desc.set(ValueLayout.ADDRESS, 8L, MemorySegment.NULL);
            desc.set(ValueLayout.JAVA_LONG, 16L, 0L);
            desc.set(ValueLayout.JAVA_INT, 24L, addressModeU);
            desc.set(ValueLayout.JAVA_INT, 28L, addressModeV);
            desc.set(ValueLayout.JAVA_INT, 32L, addressModeU);
            desc.set(ValueLayout.JAVA_INT, 36L, effectiveMag);
            desc.set(ValueLayout.JAVA_INT, 40L, effectiveMin);
            desc.set(ValueLayout.JAVA_INT, 44L, effectiveMip);
            desc.set(ValueLayout.JAVA_FLOAT, 48L, 0.0F);
            desc.set(ValueLayout.JAVA_FLOAT, 52L, effectiveLodMax);
            desc.set(ValueLayout.JAVA_INT, 56L, 0);
            desc.set(ValueLayout.JAVA_SHORT, 60L, (short) effectiveMaxAniso);
            return (MemorySegment) this.wgpuDeviceCreateSampler.invokeExact(device, desc);
        } catch (Throwable t) {
            LOGGER.error("wgpuDeviceCreateSampler failed", t);
            return MemorySegment.NULL;
        }
    }

    public void queueWriteTexture(
        final MemorySegment queue,
        final MemorySegment texture,
        final int mipLevel,
        final int originX,
        final int originY,
        final int originZ,
        final MemorySegment data,
        final long dataSize,
        final int bytesPerRow,
        final int rowsPerImage,
        final int width,
        final int height,
        final int depthOrLayers
    ) {
        if (this.wgpuQueueWriteTexture == null || isNull(queue) || isNull(texture) || dataSize <= 0L || width <= 0 || height <= 0) {
            return;
        }
        try {
            NativeScratch scratch = THREAD_SCRATCH.get();
            // WGPUTexelCopyTextureInfo (32 bytes, align 8)
            MemorySegment dst = scratch.texDst;
            dst.set(ValueLayout.ADDRESS, 0L, texture);
            dst.set(ValueLayout.JAVA_INT, 8L, mipLevel);
            dst.set(ValueLayout.JAVA_INT, 12L, originX);
            dst.set(ValueLayout.JAVA_INT, 16L, originY);
            dst.set(ValueLayout.JAVA_INT, 20L, originZ);
            dst.set(ValueLayout.JAVA_INT, 24L, WgpuConstants.TEXTURE_ASPECT_ALL);

            // WGPUTexelCopyBufferLayout (16 bytes, align 8)
            MemorySegment layout = scratch.texLayout;
            layout.set(ValueLayout.JAVA_LONG, 0L, 0L);
            layout.set(ValueLayout.JAVA_INT, 8L, bytesPerRow);
            layout.set(ValueLayout.JAVA_INT, 12L, rowsPerImage);

            // WGPUExtent3D (12 bytes, align 4)
            MemorySegment writeSize = scratch.texExtent;
            writeSize.set(ValueLayout.JAVA_INT, 0L, width);
            writeSize.set(ValueLayout.JAVA_INT, 4L, height);
            writeSize.set(ValueLayout.JAVA_INT, 8L, Math.max(1, depthOrLayers));

            this.wgpuQueueWriteTexture.invokeExact(queue, dst, data, dataSize, layout, writeSize);
        } catch (Throwable t) {
            LOGGER.error("wgpuQueueWriteTexture failed ({}x{}, bytesPerRow={})", width, height, bytesPerRow, t);
        }
    }

    public MemorySegment createCommandEncoder(final MemorySegment device) {
        if (this.wgpuDeviceCreateCommandEncoder == null || isNull(device)) {
            return MemorySegment.NULL;
        }
        try {
            return (MemorySegment) this.wgpuDeviceCreateCommandEncoder.invokeExact(device, MemorySegment.NULL);
        } catch (Throwable t) {
            LOGGER.error("wgpuDeviceCreateCommandEncoder failed", t);
            return MemorySegment.NULL;
        }
    }

    public MemorySegment beginRenderPassClear(
        final MemorySegment encoder,
        final MemorySegment colorView,
        final double r,
        final double g,
        final double b,
        final double a
    ) {
        if (this.wgpuCommandEncoderBeginRenderPass == null || isNull(encoder) || isNull(colorView)) {
            return MemorySegment.NULL;
        }
        try (Arena arena = Arena.ofConfined()) {
            // WGPURenderPassColorAttachment (72 bytes)
            MemorySegment attachment = arena.allocate(72L, 8L);
            attachment.set(ValueLayout.ADDRESS, 0L, MemorySegment.NULL);
            attachment.set(ValueLayout.ADDRESS, 8L, colorView);
            attachment.set(ValueLayout.JAVA_INT, 16L, WgpuConstants.DEPTH_SLICE_UNDEFINED);
            attachment.set(ValueLayout.ADDRESS, 24L, MemorySegment.NULL);
            attachment.set(ValueLayout.JAVA_INT, 32L, WgpuConstants.LOAD_OP_CLEAR);
            attachment.set(ValueLayout.JAVA_INT, 36L, WgpuConstants.STORE_OP_STORE);
            attachment.set(ValueLayout.JAVA_DOUBLE, 40L, r);
            attachment.set(ValueLayout.JAVA_DOUBLE, 48L, g);
            attachment.set(ValueLayout.JAVA_DOUBLE, 56L, b);
            attachment.set(ValueLayout.JAVA_DOUBLE, 64L, a);

            // WGPURenderPassDescriptor (64 bytes)
            MemorySegment desc = arena.allocate(64L, 8L);
            desc.set(ValueLayout.ADDRESS, 0L, MemorySegment.NULL);
            desc.set(ValueLayout.ADDRESS, 8L, MemorySegment.NULL);
            desc.set(ValueLayout.JAVA_LONG, 16L, 0L);
            desc.set(ValueLayout.JAVA_LONG, 24L, 1L);
            desc.set(ValueLayout.ADDRESS, 32L, attachment);
            desc.set(ValueLayout.ADDRESS, 40L, MemorySegment.NULL);
            desc.set(ValueLayout.ADDRESS, 48L, MemorySegment.NULL);
            desc.set(ValueLayout.ADDRESS, 56L, MemorySegment.NULL);

            return (MemorySegment) this.wgpuCommandEncoderBeginRenderPass.invokeExact(encoder, desc);
        } catch (Throwable t) {
            LOGGER.error("wgpuCommandEncoderBeginRenderPass failed", t);
            return MemorySegment.NULL;
        }
    }

    public void renderPassSetPipeline(final MemorySegment pass, final MemorySegment pipeline) {
        if (this.wgpuRenderPassEncoderSetPipeline == null || isNull(pass) || isNull(pipeline)) {
            return;
        }
        try {
            this.wgpuRenderPassEncoderSetPipeline.invokeExact(pass, pipeline);
        } catch (Throwable t) {
            LOGGER.error("wgpuRenderPassEncoderSetPipeline failed", t);
        }
    }

    public void renderPassDraw(final MemorySegment pass, final int vertexCount, final int instanceCount, final int firstVertex, final int firstInstance) {
        if (this.wgpuRenderPassEncoderDraw == null || isNull(pass) || vertexCount <= 0 || instanceCount <= 0) {
            return;
        }
        try {
            this.wgpuRenderPassEncoderDraw.invokeExact(pass, vertexCount, instanceCount, firstVertex, firstInstance);
        } catch (Throwable t) {
            LOGGER.error("wgpuRenderPassEncoderDraw failed", t);
        }
    }

    public MemorySegment commandEncoderFinish(final MemorySegment encoder) {
        if (this.wgpuCommandEncoderFinish == null || isNull(encoder)) {
            return MemorySegment.NULL;
        }
        try {
            return (MemorySegment) this.wgpuCommandEncoderFinish.invokeExact(encoder, MemorySegment.NULL);
        } catch (Throwable t) {
            LOGGER.error("wgpuCommandEncoderFinish failed", t);
            return MemorySegment.NULL;
        }
    }

    public void queueSubmitOne(final MemorySegment queue, final MemorySegment commandBuffer) {
        if (this.wgpuQueueSubmit == null || isNull(queue) || isNull(commandBuffer)) {
            return;
        }
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment arr = arena.allocate(ValueLayout.ADDRESS);
            arr.set(ValueLayout.ADDRESS, 0L, commandBuffer);
            this.wgpuQueueSubmit.invokeExact(queue, 1L, arr);
        } catch (Throwable t) {
            LOGGER.error("wgpuQueueSubmit failed", t);
        }
    }

    public void adapterRelease(final MemorySegment adapter) {
        invokeVoidHandle(this.wgpuAdapterRelease, adapter);
    }

    public MemorySegment deviceGetQueue(final MemorySegment device) {
        if (this.wgpuDeviceGetQueue == null || isNull(device)) {
            return MemorySegment.NULL;
        }
        try {
            return (MemorySegment) this.wgpuDeviceGetQueue.invokeExact(device);
        } catch (Throwable t) {
            LOGGER.error("wgpuDeviceGetQueue failed", t);
            return MemorySegment.NULL;
        }
    }

    public void deviceRelease(final MemorySegment device) {
        invokeVoidHandle(this.wgpuDeviceRelease, device);
    }

    public void queueWriteBuffer(final MemorySegment queue, final MemorySegment buffer, final long offset, final MemorySegment data, final long size) {
        long alignedSize = size & ~3L;
        if (this.wgpuQueueWriteBuffer == null || isNull(queue) || isNull(buffer) || offset < 0L || (offset & 3L) != 0L || alignedSize <= 0L) {
            return;
        }
        try {
            this.wgpuQueueWriteBuffer.invokeExact(queue, buffer, offset, data, alignedSize);
        } catch (Throwable t) {
            LOGGER.error("wgpuQueueWriteBuffer failed (offset={}, size={})", offset, alignedSize, t);
        }
    }

    public void queueRelease(final MemorySegment queue) {
        invokeVoidHandle(this.wgpuQueueRelease, queue);
    }

    public void bufferDestroy(final MemorySegment buffer) {
        invokeVoidHandle(this.wgpuBufferDestroy, buffer);
    }

    public void bufferRelease(final MemorySegment buffer) {
        invokeVoidHandle(this.wgpuBufferRelease, buffer);
    }

    public void textureDestroy(final MemorySegment texture) {
        invokeVoidHandle(this.wgpuTextureDestroy, texture);
    }

    public void textureRelease(final MemorySegment texture) {
        invokeVoidHandle(this.wgpuTextureRelease, texture);
    }

    public void textureViewRelease(final MemorySegment view) {
        invokeVoidHandle(this.wgpuTextureViewRelease, view);
    }

    public void samplerRelease(final MemorySegment sampler) {
        invokeVoidHandle(this.wgpuSamplerRelease, sampler);
    }

    public void shaderModuleRelease(final MemorySegment module) {
        invokeVoidHandle(this.wgpuShaderModuleRelease, module);
    }

    public void renderPipelineRelease(final MemorySegment pipeline) {
        invokeVoidHandle(this.wgpuRenderPipelineRelease, pipeline);
    }

    public void commandEncoderRelease(final MemorySegment encoder) {
        invokeVoidHandle(this.wgpuCommandEncoderRelease, encoder);
    }

    public void commandBufferRelease(final MemorySegment commandBuffer) {
        invokeVoidHandle(this.wgpuCommandBufferRelease, commandBuffer);
    }

    public void renderPassEncoderEnd(final MemorySegment renderPass) {
        invokeVoidHandle(this.wgpuRenderPassEncoderEnd, renderPass);
    }

    public void renderPassEncoderRelease(final MemorySegment renderPass) {
        invokeVoidHandle(this.wgpuRenderPassEncoderRelease, renderPass);
    }

    public void surfaceRelease(final MemorySegment surface) {
        invokeVoidHandle(this.wgpuSurfaceRelease, surface);
    }

    public MemorySegment createBindGroupLayout(final MemorySegment device, final List<BindGroupLayoutEntryDesc> entries) {
        if (this.wgpuDeviceCreateBindGroupLayout == null || isNull(device) || entries == null || entries.isEmpty()) {
            return MemorySegment.NULL;
        }
        try (Arena arena = Arena.ofConfined()) {
            int count = entries.size();
            // WGPUBindGroupLayoutEntry = 120 bytes, align 8 (webgpu.h v24+/v29 includes bindingArraySize)
            MemorySegment entryArray = arena.allocate(120L * count, 8L);
            for (int i = 0; i < count; i++) {
                BindGroupLayoutEntryDesc e = entries.get(i);
                long base = i * 120L;
                entryArray.set(ValueLayout.ADDRESS, base, MemorySegment.NULL);          // nextInChain (0)
                entryArray.set(ValueLayout.JAVA_INT, base + 8L, e.binding());           // binding (8)
                entryArray.set(ValueLayout.JAVA_LONG, base + 16L, e.visibility());      // visibility (16)
                entryArray.set(ValueLayout.JAVA_INT, base + 24L, 0);                    // bindingArraySize (24)

                // buffer (offset 32, 24 bytes)
                entryArray.set(ValueLayout.ADDRESS, base + 32L, MemorySegment.NULL);
                entryArray.set(ValueLayout.JAVA_INT, base + 40L,
                    e.kind() == BindGroupLayoutEntryDesc.KIND_UNIFORM_BUFFER ? WgpuConstants.BUFFER_BINDING_TYPE_UNIFORM
                    : e.kind() == BindGroupLayoutEntryDesc.KIND_STORAGE_BUFFER ? WgpuConstants.BUFFER_BINDING_TYPE_READ_ONLY_STORAGE
                    : WgpuConstants.BUFFER_BINDING_TYPE_BINDING_NOT_USED);
                entryArray.set(ValueLayout.JAVA_INT, base + 44L,
                    e.kind() == BindGroupLayoutEntryDesc.KIND_UNIFORM_BUFFER && e.hasDynamicOffset() ? 1 : 0);
                entryArray.set(ValueLayout.JAVA_LONG, base + 48L, 0L);

                // sampler (offset 56, 16 bytes)
                entryArray.set(ValueLayout.ADDRESS, base + 56L, MemorySegment.NULL);
                entryArray.set(ValueLayout.JAVA_INT, base + 64L,
                    e.kind() == BindGroupLayoutEntryDesc.KIND_SAMPLER ? WgpuConstants.SAMPLER_BINDING_TYPE_FILTERING
                    : WgpuConstants.SAMPLER_BINDING_TYPE_BINDING_NOT_USED);

                // texture (offset 72, 24 bytes)
                entryArray.set(ValueLayout.ADDRESS, base + 72L, MemorySegment.NULL);
                entryArray.set(ValueLayout.JAVA_INT, base + 80L,
                    e.kind() == BindGroupLayoutEntryDesc.KIND_TEXTURE ? WgpuConstants.TEXTURE_SAMPLE_TYPE_FLOAT
                    : WgpuConstants.TEXTURE_SAMPLE_TYPE_BINDING_NOT_USED);
                entryArray.set(ValueLayout.JAVA_INT, base + 84L,
                    e.kind() == BindGroupLayoutEntryDesc.KIND_TEXTURE ? e.viewDimension()
                    : WgpuConstants.TEXTURE_VIEW_DIMENSION_UNDEFINED);
                entryArray.set(ValueLayout.JAVA_INT, base + 88L, 0);

                // storageTexture (offset 96, 24 bytes)
                entryArray.set(ValueLayout.ADDRESS, base + 96L, MemorySegment.NULL);
                entryArray.set(ValueLayout.JAVA_INT, base + 104L, WgpuConstants.STORAGE_TEXTURE_ACCESS_BINDING_NOT_USED);
                entryArray.set(ValueLayout.JAVA_INT, base + 108L, WgpuConstants.TEXTURE_FORMAT_UNDEFINED);
                entryArray.set(ValueLayout.JAVA_INT, base + 112L, WgpuConstants.TEXTURE_VIEW_DIMENSION_UNDEFINED);
            }

            // WGPUBindGroupLayoutDescriptor (40 bytes, align 8)
            MemorySegment desc = arena.allocate(40L, 8L);
            desc.set(ValueLayout.ADDRESS, 0L, MemorySegment.NULL);
            desc.set(ValueLayout.ADDRESS, 8L, MemorySegment.NULL);
            desc.set(ValueLayout.JAVA_LONG, 16L, 0L);
            desc.set(ValueLayout.JAVA_LONG, 24L, count);
            desc.set(ValueLayout.ADDRESS, 32L, entryArray);

            return (MemorySegment) this.wgpuDeviceCreateBindGroupLayout.invokeExact(device, desc);
        } catch (Throwable t) {
            LOGGER.error("wgpuDeviceCreateBindGroupLayout failed (entries={})", entries.size(), t);
            return MemorySegment.NULL;
        }
    }

    public MemorySegment createPipelineLayout(final MemorySegment device, final MemorySegment bindGroupLayout) {
        if (this.wgpuDeviceCreatePipelineLayout == null || isNull(device) || isNull(bindGroupLayout)) {
            return MemorySegment.NULL;
        }
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment bglArray = arena.allocate(ValueLayout.ADDRESS);
            bglArray.set(ValueLayout.ADDRESS, 0L, bindGroupLayout);

            // WGPUPipelineLayoutDescriptor (48 bytes, align 8)
            MemorySegment desc = arena.allocate(48L, 8L);
            desc.set(ValueLayout.ADDRESS, 0L, MemorySegment.NULL);
            desc.set(ValueLayout.ADDRESS, 8L, MemorySegment.NULL);
            desc.set(ValueLayout.JAVA_LONG, 16L, 0L);
            desc.set(ValueLayout.JAVA_LONG, 24L, 1L);
            desc.set(ValueLayout.ADDRESS, 32L, bglArray);
            desc.set(ValueLayout.JAVA_INT, 40L, 0);

            return (MemorySegment) this.wgpuDeviceCreatePipelineLayout.invokeExact(device, desc);
        } catch (Throwable t) {
            LOGGER.error("wgpuDeviceCreatePipelineLayout failed", t);
            return MemorySegment.NULL;
        }
    }

    private static final class NativeScratch {
        private final Arena arena = Arena.ofAuto();
        MemorySegment bindGroupDesc = this.arena.allocate(48L, 8L);
        MemorySegment bindGroupEntries = this.arena.allocate(56L * 32, 8L);
        int bindGroupCapacity = 32;
        MemorySegment bindGroupDynOffsets = this.arena.allocate(4L * 16, 4L);
        int dynOffsetCapacity = 16;

        MemorySegment ensureBindGroupDynOffsets(final int count) {
            if (count > this.dynOffsetCapacity) {
                int newCap = Math.max(count, this.dynOffsetCapacity * 2);
                this.bindGroupDynOffsets = this.arena.allocate(4L * newCap, 4L);
                this.dynOffsetCapacity = newCap;
            }
            return this.bindGroupDynOffsets;
        }
        MemorySegment passDesc = this.arena.allocate(64L, 8L);
        MemorySegment passColorAttachments = this.arena.allocate(72L * 8, 8L);
        int colorCapacity = 8;
        MemorySegment passDepthAttachment = this.arena.allocate(48L, 8L);
        MemorySegment texDst = this.arena.allocate(32L, 8L);
        MemorySegment texLayout = this.arena.allocate(16L, 8L);
        MemorySegment texExtent = this.arena.allocate(12L, 4L);

        MemorySegment ensureBindGroupEntries(final int count) {
            if (count > this.bindGroupCapacity) {
                int newCap = Math.max(count, this.bindGroupCapacity * 2);
                this.bindGroupEntries = this.arena.allocate(56L * newCap, 8L);
                this.bindGroupCapacity = newCap;
            }
            return this.bindGroupEntries;
        }

        MemorySegment ensureColorAttachments(final int count) {
            if (count > this.colorCapacity) {
                int newCap = Math.max(count, this.colorCapacity * 2);
                this.passColorAttachments = this.arena.allocate(72L * newCap, 8L);
                this.colorCapacity = newCap;
            }
            return this.passColorAttachments;
        }
    }

    private static final ThreadLocal<NativeScratch> THREAD_SCRATCH = ThreadLocal.withInitial(NativeScratch::new);

    public MemorySegment createBindGroupDirect(
        final MemorySegment device,
        final MemorySegment bindGroupLayout,
        final int count,
        final int[] bindings,
        final MemorySegment[] buffers,
        final long[] offsets,
        final long[] sizes,
        final MemorySegment[] samplers,
        final MemorySegment[] textureViews
    ) {
        if (this.wgpuDeviceCreateBindGroup == null || isNull(device) || isNull(bindGroupLayout) || count <= 0) {
            return MemorySegment.NULL;
        }
        try {
            NativeScratch scratch = THREAD_SCRATCH.get();
            MemorySegment entryArray = scratch.ensureBindGroupEntries(count);
            for (int i = 0; i < count; i++) {
                long base = i * 56L;
                entryArray.set(ValueLayout.ADDRESS, base, MemorySegment.NULL);
                entryArray.set(ValueLayout.JAVA_INT, base + 8L, bindings[i]);
                MemorySegment buf = buffers[i];
                entryArray.set(ValueLayout.ADDRESS, base + 16L, buf == null || isNull(buf) ? MemorySegment.NULL : buf);
                entryArray.set(ValueLayout.JAVA_LONG, base + 24L, offsets[i]);
                entryArray.set(ValueLayout.JAVA_LONG, base + 32L, sizes[i]);
                MemorySegment smp = samplers[i];
                entryArray.set(ValueLayout.ADDRESS, base + 40L, smp == null || isNull(smp) ? MemorySegment.NULL : smp);
                MemorySegment tv = textureViews[i];
                entryArray.set(ValueLayout.ADDRESS, base + 48L, tv == null || isNull(tv) ? MemorySegment.NULL : tv);
            }

            MemorySegment desc = scratch.bindGroupDesc;
            desc.set(ValueLayout.ADDRESS, 0L, MemorySegment.NULL);
            desc.set(ValueLayout.ADDRESS, 8L, MemorySegment.NULL);
            desc.set(ValueLayout.JAVA_LONG, 16L, 0L);
            desc.set(ValueLayout.ADDRESS, 24L, bindGroupLayout);
            desc.set(ValueLayout.JAVA_LONG, 32L, count);
            desc.set(ValueLayout.ADDRESS, 40L, entryArray);

            return (MemorySegment) this.wgpuDeviceCreateBindGroup.invokeExact(device, desc);
        } catch (Throwable t) {
            LOGGER.error("wgpuDeviceCreateBindGroup (direct) failed (entries={})", count, t);
            return MemorySegment.NULL;
        }
    }

    public MemorySegment createBindGroup(
        final MemorySegment device,
        final MemorySegment bindGroupLayout,
        final List<BindGroupEntryDesc> entries
    ) {
        if (this.wgpuDeviceCreateBindGroup == null || isNull(device) || isNull(bindGroupLayout) || entries == null || entries.isEmpty()) {
            return MemorySegment.NULL;
        }
        try {
            int count = entries.size();
            NativeScratch scratch = THREAD_SCRATCH.get();
            MemorySegment entryArray = scratch.ensureBindGroupEntries(count);
            for (int i = 0; i < count; i++) {
                BindGroupEntryDesc e = entries.get(i);
                long base = i * 56L;
                entryArray.set(ValueLayout.ADDRESS, base, MemorySegment.NULL);
                entryArray.set(ValueLayout.JAVA_INT, base + 8L, e.binding());
                entryArray.set(ValueLayout.ADDRESS, base + 16L, isNull(e.buffer()) ? MemorySegment.NULL : e.buffer());
                entryArray.set(ValueLayout.JAVA_LONG, base + 24L, e.offset());
                entryArray.set(ValueLayout.JAVA_LONG, base + 32L, e.size());
                entryArray.set(ValueLayout.ADDRESS, base + 40L, isNull(e.sampler()) ? MemorySegment.NULL : e.sampler());
                entryArray.set(ValueLayout.ADDRESS, base + 48L, isNull(e.textureView()) ? MemorySegment.NULL : e.textureView());
            }

            MemorySegment desc = scratch.bindGroupDesc;
            desc.set(ValueLayout.ADDRESS, 0L, MemorySegment.NULL);
            desc.set(ValueLayout.ADDRESS, 8L, MemorySegment.NULL);
            desc.set(ValueLayout.JAVA_LONG, 16L, 0L);
            desc.set(ValueLayout.ADDRESS, 24L, bindGroupLayout);
            desc.set(ValueLayout.JAVA_LONG, 32L, count);
            desc.set(ValueLayout.ADDRESS, 40L, entryArray);

            return (MemorySegment) this.wgpuDeviceCreateBindGroup.invokeExact(device, desc);
        } catch (Throwable t) {
            LOGGER.error("wgpuDeviceCreateBindGroup failed (entries={})", entries.size(), t);
            return MemorySegment.NULL;
        }
    }

    public record ColorAttachmentDesc(MemorySegment view, int loadOp, int storeOp, double r, double g, double b, double a) {}

    public record DepthAttachmentDesc(MemorySegment view, int depthLoadOp, int depthStoreOp, float depthClear, boolean hasStencil) {}

    public MemorySegment beginRenderPass(
        final MemorySegment encoder,
        final List<ColorAttachmentDesc> colorAttachments,
        final DepthAttachmentDesc depthAttachment
    ) {
        if (this.wgpuCommandEncoderBeginRenderPass == null || isNull(encoder)) {
            return MemorySegment.NULL;
        }
        if ((colorAttachments == null || colorAttachments.isEmpty()) && depthAttachment == null) {
            return MemorySegment.NULL;
        }
        try {
            NativeScratch scratch = THREAD_SCRATCH.get();
            int cc = colorAttachments != null ? colorAttachments.size() : 0;
            MemorySegment colorArray = MemorySegment.NULL;
            if (cc > 0) {
                colorArray = scratch.ensureColorAttachments(cc);
                for (int i = 0; i < cc; i++) {
                    ColorAttachmentDesc c = colorAttachments.get(i);
                    long base = i * 72L;
                    colorArray.set(ValueLayout.ADDRESS, base, MemorySegment.NULL);
                    colorArray.set(ValueLayout.ADDRESS, base + 8L, c.view());
                    colorArray.set(ValueLayout.JAVA_INT, base + 16L, WgpuConstants.DEPTH_SLICE_UNDEFINED);
                    colorArray.set(ValueLayout.ADDRESS, base + 24L, MemorySegment.NULL);
                    colorArray.set(ValueLayout.JAVA_INT, base + 32L, c.loadOp());
                    colorArray.set(ValueLayout.JAVA_INT, base + 36L, c.storeOp());
                    colorArray.set(ValueLayout.JAVA_DOUBLE, base + 40L, c.r());
                    colorArray.set(ValueLayout.JAVA_DOUBLE, base + 48L, c.g());
                    colorArray.set(ValueLayout.JAVA_DOUBLE, base + 56L, c.b());
                    colorArray.set(ValueLayout.JAVA_DOUBLE, base + 64L, c.a());
                }
            }

            MemorySegment depthSeg = MemorySegment.NULL;
            if (depthAttachment != null && !isNull(depthAttachment.view())) {
                depthSeg = scratch.passDepthAttachment;
                depthSeg.set(ValueLayout.ADDRESS, 0L, MemorySegment.NULL);
                depthSeg.set(ValueLayout.ADDRESS, 8L, depthAttachment.view());
                depthSeg.set(ValueLayout.JAVA_INT, 16L, depthAttachment.depthLoadOp());
                depthSeg.set(ValueLayout.JAVA_INT, 20L, depthAttachment.depthStoreOp());
                depthSeg.set(ValueLayout.JAVA_FLOAT, 24L, depthAttachment.depthClear());
                depthSeg.set(ValueLayout.JAVA_INT, 28L, 0);
                depthSeg.set(ValueLayout.JAVA_INT, 32L, depthAttachment.hasStencil() ? WgpuConstants.LOAD_OP_CLEAR : WgpuConstants.LOAD_OP_UNDEFINED);
                depthSeg.set(ValueLayout.JAVA_INT, 36L, depthAttachment.hasStencil() ? WgpuConstants.STORE_OP_STORE : WgpuConstants.STORE_OP_UNDEFINED);
                depthSeg.set(ValueLayout.JAVA_INT, 40L, 0);
                depthSeg.set(ValueLayout.JAVA_INT, 44L, 0);
            }

            MemorySegment desc = scratch.passDesc;
            desc.set(ValueLayout.ADDRESS, 0L, MemorySegment.NULL);
            desc.set(ValueLayout.ADDRESS, 8L, MemorySegment.NULL);
            desc.set(ValueLayout.JAVA_LONG, 16L, 0L);
            desc.set(ValueLayout.JAVA_LONG, 24L, cc);
            desc.set(ValueLayout.ADDRESS, 32L, colorArray);
            desc.set(ValueLayout.ADDRESS, 40L, depthSeg);
            desc.set(ValueLayout.ADDRESS, 48L, MemorySegment.NULL);
            desc.set(ValueLayout.ADDRESS, 56L, MemorySegment.NULL);

            return (MemorySegment) this.wgpuCommandEncoderBeginRenderPass.invokeExact(encoder, desc);
        } catch (Throwable t) {
            LOGGER.error("wgpuCommandEncoderBeginRenderPass (full) failed", t);
            return MemorySegment.NULL;
        }
    }

    public void renderPassSetVertexBuffer(final MemorySegment pass, final int slot, final MemorySegment buffer, final long offset, final long size) {
        if (this.wgpuRenderPassEncoderSetVertexBuffer == null || isNull(pass) || isNull(buffer) || size <= 0L) {
            return;
        }
        try {
            this.wgpuRenderPassEncoderSetVertexBuffer.invokeExact(pass, slot, buffer, offset, size);
        } catch (Throwable t) {
            LOGGER.error("wgpuRenderPassEncoderSetVertexBuffer failed (slot={})", slot, t);
        }
    }

    public void renderPassSetIndexBuffer(final MemorySegment pass, final MemorySegment buffer, final int format, final long offset, final long size) {
        if (this.wgpuRenderPassEncoderSetIndexBuffer == null || isNull(pass) || isNull(buffer) || size <= 0L) {
            return;
        }
        try {
            this.wgpuRenderPassEncoderSetIndexBuffer.invokeExact(pass, buffer, format, offset, size);
        } catch (Throwable t) {
            LOGGER.error("wgpuRenderPassEncoderSetIndexBuffer failed", t);
        }
    }

    public void renderPassSetViewport(final MemorySegment pass, final float x, final float y, final float width, final float height, final float minDepth, final float maxDepth) {
        if (this.wgpuRenderPassEncoderSetViewport == null || isNull(pass) || width <= 0.0F || height <= 0.0F) {
            return;
        }
        try {
            this.wgpuRenderPassEncoderSetViewport.invokeExact(pass, x, y, width, height, minDepth, maxDepth);
        } catch (Throwable t) {
            LOGGER.error("wgpuRenderPassEncoderSetViewport failed", t);
        }
    }

    public void renderPassSetScissorRect(final MemorySegment pass, final int x, final int y, final int width, final int height) {
        if (this.wgpuRenderPassEncoderSetScissorRect == null || isNull(pass) || width <= 0 || height <= 0) {
            return;
        }
        try {
            this.wgpuRenderPassEncoderSetScissorRect.invokeExact(pass, x, y, width, height);
        } catch (Throwable t) {
            LOGGER.error("wgpuRenderPassEncoderSetScissorRect failed", t);
        }
    }

    public void renderPassDrawIndexed(final MemorySegment pass, final int indexCount, final int instanceCount, final int firstIndex, final int baseVertex, final int firstInstance) {
        if (this.wgpuRenderPassEncoderDrawIndexed == null || isNull(pass) || indexCount <= 0) {
            return;
        }
        try {
            this.wgpuRenderPassEncoderDrawIndexed.invokeExact(pass, indexCount, instanceCount, firstIndex, baseVertex, firstInstance);
        } catch (Throwable t) {
            LOGGER.error("wgpuRenderPassEncoderDrawIndexed failed", t);
        }
    }

    public boolean supportsMultiDrawIndexedIndirect() {
        return this.wgpuRenderPassEncoderMultiDrawIndexedIndirect != null;
    }

    public boolean supportsDrawIndexedIndirect() {
        return this.wgpuRenderPassEncoderDrawIndexedIndirect != null;
    }

    public void renderPassDrawIndexedIndirect(final MemorySegment pass, final MemorySegment indirectBuffer, final long indirectOffset) {
        if (this.wgpuRenderPassEncoderDrawIndexedIndirect == null || isNull(pass) || isNull(indirectBuffer)) {
            return;
        }
        try {
            this.wgpuRenderPassEncoderDrawIndexedIndirect.invokeExact(pass, indirectBuffer, indirectOffset);
        } catch (Throwable t) {
            LOGGER.error("wgpuRenderPassEncoderDrawIndexedIndirect failed", t);
        }
    }

    public void renderPassMultiDrawIndexedIndirect(final MemorySegment pass, final MemorySegment indirectBuffer, final long offset, final int count) {
        if (this.wgpuRenderPassEncoderMultiDrawIndexedIndirect == null || isNull(pass) || isNull(indirectBuffer) || count <= 0) {
            return;
        }
        try {
            this.wgpuRenderPassEncoderMultiDrawIndexedIndirect.invokeExact(pass, indirectBuffer, offset, count);
        } catch (Throwable t) {
            LOGGER.error("wgpuRenderPassEncoderMultiDrawIndexedIndirect failed", t);
        }
    }

    public void renderPassSetBindGroup(final MemorySegment pass, final int groupIndex, final MemorySegment bindGroup) {
        if (this.wgpuRenderPassEncoderSetBindGroup == null || isNull(pass) || isNull(bindGroup)) {
            return;
        }
        try {
            this.wgpuRenderPassEncoderSetBindGroup.invokeExact(pass, groupIndex, bindGroup, 0L, MemorySegment.NULL);
        } catch (Throwable t) {
            LOGGER.error("wgpuRenderPassEncoderSetBindGroup failed (group={})", groupIndex, t);
        }
    }

    public void renderPassSetBindGroup(
        final MemorySegment pass,
        final int groupIndex,
        final MemorySegment bindGroup,
        final int dynamicOffsetCount,
        final int[] dynamicOffsets
    ) {
        if (this.wgpuRenderPassEncoderSetBindGroup == null || isNull(pass) || isNull(bindGroup)) {
            return;
        }
        if (dynamicOffsetCount <= 0 || dynamicOffsets == null) {
            renderPassSetBindGroup(pass, groupIndex, bindGroup);
            return;
        }
        try {
            NativeScratch scratch = THREAD_SCRATCH.get();
            MemorySegment offsetsSeg = scratch.ensureBindGroupDynOffsets(dynamicOffsetCount);
            for (int i = 0; i < dynamicOffsetCount; i++) {
                offsetsSeg.set(ValueLayout.JAVA_INT, i * 4L, dynamicOffsets[i]);
            }
            this.wgpuRenderPassEncoderSetBindGroup.invokeExact(pass, groupIndex, bindGroup, (long) dynamicOffsetCount, offsetsSeg);
        } catch (Throwable t) {
            LOGGER.error("wgpuRenderPassEncoderSetBindGroup (dynamic) failed (group={}, count={})", groupIndex, dynamicOffsetCount, t);
        }
    }

    public void bindGroupLayoutRelease(final MemorySegment layout) {
        invokeVoidHandle(this.wgpuBindGroupLayoutRelease, layout);
    }

    public void pipelineLayoutRelease(final MemorySegment layout) {
        invokeVoidHandle(this.wgpuPipelineLayoutRelease, layout);
    }

    public void bindGroupRelease(final MemorySegment bindGroup) {
        invokeVoidHandle(this.wgpuBindGroupRelease, bindGroup);
    }

    public void querySetRelease(final MemorySegment querySet) {
        invokeVoidHandle(this.wgpuQuerySetRelease, querySet);
    }

    public static boolean isNull(final MemorySegment segment) {
        return segment == null || segment.address() == 0L;
    }

    private static MemorySegment allocString(final Arena arena, final String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        MemorySegment seg = arena.allocate(bytes.length + 1L, 1L);
        seg.copyFrom(MemorySegment.ofArray(bytes));
        seg.set(ValueLayout.JAVA_BYTE, bytes.length, (byte) 0);
        return seg;
    }

    private static void invokeVoidHandle(final MethodHandle handle, final MemorySegment arg) {
        if (handle == null || isNull(arg)) {
            return;
        }
        try {
            handle.invokeExact(arg);
        } catch (Throwable t) {
            LOGGER.warn("Native release/void call failed", t);
        }
    }
}
