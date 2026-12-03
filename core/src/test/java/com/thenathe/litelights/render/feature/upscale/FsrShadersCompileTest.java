package com.thenathe.litelights.render.feature.upscale;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.shaderc.Shaderc;
import org.lwjgl.util.spvc.Spvc;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Compiles every FSR shader the way the game does, without starting it: GLSL to SPIR-V with shaderc
 * (Vulkan 1.2, uniforms bound automatically, as {@code GlslCompiler} sets it up), then SPIR-V back
 * to GLSL 3.30 with SPIRV-Cross, as the OpenGL backend's {@code GlPipelineRecompiler} does before
 * handing the driver its code. A shader that needs anything beyond GLSL 3.30 there comes out with
 * an {@code #extension} line, which fails the test: the port is meant to need nothing a fragment
 * pass on OpenGL 3.3 lacks (no image stores, atomics or gathers).
 */
class FsrShadersCompileTest {
    private static final Path SHADERS = Path.of("src/main/resources/assets/litelights/shaders");
    private static final Pattern INCLUDE = Pattern.compile("(?m)^\\s*#include\\s*<litelights:([^>]+)>");
    /** Vulkan 1.2, as the game asks shaderc for (shaderc_env_version_vulkan_1_2). */
    private static final int VULKAN_1_2 = (1 << 22) | (2 << 12);
    private static final int GLSL_330 = 330;

    private record Variant(String shader, List<String> defines) {
    }

    private static final List<Variant> VARIANTS = List.of(
        new Variant("post/upscale/fsr1_easu.fsh", List.of()),
        new Variant("post/upscale/fsr_rcas.fsh", List.of()),
        new Variant("post/upscale/fsr3_reactive_from_scene.fsh", List.of()),
        new Variant("post/upscale/bilinear.fsh", List.of()),
        new Variant("post/upscale/fsr3_prepare_inputs.fsh", List.of()),
        new Variant("post/upscale/fsr3_depth_and_change.fsh", List.of()),
        new Variant("post/upscale/fsr3_shading_change_downsample.fsh", List.of()),
        new Variant("post/upscale/fsr3_shading_change.fsh", List.of()),
        new Variant("post/upscale/fsr3_prepare_reactivity.fsh", List.of()),
        new Variant("post/upscale/fsr3_luma_instability.fsh", List.of()),
        new Variant("post/upscale/fsr3_accumulate.fsh", List.of()),
        new Variant("post/upscale/fsr3_accumulate.fsh", List.of("FSR3_SHARPEN")));

    @Test
    void everyFsrShaderCompilesForVulkanAndCrossCompilesToGlsl330WithoutExtensions() throws IOException {
        List<String> failures = new ArrayList<>();
        for (Variant variant : VARIANTS) {
            String source = expand(SHADERS.resolve(variant.shader()), new HashSet<>());
            for (boolean zeroToOne : new boolean[] {true, false}) {
                List<String> defines = new ArrayList<>(variant.defines());
                if (zeroToOne) {
                    defines.add("RENDERPEARL_DEPTH_IS_ZERO_TO_ONE");
                }
                String label = variant.shader() + " " + defines;
                try {
                    String glsl = crossCompile(compile(source, defines, label), label);
                    for (String line : glsl.lines().toList()) {
                        if (line.startsWith("#extension") && !line.contains("GL_ARB_separate_shader_objects")) {
                            failures.add(label + " needs " + line);
                        }
                    }
                } catch (IllegalStateException failure) {
                    failures.add(failure.getMessage());
                }
            }
        }
        if (!failures.isEmpty()) {
            fail(String.join("\n", failures));
        }
    }

    @Test
    void theFsr3PushConstantBlockIsTheSizeJavaWrites() throws IOException {
        String block = Files.readString(SHADERS.resolve("include/upscale/fsr3.glsl"));
        Matcher matcher = Pattern.compile("uniform Fsr3 \\{([^}]*)}").matcher(block);
        assertTrue(matcher.find());
        long vectors = matcher.group(1).lines().filter(line -> line.trim().startsWith("vec4 ")).count();
        assertEquals(Fsr3Frame.BYTES, vectors * 16);
    }

    private static String expand(Path file, Set<String> seen) throws IOException {
        String text = Files.readString(file);
        Matcher matcher = INCLUDE.matcher(text);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            String name = matcher.group(1);
            String replacement = seen.add(name) ? expand(SHADERS.resolve("include").resolve(name), seen) : "";
            matcher.appendReplacement(result, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    /** GLSL to SPIR-V words, as the game's GlslCompiler does it. */
    private static int[] compile(String source, List<String> defines, String label) {
        long compiler = Shaderc.shaderc_compiler_initialize();
        long options = Shaderc.shaderc_compile_options_initialize();
        try {
            Shaderc.shaderc_compile_options_set_target_env(options, Shaderc.shaderc_target_env_vulkan, VULKAN_1_2);
            Shaderc.shaderc_compile_options_set_auto_bind_uniforms(options, true);
            Shaderc.shaderc_compile_options_set_optimization_level(options, Shaderc.shaderc_optimization_level_zero);
            for (String define : defines) {
                Shaderc.shaderc_compile_options_add_macro_definition(options, define, "");
            }
            long result = Shaderc.shaderc_compile_into_spv(compiler, source, Shaderc.shaderc_fragment_shader, label, "main", options);
            try {
                if (Shaderc.shaderc_result_get_compilation_status(result) != Shaderc.shaderc_compilation_status_success) {
                    throw new IllegalStateException(label + ": " + Shaderc.shaderc_result_get_error_message(result));
                }
                ByteBuffer bytes = Shaderc.shaderc_result_get_bytes(result);
                int[] words = new int[bytes.remaining() / 4];
                bytes.order(ByteOrder.nativeOrder()).asIntBuffer().get(words);
                return words;
            } finally {
                Shaderc.shaderc_result_release(result);
            }
        } finally {
            Shaderc.shaderc_compile_options_release(options);
            Shaderc.shaderc_compiler_release(compiler);
        }
    }

    /** SPIR-V to GLSL 3.30 with the OpenGL backend's options. */
    private static String crossCompile(int[] words, String label) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            PointerBuffer pointer = stack.mallocPointer(1);
            check(Spvc.spvc_context_create(pointer), label, "context");
            long context = pointer.get(0);
            try {
                var spirv = stack.mallocInt(words.length);
                spirv.put(words).flip();
                check(Spvc.spvc_context_parse_spirv(context, spirv, words.length, pointer), label, Spvc.spvc_context_get_last_error_string(context));
                long ir = pointer.get(0);
                check(Spvc.spvc_context_create_compiler(context, Spvc.SPVC_BACKEND_GLSL, ir, Spvc.SPVC_CAPTURE_MODE_TAKE_OWNERSHIP, pointer),
                    label, Spvc.spvc_context_get_last_error_string(context));
                long crossCompiler = pointer.get(0);
                check(Spvc.spvc_compiler_create_compiler_options(crossCompiler, pointer), label, "options");
                long options = pointer.get(0);
                Spvc.spvc_compiler_options_set_uint(options, Spvc.SPVC_COMPILER_OPTION_GLSL_VERSION, GLSL_330);
                Spvc.spvc_compiler_options_set_bool(options, Spvc.SPVC_COMPILER_OPTION_GLSL_ENABLE_420PACK_EXTENSION, false);
                Spvc.spvc_compiler_options_set_bool(options, Spvc.SPVC_COMPILER_OPTION_GLSL_EMIT_PUSH_CONSTANT_AS_UNIFORM_BUFFER, true);
                Spvc.spvc_compiler_options_set_bool(options, Spvc.SPVC_COMPILER_OPTION_GLSL_SUPPORT_NONZERO_BASE_INSTANCE, false);
                Spvc.spvc_compiler_options_set_bool(options, Spvc.SPVC_COMPILER_OPTION_FORCE_ZERO_INITIALIZED_VARIABLES, true);
                Spvc.spvc_compiler_options_set_bool(options, Spvc.SPVC_COMPILER_OPTION_FLATTEN_MULTIDIMENSIONAL_ARRAYS, true);
                check(Spvc.spvc_compiler_install_compiler_options(crossCompiler, options), label, "install options");
                check(Spvc.spvc_compiler_compile(crossCompiler, pointer), label, Spvc.spvc_context_get_last_error_string(context));
                return MemoryUtil.memUTF8(pointer.get(0));
            } finally {
                Spvc.spvc_context_destroy(context);
            }
        }
    }

    private static void check(int result, String label, String what) {
        if (result != Spvc.SPVC_SUCCESS) {
            throw new IllegalStateException(label + ": SPIRV-Cross failed (" + what + ")");
        }
    }
}
