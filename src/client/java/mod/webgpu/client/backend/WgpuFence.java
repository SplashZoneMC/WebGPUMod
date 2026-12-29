package mod.webgpu.client.backend;

import com.mojang.renderpearl.api.commands.GpuFence;

/**
 * WebGPU fence implementation.
 */
public final class WgpuFence implements GpuFence {
    private boolean closed;
    private volatile boolean completed;

    public WgpuFence(final boolean completed) {
        this.completed = completed;
    }

    public void markCompleted() {
        this.completed = true;
    }

    @Override
    public boolean awaitCompletion(final long timeoutNS) {
        return !this.closed && this.completed;
    }

    @Override
    public void close() {
        this.closed = true;
    }
}
