package mod.webgpu.client.backend;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.buffers.TransientMemory;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import mod.webgpu.client.nativeapi.WgpuNative;

/**
 * Transient memory allocator for the WebGPU backend.
 */
public final class WgpuTransientMemory implements TransientMemory {
    private static final int RING_SLOTS = 3;
    private static final int MAX_POOLED_PER_USAGE = 128;

    private final WgpuDevice device;
    @SuppressWarnings("unchecked")
    private final List<WgpuBuffer>[] ringInFlight = new List[RING_SLOTS];
    private final Map<Integer, List<WgpuBuffer>> freeByUsage = new HashMap<>();
    private int ringIndex;

    public WgpuTransientMemory(final WgpuDevice device) {
        this.device = device;
        for (int i = 0; i < RING_SLOTS; i++) {
            this.ringInFlight[i] = new ArrayList<>();
        }
    }

    private WgpuBuffer allocate(final long size, final @GpuBuffer.Usage int usage) {
        long needed = Math.max(1L, size);
        List<WgpuBuffer> pool = this.freeByUsage.get(usage);
        if (pool != null && !pool.isEmpty()) {
            int bestIdx = -1;
            long bestSize = Long.MAX_VALUE;
            for (int i = 0; i < pool.size(); i++) {
                WgpuBuffer candidate = pool.get(i);
                long cap = candidate.size();
                if (!candidate.isClosed() && cap >= needed && cap < bestSize) {
                    bestSize = cap;
                    bestIdx = i;
                    if (cap == needed) {
                        break;
                    }
                }
            }
            if (bestIdx >= 0) {
                WgpuBuffer reused = pool.remove(bestIdx);
                this.ringInFlight[this.ringIndex].add(reused);
                return reused;
            }
        }
        WgpuBuffer buffer = (WgpuBuffer) this.device.createBuffer(() -> "wgpu_transient", usage, needed);
        this.ringInFlight[this.ringIndex].add(buffer);
        return buffer;
    }

    private static long alignUp(final long value, final long alignment) {
        if (alignment <= 1L) {
            return value;
        }
        return (value + alignment - 1L) & ~(alignment - 1L);
    }

    private static long totalSize(final List<ByteBuffer> data) {
        long total = 0L;
        for (int i = 0; i < data.size(); i++) {
            total += data.get(i).remaining();
        }
        return total;
    }

    private GpuBufferSlice uploadCombined(final List<ByteBuffer> data, final long alignment, final @GpuBuffer.Usage int usage, final long minimumAllocation) {
        long total = totalSize(data);
        long needed = Math.max(minimumAllocation, alignUp(total, alignment));
        WgpuBuffer buffer = allocate(needed, usage);
        ByteBuffer dst = buffer.backingStorage().duplicate().order(ByteOrder.nativeOrder());
        dst.position(0);
        for (int i = 0; i < data.size(); i++) {
            dst.put(data.get(i).duplicate());
        }
        if (total > 0L && !WgpuNative.isNull(buffer.nativeHandle())) {
            ByteBuffer uploadView = buffer.backingStorage().duplicate().order(ByteOrder.nativeOrder());
            uploadView.position(0);
            uploadView.limit((int) Math.min(total, uploadView.capacity()));
            this.device.uploadBufferSlice(buffer.nativeHandle(), 0L, uploadView);
        }
        return buffer.slice(0L, total);
    }

    @Override
    public ByteBuffer allocateCpu(final long size, final long alignment, final long minimumAllocation, final long elementSize) {
        long alloc = Math.max(minimumAllocation, alignUp(size, alignment));
        return ByteBuffer.allocateDirect((int) Math.max(1L, alloc)).order(ByteOrder.nativeOrder());
    }

    @Override
    public GpuBufferSlice.MappedView allocateStaging(
        final long size, final long alignment, final @GpuBuffer.Usage int usage, final long minimumAllocation, final long elementSize
    ) {
        long alloc = Math.max(minimumAllocation, alignUp(size, alignment));
        WgpuBuffer buffer = allocate(alloc, usage | GpuBuffer.USAGE_MAP_WRITE | GpuBuffer.USAGE_COPY_SRC);
        return buffer.map(0L, size, false, true);
    }

    @Override
    public GpuBufferSlice allocateGpu(
        final long size, final long alignment, final @GpuBuffer.Usage int usage, final long minimumAllocation, final long elementSize
    ) {
        long alloc = Math.max(minimumAllocation, alignUp(size, alignment));
        return allocate(alloc, usage).slice(0L, size);
    }

    @Override
    public GpuBufferSlice.MappedView allocateGpuMapped(
        final long size, final long alignment, final @GpuBuffer.Usage int usage, final long minimumAllocation, final long elementSize
    ) {
        long alloc = Math.max(minimumAllocation, alignUp(size, alignment));
        WgpuBuffer buffer = allocate(alloc, usage | GpuBuffer.USAGE_MAP_WRITE);
        return buffer.map(0L, size, false, true);
    }

    @Override
    public GpuBufferSlice uploadStaging(
        final List<ByteBuffer> data, final long alignment, final @GpuBuffer.Usage int usage, final long minimumAllocation, final long elementSize
    ) {
        return uploadCombined(data, alignment, usage | GpuBuffer.USAGE_COPY_SRC, minimumAllocation);
    }

    @Override
    public GpuBufferSlice uploadGpu(
        final List<ByteBuffer> data, final long alignment, final @GpuBuffer.Usage int usage, final long minimumAllocation, final long elementSize
    ) {
        return uploadCombined(data, alignment, usage | GpuBuffer.USAGE_COPY_DST, minimumAllocation);
    }

    @Override
    public List<GpuBufferSlice> multiUploadStaging(final List<ByteBuffer> data, final long alignment, final @GpuBuffer.Usage int usage) {
        List<GpuBufferSlice> result = new ArrayList<>(data.size());
        for (int i = 0; i < data.size(); i++) {
            result.add(uploadStaging(data.get(i), alignment, usage));
        }
        return result;
    }

    @Override
    public List<GpuBufferSlice> multiUploadGpu(final List<ByteBuffer> data, final long alignment, final @GpuBuffer.Usage int usage) {
        List<GpuBufferSlice> result = new ArrayList<>(data.size());
        for (int i = 0; i < data.size(); i++) {
            result.add(uploadGpu(data.get(i), alignment, usage));
        }
        return result;
    }

    public void reset() {
        // Advance ring; buffers from 3 frames ago are safe to reuse on the GPU.
        this.ringIndex = (this.ringIndex + 1) % RING_SLOTS;
        List<WgpuBuffer> ready = this.ringInFlight[this.ringIndex];
        for (int i = 0; i < ready.size(); i++) {
            WgpuBuffer buffer = ready.get(i);
            if (buffer.isClosed()) {
                continue;
            }
            List<WgpuBuffer> pool = this.freeByUsage.computeIfAbsent(buffer.usage(), k -> new ArrayList<>());
            if (pool.size() < MAX_POOLED_PER_USAGE) {
                pool.add(buffer);
            } else {
                buffer.close();
            }
        }
        ready.clear();
    }
}