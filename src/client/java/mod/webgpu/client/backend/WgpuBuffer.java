package mod.webgpu.client.backend;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.backend.common.BaseGpuBuffer;
import java.lang.foreign.MemorySegment;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * WebGPU-backed GpuBuffer implementation with host shadow backing for direct map/copy semantics.
 */
public final class WgpuBuffer extends BaseGpuBuffer {
    private final WgpuDevice device;
    private final @Nullable Supplier<String> label;
    private final MemorySegment nativeHandle;
    private final ByteBuffer backingStorage;
    private boolean closed;

    public WgpuBuffer(
        final WgpuDevice device,
        final @Nullable Supplier<String> label,
        final @GpuBuffer.Usage int usage,
        final long size,
        final MemorySegment nativeHandle
    ) {
        super(usage, size);
        this.device = device;
        this.label = label;
        this.nativeHandle = nativeHandle;
        this.backingStorage = ByteBuffer.allocateDirect((int) Math.max(0L, size)).order(ByteOrder.nativeOrder());
    }

    public WgpuBuffer(
        final WgpuDevice device,
        final @Nullable Supplier<String> label,
        final @GpuBuffer.Usage int usage,
        final ByteBuffer initialData,
        final MemorySegment nativeHandle
    ) {
        this(device, label, usage, initialData.remaining(), nativeHandle);
        ByteBuffer dup = initialData.duplicate();
        this.backingStorage.put(dup);
        this.backingStorage.flip();
    }

    public MemorySegment nativeHandle() {
        return this.nativeHandle;
    }

    public ByteBuffer backingStorage() {
        return this.backingStorage;
    }

    public @Nullable String getLabel() {
        return this.label != null ? this.label.get() : null;
    }

    @Override
    public boolean isClosed() {
        return this.closed;
    }

        @Override
    public GpuBufferSlice.MappedView map(final long offset, final long length, final boolean read, final boolean write) {
        if (this.closed) {
            throw new IllegalStateException("Cannot map closed WgpuBuffer");
        }
        if (offset < 0L || length < 0L || offset + length > this.size()) {
            throw new IllegalArgumentException("Map range [" + offset + ", " + (offset + length) + ") outside buffer size " + this.size());
        }
        ByteBuffer view = this.backingStorage.duplicate().order(ByteOrder.nativeOrder());
        view.position((int) offset);
        view.limit((int) (offset + length));
        ByteBuffer slice = view.slice().order(ByteOrder.nativeOrder());
        GpuBufferSlice bufferSlice = this.slice(offset, length);
        return new GpuBufferSlice.MappedView(bufferSlice, slice, () -> {
            if (write && !this.closed && this.nativeHandle != null && this.nativeHandle.address() != 0L) {
                // slice'ın position'ı değişmiş olabilir; aralığın tamamını yeni bir görünümle yükle.
                ByteBuffer upload = this.backingStorage.duplicate();
                upload.limit((int) (offset + length));
                upload.position((int) offset);
                this.device.uploadBufferSlice(this.nativeHandle, offset, upload);
            }
        });
    }

    @Override
    public void close() {
        if (!this.closed) {
            this.closed = true;
            this.device.releaseBufferHandle(this.nativeHandle);
        }
    }
}
