package mod.webgpu.client.backend;

import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.pipeline.SpvModule;
import java.io.IOException;
import java.io.InputStream;
import java.lang.foreign.MemorySegment;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import mod.webgpu.client.nativeapi.WgpuConstants;
import mod.webgpu.client.nativeapi.WgpuNative;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Loads and compiles the WGSL shaders bundled under /assets/webgpumod/shaders/
 * and matches them to Minecraft 26.4 RenderPearl SpvModule descriptors.
 */
public final class WgpuShaderLibrary {
    private static final Logger LOGGER = LoggerFactory.getLogger("WebGPUMod/Shaders");
    private static final String BASE_PATH = "/assets/webgpumod/shaders/";
    private static final Pattern BINDING_PATTERN = Pattern.compile(
        "@group\\s*\\(\\s*0\\s*\\)\\s*@binding\\s*\\(\\s*(\\d+)\\s*\\)\\s*var\\s*(?:<\\s*([^>]+?)\\s*>)?\\s*\\w+\\s*:\\s*([^;=\\s]+)"
    );

    private final WgpuNative nativeApi;
    private final Map<String, @Nullable String> sourceCache = new ConcurrentHashMap<>();
    private final Map<String, MemorySegment> moduleCache = new ConcurrentHashMap<>();
    private final Set<String> loggedMissing = ConcurrentHashMap.newKeySet();

    public WgpuShaderLibrary(final WgpuNative nativeApi) {
        this.nativeApi = nativeApi;
    }

    /**
     * Resolves a RenderPearl SpvModule name and ShaderType into a relative resource path
     * under /assets/webgpumod/shaders/.
     */
    public static String resolveResourcePath(final String rawName, final ShaderType type) {
        String name = rawName.trim();

        // Strip namespace (e.g. "minecraft:core/gui" -> "core/gui")
        int colon = name.indexOf(':');
        if (colon >= 0) {
            name = name.substring(colon + 1);
        }

        // Strip any variant/debug suffix after '#' or ' '
        int hash = name.indexOf('#');
        if (hash >= 0) {
            name = name.substring(0, hash);
        }
        int space = name.indexOf(' ');
        if (space >= 0) {
            name = name.substring(0, space);
        }

        // Strip leading slashes and optional "shaders/" prefix
        while (name.startsWith("/")) {
            name = name.substring(1);
        }
        if (name.startsWith("shaders/")) {
            name = name.substring("shaders/".length());
        }

        // Strip already-present .wgsl extension
        if (name.endsWith(".wgsl")) {
            name = name.substring(0, name.length() - ".wgsl".length());
        }

        // Ensure .vsh / .fsh suffix matches ShaderType
        String ext = type.getExtension(); // ".vsh" or ".fsh"
        if (!name.endsWith(".vsh") && !name.endsWith(".fsh")) {
            name = name + ext;
        }

        return name + ".wgsl";
    }

    /**
     * Loads the WGSL source text for the given SpvModule, or returns null if no file matches.
     */
    public @Nullable String loadSource(final SpvModule module) {
        String relPath = resolveResourcePath(module.name(), module.type());
        return loadSourceByRelativePath(relPath, module.name());
    }

    public @Nullable String loadSourceByRelativePath(final String relPath, final String originalName) {
        String cached = this.sourceCache.get(relPath);
        if (cached != null) {
            return cached;
        }
        if (this.sourceCache.containsKey(relPath)) {
            return null;
        }

        String loaded = readResource(BASE_PATH + relPath);
        if (loaded == null && !relPath.contains("/")) {
            loaded = readResource(BASE_PATH + "core/" + relPath);
            if (loaded == null) {
                loaded = readResource(BASE_PATH + "post/" + relPath);
            }
        }

        if (loaded != null) {
            this.sourceCache.put(relPath, loaded);
            return loaded;
        }

        // Remember miss so we don't spam disk/logs on every pipeline compile
        if (this.loggedMissing.add(relPath)) {
            LOGGER.debug("No WGSL shader file found for '{}' (tried {})", originalName, BASE_PATH + relPath);
        }
        return null;
    }

