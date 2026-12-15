package dev.calamidade_awakening;

import dev.calamidade_awakening.api.TerrainNoise;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;

import java.io.IOException;
import java.io.InputStream;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ForkJoinPool;
import java.util.stream.IntStream;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL43C.*;

/**
 * Calamidade Compute Engine, phase A: what a round trip through an OpenGL 4.3 compute shader costs on this machine,
 * end to end, for the engine's own value noise ({@link TerrainNoise#fbm}, through the canonical GLSL copy in
 * {@code calamidade_terrain.glsl}). It runs in its own hidden GLFW window outside Minecraft, so it measures the device
 * and driver, not the game's frame: inside the game the same work would compete with rendering on the render thread.
 *
 * <p>Per batch size: CPU preparation, upload (CPU → GPU), dispatch (GPU timer query and wall time), readback
 * (GPU → CPU), the total latency, the same batch on the CPU (one thread and a ForkJoinPool), and the largest difference
 * between the GPU and Java results. A software renderer (llvmpipe, softpipe, SwiftShader, Microsoft Basic Render) is
 * reported as such: its numbers are CPU numbers and are never evidence of GPU acceleration.
 *
 * <p>Run with {@code ./gradlew computeGpuProbe}; results in {@code build/compute-gpu-probe/<date>/}. System
 * properties: {@code compute.reps} (default 21), {@code compute.out}. Exits normally when compute shaders are not
 * available (macOS stops at OpenGL 4.1) and says so.
 */
public final class GpuComputeProbe {
    private static final int REPS = Integer.getInteger("compute.reps", 21);
    private static final int GROUP = 256;
    private static final int SEED = 1234;
    private static final int GPU_MEMORY_INFO_CURRENT_AVAILABLE_VIDMEM_NVX = 0x9049;
    private static final List<String> SUMMARY = new ArrayList<>();
    private static final StringBuilder CSV = new StringBuilder("size,sample,prep_ns,upload_ns,dispatch_wall_ns,dispatch_gpu_ns,readback_ns,total_ns\n");

    private GpuComputeProbe() {}

