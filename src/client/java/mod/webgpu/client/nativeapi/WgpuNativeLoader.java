package mod.webgpu.client.nativeapi;

import java.io.IOException;
import java.io.InputStream;
import java.lang.foreign.Arena;
import java.lang.foreign.SymbolLookup;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Extracts and loads the platform-specific wgpu_native shared library bundled inside the mod JAR
 * using Java 25's Foreign Function & Memory (FFM) API.
 */
public final class WgpuNativeLoader {
    private static final Logger LOGGER = LoggerFactory.getLogger("WebGPUMod/NativeLoader");
    private static Arena libraryArena;
    private static SymbolLookup symbolLookup;
    private static Path extractedPath;
    private static String loadedPlatform;

    private WgpuNativeLoader() {
    }

    public static synchronized String detectPlatform() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);

        String osName;
        if (os.contains("win")) {
            osName = "windows";
        } else if (os.contains("mac") || os.contains("darwin")) {
            osName = "macos";
        } else if (os.contains("linux")) {
            osName = "linux";
        } else {
            throw new UnsupportedOperationException("Unsupported OS for WebGPU native library: " + os);
        }

        String archName;
        if (arch.contains("aarch64") || arch.contains("arm64")) {
            archName = "aarch64";
        } else if (arch.contains("64") || arch.contains("amd64") || arch.contains("x86_64")) {
            archName = "x86_64";
        } else {
            throw new UnsupportedOperationException("Unsupported CPU architecture for WebGPU native library: " + arch);
        }

        return osName + "-" + archName;
    }

    public static synchronized String libraryFileName(final String platform) {
        if (platform.startsWith("windows-")) {
            return "wgpu_native.dll";
        } else if (platform.startsWith("macos-")) {
            return "libwgpu_native.dylib";
        } else {
            return "libwgpu_native.so";
        }
    }

    public static synchronized boolean isBundledForCurrentPlatform() {
        try {
            String platform = detectPlatform();
            String resourcePath = "/natives/" + platform + "/" + libraryFileName(platform);
            try (InputStream in = WgpuNativeLoader.class.getResourceAsStream(resourcePath)) {
                return in != null;
            }
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static synchronized SymbolLookup load() throws IOException {
        if (symbolLookup != null) {
            return symbolLookup;
        }

        String platform = detectPlatform();
        String fileName = libraryFileName(platform);
        String resourcePath = "/natives/" + platform + "/" + fileName;

        Path tempDir = Files.createTempDirectory("webgpumod-natives-");
        tempDir.toFile().deleteOnExit();
        Path targetFile = tempDir.resolve(fileName);
        targetFile.toFile().deleteOnExit();

        try (InputStream in = WgpuNativeLoader.class.getResourceAsStream(resourcePath)) {
            if (in == null) {
                throw new IOException("Bundled wgpu_native library not found at resource path: " + resourcePath);
            }
            Files.copy(in, targetFile, StandardCopyOption.REPLACE_EXISTING);
        }

        Arena arena = Arena.ofShared();
        try {
            SymbolLookup lookup = SymbolLookup.libraryLookup(targetFile, arena);
            libraryArena = arena;
            symbolLookup = lookup;
            extractedPath = targetFile;
            loadedPlatform = platform;
            LOGGER.info("Loaded wgpu_native for platform '{}' from {}", platform, targetFile);
            return lookup;
        } catch (Throwable t) {
            arena.close();
            throw new IOException("Failed to load wgpu_native library for " + platform + ": " + t.getMessage(), t);
        }
    }

    public static synchronized boolean isLoaded() {
        return symbolLookup != null;
    }

    public static synchronized SymbolLookup getLookup() {
        return symbolLookup;
    }

    public static synchronized String getLoadedPlatform() {
        return loadedPlatform;
    }

    public static synchronized Path getExtractedPath() {
        return extractedPath;
    }

    public static synchronized void unload() {
        if (libraryArena != null) {
            try {
                libraryArena.close();
            } catch (Throwable t) {
                LOGGER.warn("Error closing wgpu_native arena", t);
            }
            libraryArena = null;
            symbolLookup = null;
            loadedPlatform = null;
        }
    }
}
