package mod.webgpu.client.backend;

import com.mojang.renderpearl.api.commands.GpuQueryPool;
import java.lang.foreign.MemorySegment;
import java.util.OptionalLong;

/**
 * WebGPU timestamp query pool implementation.
 */
public final class WgpuQueryPool implements GpuQueryPool {
    private final WgpuDevice device;
    private final int size;
    private final MemorySegment nativeHandle;
    private final long[] values;
    private final boolean[] present;
    private boolean closed;

    public WgpuQueryPool(final WgpuDevice device, final int size, final MemorySegment nativeHandle) {
        this.device = device;
        this.size = size;
        this.nativeHandle = nativeHandle;
        this.values = new long[size];
        this.present = new boolean[size];
    }

    public void recordTimestamp(final int index, final long timestampNanos) {
        if (index >= 0 && index < this.size) {
            this.values[index] = timestampNanos;
            this.present[index] = true;
        }
    }

    @Override
    public int size() {
        return this.size;
    }

    @Override
    public OptionalLong getValue(final int index) {
        if (index < 0 || index >= this.size || !this.present[index]) {
            return OptionalLong.empty();
        }
        return OptionalLong.of(this.values[index]);
    }

    @Override
    public OptionalLong[] getValues(final int index, final int count) {
        OptionalLong[] out = new OptionalLong[count];
        for (int i = 0; i < count; i++) {
            out[i] = this.getValue(index + i);
        }
        return out;
    }

    @Override
    public void close() {
        if (!this.closed) {
            this.closed = true;
            this.device.releaseQuerySetHandle(this.nativeHandle);
        }
    }
}
