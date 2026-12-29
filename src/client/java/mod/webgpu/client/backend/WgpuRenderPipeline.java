package mod.webgpu.client.backend;

import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.backend.api.BackendRenderPipeline;
import java.lang.foreign.MemorySegment;
import java.util.List;
import mod.webgpu.client.nativeapi.WgpuNative;

/**
 * WebGPU-backed render pipeline wrapper holding compiled vertex/fragment WGSL shader module handles.
 */
public final class WgpuRenderPipeline implements BackendRenderPipeline {
    private final WgpuDevice device;
    private final CompiledRenderPipeline.CreateInfo createInfo;
    private final MemorySegment nativeHandle;
    private final MemorySegment bindGroupLayout;
    private final MemorySegment pipelineLayout;
    private final List<WgpuNative.BindGroupLayoutEntryDesc> bindGroupLayoutEntries;
    private final MemorySegment vertexShaderModule;
    private final MemorySegment fragmentShaderModule;
    private boolean closed;

    public WgpuRenderPipeline(
        final WgpuDevice device,
        final CompiledRenderPipeline.CreateInfo createInfo,
        final MemorySegment nativeHandle
    ) {
        this(device, createInfo, nativeHandle, MemorySegment.NULL, MemorySegment.NULL, List.of(), MemorySegment.NULL, MemorySegment.NULL);
    }

    public WgpuRenderPipeline(
        final WgpuDevice device,
        final CompiledRenderPipeline.CreateInfo createInfo,
        final MemorySegment nativeHandle,
        final MemorySegment vertexShaderModule,
        final MemorySegment fragmentShaderModule
    ) {
        this(device, createInfo, nativeHandle, MemorySegment.NULL, MemorySegment.NULL, List.of(), vertexShaderModule, fragmentShaderModule);
    }

    public WgpuRenderPipeline(
        final WgpuDevice device,
        final CompiledRenderPipeline.CreateInfo createInfo,
        final MemorySegment nativeHandle,
        final MemorySegment bindGroupLayout,
        final MemorySegment pipelineLayout,
        final List<WgpuNative.BindGroupLayoutEntryDesc> bindGroupLayoutEntries,
        final MemorySegment vertexShaderModule,
        final MemorySegment fragmentShaderModule
    ) {
        this.device = device;
        this.createInfo = createInfo;
        this.nativeHandle = nativeHandle;
        this.bindGroupLayout = bindGroupLayout;
        this.pipelineLayout = pipelineLayout;
        this.bindGroupLayoutEntries = bindGroupLayoutEntries != null ? List.copyOf(bindGroupLayoutEntries) : List.of();
        this.vertexShaderModule = vertexShaderModule;
        this.fragmentShaderModule = fragmentShaderModule;
    }

    public CompiledRenderPipeline.CreateInfo createInfo() {
        return this.createInfo;
    }

    public MemorySegment nativeHandle() {
        return this.nativeHandle;
    }

    public MemorySegment bindGroupLayout() {
        return this.bindGroupLayout;
    }

    public MemorySegment pipelineLayout() {
        return this.pipelineLayout;
    }

    public List<WgpuNative.BindGroupLayoutEntryDesc> bindGroupLayoutEntries() {
        return this.bindGroupLayoutEntries;
    }

    public MemorySegment vertexShaderModule() {
        return this.vertexShaderModule;
    }

    public MemorySegment fragmentShaderModule() {
        return this.fragmentShaderModule;
    }

    public boolean hasShaderModules() {
        return (this.vertexShaderModule != null && this.vertexShaderModule.address() != 0L)
            || (this.fragmentShaderModule != null && this.fragmentShaderModule.address() != 0L);
    }

    @Override
    public boolean isClosed() {
        return this.closed;
    }

    @Override
    public void close() {
        if (!this.closed) {
            this.closed = true;
            // Shared vertex/fragment WGSL modules are owned by WgpuShaderLibrary.
            this.device.releaseRenderPipelineHandle(this.nativeHandle);
            this.device.releasePipelineLayoutHandle(this.pipelineLayout);
            this.device.releaseBindGroupLayoutHandle(this.bindGroupLayout);
        }
    }
}
