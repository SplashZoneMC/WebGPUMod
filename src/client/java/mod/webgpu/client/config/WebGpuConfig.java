package mod.webgpu.client.config;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import mod.webgpu.client.nativeapi.WgpuConstants;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Persistent configuration for WebGPU-specific settings (saved to config/webgpumod.properties).
 */
public final class WebGpuConfig {
    private static final Logger LOGGER = LoggerFactory.getLogger("WebGPUMod/Config");
    private static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("webgpumod.properties");

    private static volatile SubBackend subBackend = SubBackend.AUTO;
    private static volatile PresentModeSetting presentMode = PresentModeSetting.FIFO;
    private static volatile boolean bindGroupCache = true;
    private static volatile boolean multiDrawIndirect = false;
    private static boolean loaded;

    private WebGpuConfig() {
    }

    public static synchronized void ensureLoaded() {
        if (loaded) {
            return;
        }
        loaded = true;
        if (!Files.exists(CONFIG_PATH)) {
            save();
            return;
        }
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(CONFIG_PATH)) {
            props.load(in);
            subBackend = parseEnum(props.getProperty("subBackend"), SubBackend.values(), SubBackend.AUTO);
            presentMode = parseEnum(props.getProperty("presentMode"), PresentModeSetting.values(), PresentModeSetting.FIFO);
            bindGroupCache = Boolean.parseBoolean(props.getProperty("bindGroupCache", "true"));
            multiDrawIndirect = Boolean.parseBoolean(props.getProperty("multiDrawIndirect", "false"));
        } catch (IOException e) {
            LOGGER.warn("Failed to load {}: {}", CONFIG_PATH, e.getMessage());
        }
    }

    public static synchronized void save() {
        Properties props = new Properties();
        props.setProperty("subBackend", subBackend.name());
        props.setProperty("presentMode", presentMode.name());
        props.setProperty("bindGroupCache", Boolean.toString(bindGroupCache));
        props.setProperty("multiDrawIndirect", Boolean.toString(multiDrawIndirect));
        try {
            Files.createDirectories(CONFIG_PATH.getParent());
            try (OutputStream out = Files.newOutputStream(CONFIG_PATH)) {
                props.store(out, "WebGPUMod configuration");
            }
        } catch (IOException e) {
            LOGGER.warn("Failed to save {}: {}", CONFIG_PATH, e.getMessage());
        }
    }

    public static SubBackend getSubBackend() {
        ensureLoaded();
        return subBackend;
    }

    public static void setSubBackend(final SubBackend value) {
        ensureLoaded();
        subBackend = value;
    }

    public static PresentModeSetting getPresentMode() {
        ensureLoaded();
        return presentMode;
    }

    public static void setPresentMode(final PresentModeSetting value) {
        ensureLoaded();
        presentMode = value;
    }

    public static boolean isBindGroupCache() {
        ensureLoaded();
        return bindGroupCache;
    }

    public static void setBindGroupCache(final boolean value) {
        ensureLoaded();
        bindGroupCache = value;
    }

    public static boolean isMultiDrawIndirect() {
        ensureLoaded();
        return multiDrawIndirect;
    }

    public static void setMultiDrawIndirect(final boolean value) {
        ensureLoaded();
        multiDrawIndirect = value;
    }

    private static <E extends Enum<E>> E parseEnum(final String raw, final E[] values, final E fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        for (E v : values) {
            if (v.name().equalsIgnoreCase(raw.trim())) {
                return v;
            }
        }
        return fallback;
    }

    public enum SubBackend {
        AUTO("webgpu.option.subBackend.auto", WgpuConstants.BACKEND_TYPE_UNDEFINED),
        VULKAN("webgpu.option.subBackend.vulkan", WgpuConstants.BACKEND_TYPE_VULKAN),
        D3D12("webgpu.option.subBackend.d3d12", WgpuConstants.BACKEND_TYPE_D3D12),
        METAL("webgpu.option.subBackend.metal", WgpuConstants.BACKEND_TYPE_METAL);

        private final String key;
        private final int backendType;

        SubBackend(final String key, final int backendType) {
            this.key = key;
            this.backendType = backendType;
        }

        public Component caption() {
            return Component.translatable(this.key);
        }

        public int wgpuBackendType() {
            return this.backendType;
        }
    }

    public enum PresentModeSetting {
        FIFO("webgpu.option.presentMode.fifo"),
        MAILBOX("webgpu.option.presentMode.mailbox"),
        IMMEDIATE("webgpu.option.presentMode.immediate");

        private final String key;

        PresentModeSetting(final String key) {
            this.key = key;
        }

        public Component caption() {
            return Component.translatable(this.key);
        }
    }
}
