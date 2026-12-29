package mod.webgpu.client.backend;

import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.backend.common.BaseGpuTextureView;
import java.lang.foreign.MemorySegment;

/**
 * WebGPU-backed GpuTextureView implementation.
 */
public final class WgpuTextureView extends BaseGpuTextureView {
    private final WgpuDevice device;
    private final MemorySegment nativeHandle;
    private boolean closed;

    public WgpuTextureView(
        final WgpuDevice device,
        final GpuTexture texture,
        final int baseMipLevel,
        final int mipLevels,
        final MemorySegment nativeHandle
    ) {
        super(texture, baseMipLevel, mipLevels);
        this.device = device;
        this.nativeHandle = nativeHandle;
    }

    public MemorySegment nativeHandle() {
        return this.nativeHandle;
    }

    @Override
    public boolean isClosed() {
        return this.closed;
    }

    @Override
    public void close() {
        if (!this.closed) {
            this.closed = true;
            this.device.releaseTextureViewHandle(this.nativeHandle);
        }
    }
}