    /**
     * Gets or compiles a native WGPUShaderModule for the given SpvModule.
     * Returns MemorySegment.NULL if the GPU device is not ready yet or no matching WGSL file exists.
     */
    public MemorySegment getOrCompile(final MemorySegment gpuDevice, final SpvModule module) {
        String relPath = resolveResourcePath(module.name(), module.type());
        return getOrCompileByRelativePath(gpuDevice, relPath, module.name());
    }

    public MemorySegment getOrCompileByRelativePath(final MemorySegment gpuDevice, final String relPath, final String originalName) {
        if (WgpuNative.isNull(gpuDevice)) {
            return MemorySegment.NULL;
        }

        MemorySegment cached = this.moduleCache.get(relPath);
        if (cached != null) {
            return cached;
        }

        String source = loadSourceByRelativePath(relPath, originalName);
        if (source == null || source.isBlank()) {
            return MemorySegment.NULL;
        }

                if (relPath.endsWith(".vsh.wgsl")) {
            // Dokulardaki satır düzeni Minecraft'ın beklediği gibi olsun diye Y'yi çevir.
            source = source.replace("return out;", "out.position.y = -out.position.y;\n    return out;");
        }
        MemorySegment handle = this.nativeApi.createShaderModuleWGSL(gpuDevice, source);
        if (!WgpuNative.isNull(handle)) {
            this.moduleCache.put(relPath, handle);
            LOGGER.info("Compiled WGSL shader '{}' -> handle 0x{}", relPath, Long.toHexString(handle.address()));
            return handle;
        }

        LOGGER.warn("Failed to compile WGSL shader '{}'", relPath);
        return MemorySegment.NULL;
    }

    public MemorySegment getOrCompileWithAlphaCutout(
        final MemorySegment gpuDevice,
        final SpvModule module,
        final float alphaCutoutThreshold
    ) {
        if (alphaCutoutThreshold <= 0.0F || WgpuNative.isNull(gpuDevice)) {
            return getOrCompile(gpuDevice, module);
        }
        String relPath = resolveResourcePath(module.name(), module.type());
        String cacheKey = relPath + "#alphaCutout=" + alphaCutoutThreshold;
        MemorySegment cached = this.moduleCache.get(cacheKey);
        if (cached != null) {
            return cached;
        }
        String source = loadSourceByRelativePath(relPath, module.name());
        if (source == null || source.isBlank()) {
            return MemorySegment.NULL;
        }
        if (source.contains("color *= vertexColor;")) {
            source = source.replace("color *= vertexColor;", "color *= vertexColor;\n    if (color.a < " + alphaCutoutThreshold + ") { discard; }");
        } else if (source.contains("var color = textureSample(Sampler0, Sampler0Sampler, texCoord0);")) {
            source = source.replace(
                "var color = textureSample(Sampler0, Sampler0Sampler, texCoord0);",
                "var color = textureSample(Sampler0, Sampler0Sampler, texCoord0);\n    if (color.a < " + alphaCutoutThreshold + ") { discard; }"
            );
        }
        MemorySegment handle = this.nativeApi.createShaderModuleWGSL(gpuDevice, source);
        if (!WgpuNative.isNull(handle)) {
            this.moduleCache.put(cacheKey, handle);
            LOGGER.info("Compiled WGSL shader '{}' (alphaCutout={}) -> handle 0x{}", relPath, alphaCutoutThreshold, Long.toHexString(handle.address()));
            return handle;
        }
        LOGGER.warn("Failed to compile WGSL shader '{}' (alphaCutout={})", relPath, alphaCutoutThreshold);
        return MemorySegment.NULL;
    }

