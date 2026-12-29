package mod.webgpu.client.backend;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.backend.common.BaseGpuTexture;
import java.lang.foreign.MemorySegment;
import org.jspecify.annotations.Nullable;

/**
 * WebGPU-backed GpuTexture implementation.
 */
public final class WgpuTexture extends BaseGpuTexture {
    private final WgpuDevice device;
    private final MemorySegment nativeHandle;
    private final int wgpuFormat;
    private boolean closed;

    public WgpuTexture(
        final WgpuDevice device,
        final @Nullable String label,
        final @GpuTexture.Usage int usage,
        final GpuFormat format,
        final int width,
        final int height,
        final int depthOrLayers,
        final int mipLevels,
        final MemorySegment nativeHandle
    ) {
        super(usage, label != null ? label : "wgpu_texture", format, width, height, depthOrLayers, mipLevels);
        this.device = device;
        this.nativeHandle = nativeHandle;
        this.wgpuFormat = WgpuFormat.toWgpuTextureFormat(format);
    }

    public MemorySegment nativeHandle() {
        return this.nativeHandle;
    }

    public int wgpuFormat() {
        return this.wgpuFormat;
    }

    @Override
    public boolean isClosed() {
        return this.closed;
    }

    @Override
    public void close() {
        if (!this.closed) {
            this.closed = true;
            this.device.releaseTextureHandle(this.nativeHandle);
        }
    }
}