    public static void main(String[] args) throws Exception {
        if (!glfwInit()) {
            line("GLFW could not start: no display or no OpenGL driver. Nothing measured.");
            write();
            return;
        }
        long window = 0;
        try {
            glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 4);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
            glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
            window = glfwCreateWindow(64, 64, "Calamidade compute probe", 0, 0);
            if (window == 0) {
                // Minecraft asks for 3.2 core; drivers usually return their newest core version anyway.
                glfwDefaultWindowHints();
                glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
                glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3);
                glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 2);
                glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
                window = glfwCreateWindow(64, 64, "Calamidade compute probe", 0, 0);
            }
            if (window == 0) {
                line("No OpenGL core context could be created. Nothing measured.");
                write();
                return;
            }
            glfwMakeContextCurrent(window);
            GLCapabilities caps = GL.createCapabilities();
            run(caps);
        } finally {
            if (window != 0) glfwDestroyWindow(window);
            glfwTerminate();
        }
        write();
    }

    private static void run(GLCapabilities caps) throws IOException {
        String renderer = glGetString(GL_RENDERER), vendor = glGetString(GL_VENDOR), version = glGetString(GL_VERSION);
        boolean software = isSoftware(renderer);
        line("Calamidade Compute Engine GPU probe (phase A) | engine " + System.getProperty("engine.version", "?"));
        line("OpenGL " + version + " | " + vendor + " | " + renderer);
        line("CPU logical cores " + Runtime.getRuntime().availableProcessors() + " | JVM " + Runtime.version());
        if (software) line("SOFTWARE RENDERER: every number below runs on the CPU. It validates the code path and the results, "
            + "never GPU speed.");
        boolean compute = caps.OpenGL43 || caps.GL_ARB_compute_shader && caps.GL_ARB_shader_storage_buffer_object;
        if (!compute) {
            line("Compute shaders unavailable (need OpenGL 4.3 or ARB_compute_shader + ARB_shader_storage_buffer_object).");
            line("The engine must keep a CPU path for this machine.");
            return;
        }
        boolean timer = caps.OpenGL33 || caps.GL_ARB_timer_query;
        line("max work group invocations " + glGetInteger(GL_MAX_COMPUTE_WORK_GROUP_INVOCATIONS) + " | max SSBO size "
            + (glGetInteger64(GL_MAX_SHADER_STORAGE_BLOCK_SIZE) >> 20) + " MiB | timer queries " + timer);
        long vramBefore = caps.GL_NVX_gpu_memory_info ? glGetInteger(GPU_MEMORY_INFO_CURRENT_AVAILABLE_VIDMEM_NVX) : -1;
        line("reps " + REPS + " | times in ms, p50 (p95) | upload and readback include the wait for the driver");
        line("");

        long compileStart = System.nanoTime();
        int program = program();
        line(String.format(Locale.ROOT, "Shader compile and link (one-time): %.2f ms", (System.nanoTime() - compileStart) / 1e6));
        line("");
        line(String.format(Locale.ROOT, "%-9s %8s %14s %14s %14s %14s %14s %10s %10s %9s",
            "samples", "prep", "upload", "dispatch wall", "dispatch GPU", "readback", "GPU total", "CPU 1T", "CPU pool", "max err"));

        int query = timer ? glGenQueries() : 0;
        int[] sizes = {4_096, 32_768, 262_144, 2_097_152};
        ForkJoinPool pool = new ForkJoinPool(Math.max(1, Runtime.getRuntime().availableProcessors() - 1));
        try {
            for (int n : sizes) measure(program, query, n, pool);
        } finally {
            pool.shutdownNow();
        }
        if (vramBefore >= 0) {
            long vramAfter = glGetInteger(GPU_MEMORY_INFO_CURRENT_AVAILABLE_VIDMEM_NVX);
            line("");
            line("NVX available video memory: " + (vramBefore >> 10) + " MiB before, " + (vramAfter >> 10) + " MiB after");
        }
        glDeleteProgram(program);
        line("");
        line("Reading: GPU total is the latency a caller waits for one synchronous batch. Inside Minecraft a compute pass");
        line("would also take render-thread time and GPU time away from the frame; measure that in game before adopting it.");
    }

    private static void measure(int program, int query, int n, ForkJoinPool pool) {
        int in = glGenBuffers(), out = glGenBuffers();
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, in);
        glBufferData(GL_SHADER_STORAGE_BUFFER, (long) n * 16, GL_DYNAMIC_DRAW);
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, out);
        glBufferData(GL_SHADER_STORAGE_BUFFER, (long) n * 4, GL_DYNAMIC_READ);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, in);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, out);
        glUseProgram(program);
        glUniform1ui(glGetUniformLocation(program, "seed"), SEED);
        glUniform1ui(glGetUniformLocation(program, "count"), n);

        FloatBuffer positions = BufferUtils.createFloatBuffer(n * 4);
        FloatBuffer result = BufferUtils.createFloatBuffer(n);
        long[] prep = new long[REPS], up = new long[REPS], wall = new long[REPS], gpu = new long[REPS], back = new long[REPS], total = new long[REPS];
        int warm = 3;
        for (int r = -warm; r < REPS; r++) {
            long t0 = System.nanoTime();
            positions.clear();
            for (int i = 0; i < n; i++) {
                positions.put(x(i)).put(y(i)).put(z(i)).put(0f);
            }
            positions.flip();
            long t1 = System.nanoTime();
            glBindBuffer(GL_SHADER_STORAGE_BUFFER, in);
            glBufferSubData(GL_SHADER_STORAGE_BUFFER, 0, positions);
            glFinish();
            long t2 = System.nanoTime();
            if (query != 0) glBeginQuery(GL_TIME_ELAPSED, query);
            glDispatchCompute((n + GROUP - 1) / GROUP, 1, 1);
            if (query != 0) glEndQuery(GL_TIME_ELAPSED);
            glMemoryBarrier(GL_BUFFER_UPDATE_BARRIER_BIT);
            glFinish();
            long t3 = System.nanoTime();
            glBindBuffer(GL_SHADER_STORAGE_BUFFER, out);
            result.clear();
            glGetBufferSubData(GL_SHADER_STORAGE_BUFFER, 0, result);
            long t4 = System.nanoTime();
            long gpuNs = query != 0 ? glGetQueryObjectui64(query, GL_QUERY_RESULT) : -1;
            if (r < 0) continue;
            prep[r] = t1 - t0; up[r] = t2 - t1; wall[r] = t3 - t2; gpu[r] = gpuNs; back[r] = t4 - t3; total[r] = t4 - t0;
            CSV.append(n).append(',').append(r).append(',').append(prep[r]).append(',').append(up[r]).append(',')
                .append(wall[r]).append(',').append(gpu[r]).append(',').append(back[r]).append(',').append(total[r]).append('\n');
        }

        double maxErr = 0;
        for (int i = 0; i < n; i++) maxErr = Math.max(maxErr, Math.abs(result.get(i) - cpu(i)));

        long[] cpu1 = new long[REPS], cpuN = new long[REPS];
        float[] sink = new float[n];
        for (int r = -warm; r < REPS; r++) {
            long t0 = System.nanoTime();
            for (int i = 0; i < n; i++) sink[i] = (float) cpu(i);
            long t1 = System.nanoTime();
            pool.submit(() -> IntStream.range(0, n).parallel().forEach(i -> sink[i] = (float) cpu(i))).join();
            long t2 = System.nanoTime();
            if (r >= 0) { cpu1[r] = t1 - t0; cpuN[r] = t2 - t1; }
        }
        line(String.format(Locale.ROOT, "%-9d %8.3f %14s %14s %14s %14s %14s %10.3f %10.3f %9.1e", n, med(prep), cell(up),
            cell(wall), query != 0 && Arrays.stream(gpu).max().orElse(0) > 0 ? cell(gpu) : "n/a", cell(back), cell(total), med(cpu1), med(cpuN), maxErr));
        glDeleteBuffers(in);
        glDeleteBuffers(out);
    }

    /** Sample positions, rounded to float first so the GPU and the Java reference read the same inputs. */
    private static float x(int i) { return (i & 1023) * 0.37f; }
    private static float y(int i) { return ((i >> 10) & 63) * 0.21f; }
    private static float z(int i) { return (i >> 16) * 0.13f; }
    private static double cpu(int i) { return TerrainNoise.fbm(x(i), y(i), z(i), SEED); }

    private static int program() throws IOException {
        String noise = canonicalNoise();
        String source = "#version 430\n" + noise + """
            layout(local_size_x = %d) in;
            layout(std430, binding = 0) readonly buffer Positions { vec4 positions[]; };
            layout(std430, binding = 1) writeonly buffer Values { float values[]; };
            uniform uint seed;
            uniform uint count;
            void main() {
                uint i = gl_GlobalInvocationID.x;
                if (i >= count) return;
                values[i] = caTerrainFbm(positions[i].xyz, seed);
            }
            """.formatted(GROUP);
        int shader = glCreateShader(GL_COMPUTE_SHADER);
        glShaderSource(shader, source);
        glCompileShader(shader);
        if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_FALSE)
            throw new IllegalStateException("Compute shader: " + glGetShaderInfoLog(shader));
        int program = glCreateProgram();
        glAttachShader(program, shader);
        glLinkProgram(program);
        if (glGetProgrami(program, GL_LINK_STATUS) == GL_FALSE)
            throw new IllegalStateException("Compute program: " + glGetProgramInfoLog(program));
        glDeleteShader(shader);
        return program;
    }

    /** The noise functions of the engine's own GLSL copy (everything before the shape section), read from the resources. */
    private static String canonicalNoise() throws IOException {
        String path = "/assets/calamidade_awakening/shaders/fx/calamidade_terrain.glsl";
        try (InputStream stream = GpuComputeProbe.class.getResourceAsStream(path)) {
            if (stream == null) throw new IllegalStateException("Missing " + path + " on the classpath");
            String text = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            int shapes = text.indexOf("float caTerrainPrimitive");
            if (shapes < 0) throw new IllegalStateException("Unexpected layout of " + path);
            return text.substring(0, shapes);
        }
    }

    private static boolean isSoftware(String renderer) {
        String r = renderer == null ? "" : renderer.toLowerCase(Locale.ROOT);
        return r.contains("llvmpipe") || r.contains("softpipe") || r.contains("swiftshader") || r.contains("software")
            || r.contains("basic render") || r.contains("lavapipe");
    }

    private static double med(long[] ns) {
        long[] s = ns.clone();
        Arrays.sort(s);
        return s[s.length / 2] / 1e6;
    }

    private static String cell(long[] ns) {
        long[] s = ns.clone();
        Arrays.sort(s);
        return String.format(Locale.ROOT, "%.3f (%.3f)", s[s.length / 2] / 1e6, s[Math.min(s.length - 1, (int) Math.ceil(.95 * s.length) - 1)] / 1e6);
    }

    private static void line(String text) {
        SUMMARY.add(text);
        System.out.println(text);
    }

    private static void write() throws IOException {
        Path out = Path.of(System.getProperty("compute.out", "build/compute-gpu-probe"))
            .resolve(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")));
        Files.createDirectories(out);
        Files.write(out.resolve("summary.txt"), SUMMARY);
        Files.writeString(out.resolve("samples.csv"), CSV);
        System.out.println("Wrote " + out.toAbsolutePath());
    }
}