    /**
     * Parses @group(0) @binding(N) declarations directly from vertex and fragment WGSL sources
     * so the WGPUBindGroupLayout always matches the shader's real binding numbers and types.
     */
    public static List<WgpuNative.BindGroupLayoutEntryDesc> extractGroup0Bindings(
        final @Nullable String vsSource,
        final @Nullable String fsSource
    ) {
        Map<Integer, WgpuNative.BindGroupLayoutEntryDesc> map = new TreeMap<>();
        scanBindings(vsSource, WgpuConstants.SHADER_STAGE_VERTEX, map);
        scanBindings(fsSource, WgpuConstants.SHADER_STAGE_FRAGMENT, map);
        return new ArrayList<>(map.values());
    }

    private static void scanBindings(
        final @Nullable String source,
        final long stage,
        final Map<Integer, WgpuNative.BindGroupLayoutEntryDesc> out
    ) {
        if (source == null || source.isBlank()) {
            return;
        }
        Matcher matcher = BINDING_PATTERN.matcher(source);
        while (matcher.find()) {
            int binding;
            try {
                binding = Integer.parseInt(matcher.group(1));
            } catch (NumberFormatException ignored) {
                continue;
            }
            String addrSpace = matcher.group(2);
            String typeName = matcher.group(3);
            int kind;
            int viewDim = WgpuConstants.TEXTURE_VIEW_DIMENSION_UNDEFINED;

            if (addrSpace != null && addrSpace.startsWith("uniform")) {
                kind = WgpuNative.BindGroupLayoutEntryDesc.KIND_UNIFORM_BUFFER;
            } else if (addrSpace != null && addrSpace.startsWith("storage")) {
                kind = WgpuNative.BindGroupLayoutEntryDesc.KIND_STORAGE_BUFFER;
            } else if (typeName.startsWith("sampler")) {
                kind = WgpuNative.BindGroupLayoutEntryDesc.KIND_SAMPLER;
            } else if (typeName.startsWith("texture_")) {
                kind = WgpuNative.BindGroupLayoutEntryDesc.KIND_TEXTURE;
                if (typeName.startsWith("texture_cube_array")) {
                    viewDim = WgpuConstants.TEXTURE_VIEW_DIMENSION_CUBE_ARRAY;
                } else if (typeName.startsWith("texture_cube")) {
                    viewDim = WgpuConstants.TEXTURE_VIEW_DIMENSION_CUBE;
                } else if (typeName.startsWith("texture_2d_array")) {
                    viewDim = WgpuConstants.TEXTURE_VIEW_DIMENSION_2D_ARRAY;
                } else if (typeName.startsWith("texture_3d")) {
                    viewDim = WgpuConstants.TEXTURE_VIEW_DIMENSION_3D;
                } else {
                    viewDim = WgpuConstants.TEXTURE_VIEW_DIMENSION_2D;
                }
            } else {
                continue;
            }

            WgpuNative.BindGroupLayoutEntryDesc existing = out.get(binding);
            if (existing != null) {
                out.put(binding, new WgpuNative.BindGroupLayoutEntryDesc(
                    binding, existing.visibility() | stage, existing.kind(), existing.viewDimension()
                ));
            } else {
                out.put(binding, new WgpuNative.BindGroupLayoutEntryDesc(binding, stage, kind, viewDim));
            }
        }
    }

    public int compiledModuleCount() {
        return this.moduleCache.size();
    }

    public void closeAll() {
        for (MemorySegment handle : this.moduleCache.values()) {
            this.nativeApi.shaderModuleRelease(handle);
        }
        this.moduleCache.clear();
        this.sourceCache.clear();
        this.loggedMissing.clear();
    }

    private static @Nullable String readResource(final String resourcePath) {
        try (InputStream in = WgpuShaderLibrary.class.getResourceAsStream(resourcePath)) {
            if (in == null) {
                return null;
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOGGER.warn("Failed to read WGSL resource {}", resourcePath, e);
            return null;
        }
    }
}
