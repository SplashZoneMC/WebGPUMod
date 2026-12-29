package mod.webgpu.client.backend;

import com.mojang.renderpearl.api.device.BackendCreationException;
import com.mojang.renderpearl.api.device.GpuBackend;
import com.mojang.renderpearl.api.device.GpuDebugOptions;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.frontend.FrontendGpuDevice;
import java.io.IOException;
import java.lang.foreign.SymbolLookup;
import mod.webgpu.client.nativeapi.WgpuNative;
import mod.webgpu.client.nativeapi.WgpuNativeLoader;
import org.jspecify.annotations.Nullable;
import org.lwjgl.sdl.SDLVideo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * WebGPU GpuBackend implementation registered into Minecraft 26.4's PreferredGraphicsApi.
 */
public final class WgpuBackend implements GpuBackend {
    private static final Logger LOGGER = LoggerFactory.getLogger("WebGPUMod/Backend");
    private static volatile boolean active;

    private boolean libraryLoaded;
    private @Nullable WgpuNative nativeApi;
    private @Nullable BackendCreationException libraryLoadFailure;

    public static boolean isActive() {
        return active;
    }

    @Override
    public String getName() {
        return "WebGPU";
    }

    @Override
    public void loadLibrary() throws BackendCreationException {
        if (this.libraryLoaded) {
            return;
        }
        if (this.libraryLoadFailure != null) {
            throw this.libraryLoadFailure;
        }
        try {
            SymbolLookup lookup = WgpuNativeLoader.load();
            WgpuNative api = new WgpuNative(lookup);
            if (!api.hasCoreSymbols()) {
                this.libraryLoadFailure = new BackendCreationException(
                    "wgpu_native loaded, but required core WebGPU symbols are missing",
                    BackendCreationException.Reason.PLATFORM_ERROR
                );
                WgpuNativeLoader.unload();
                throw this.libraryLoadFailure;
            }
            this.nativeApi = api;
            this.libraryLoaded = true;
            LOGGER.info("WebGPU backend library ready (platform: {}, wgpuGetVersion: 0x{})",
                WgpuNativeLoader.getLoadedPlatform(),
                Integer.toHexString(api.getVersion()));
        } catch (IOException | UnsupportedOperationException e) {
            this.libraryLoadFailure = new BackendCreationException(
                "WebGPU native library could not be loaded: " + e.getMessage(),
                BackendCreationException.Reason.PLATFORM_ERROR
            );
            throw this.libraryLoadFailure;
        }
    }

    @Override
    public void unloadLibrary() {
        if (this.libraryLoaded) {
            this.nativeApi = null;
            this.libraryLoaded = false;
            WgpuNativeLoader.unload();
            LOGGER.info("Unloaded WebGPU backend library");
        }
    }

    @Override
    public long createWindow(final @Nullable String title, final int width, final int height, final long flags) {
        return SDLVideo.SDL_CreateWindow(title, width, height, flags);
    }

    @Override
    public GpuDevice createDevice(
        final String applicationName,
        final int applicationVersion,
        final GpuDebugOptions debugOptions
    ) throws BackendCreationException {
        if (!this.libraryLoaded || this.nativeApi == null) {
            throw new BackendCreationException(
                "WebGPU library not loaded before createDevice()",
                BackendCreationException.Reason.PLATFORM_ERROR
            );
        }
        WgpuDevice backendDevice = new WgpuDevice(this, this.nativeApi, debugOptions);
        active = true;
        return new FrontendGpuDevice(backendDevice, debugOptions);
    }
}
