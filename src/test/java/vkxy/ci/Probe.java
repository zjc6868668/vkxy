package vkxy.ci;

import me.cortex.voxy.client.core.vulkan.bridge.VulkanBridge;
import me.cortex.voxy.client.core.vulkan.compute.VulkanBuffer;
import me.cortex.voxy.client.core.vulkan.compute.VulkanComputePipeline;
import me.cortex.voxy.client.core.gl.shader.ShaderLoader;
import me.cortex.voxy.client.core.vulkan.pipeline.VulkanComputeCuller;
import me.cortex.voxy.client.core.vulkan.pipeline.VulkanHiZBuffer;
import me.cortex.voxy.client.core.vulkan.pipeline.VulkanSSAO;
import me.cortex.voxy.client.core.vulkan.pipeline.VulkanTerrainPipeline;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.VkMemoryBarrier;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.lwjgl.vulkan.VK12.*;

/** Separate, CI-only Fabric mod. No probe code or resources go into VKXY. */
public final class Probe implements ClientModInitializer {
    private boolean started;
    private int settledTicks;

    private static void checkModelIds(VulkanBridge bridge) {
        // Exercise the actual included GLSL across the 32-bit boundary, including nonzero flag bits.
        String source = ShaderLoader.parse("voxy:lod/quad_format.glsl") + """

                layout(local_size_x=64) in;
                layout(std430, binding=0) readonly buffer Source { Quad packedQuads[]; };
                layout(std430, binding=1) writeonly buffer Dest { uint decoded[]; };
                void main() {
                    uint id = gl_GlobalInvocationID.x;
                    decoded[id] = extractStateId(packedQuads[id]);
                }
                """;
        int count = 65536;
        try (var stack = MemoryStack.stackPush();
             var input = VulkanBuffer.createHostVisible(count * 8, 0);
             var output = VulkanBuffer.createHostVisible(count * 4, 0);
             var pipeline = new VulkanComputePipeline(bridge, "quad_decode.comp", source, java.util.Map.of(),
                     new int[]{0,1}, new int[]{VK_DESCRIPTOR_TYPE_STORAGE_BUFFER, VK_DESCRIPTOR_TYPE_STORAGE_BUFFER})) {
            long in = input.map(), out = output.map();
            for (int i = 0; i < count; i++) {
                MemoryUtil.memPutLong(in + 8L*i, (~(0xffffL << 26)) | ((long)i << 26));
            }
            var cb = bridge.beginTransientCommandBuffer();
            pipeline.bind(cb);
            pipeline.pushBuffers(cb, VulkanComputePipeline.BufferBinding.storage(0, input),
                    VulkanComputePipeline.BufferBinding.storage(1, output));
            pipeline.dispatch(cb, count / 64, 1, 1);
            var barrier = VkMemoryBarrier.calloc(1, stack).sType$Default()
                    .srcAccessMask(VK_ACCESS_SHADER_WRITE_BIT).dstAccessMask(VK_ACCESS_HOST_READ_BIT);
            vkCmdPipelineBarrier(cb, VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT, VK_PIPELINE_STAGE_HOST_BIT,
                    0, barrier, null, null);
            bridge.endAndSubmitTransientCommandBuffer(cb);
            bridge.waitIdle();
            for (int i = 0; i < count; i++) {
                int actual = MemoryUtil.memGetInt(out + 4L*i);
                if (actual != i) throw new AssertionError("Quad ID " + i + " decoded as " + actual);
            }
        }
        me.cortex.voxy.common.Logger.info("VKXY_SMOKE_MODEL_IDS_OK " + count);
    }

    @Override public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (!client.isGameLoadFinished()) return;
            if (started) {
                // Allow RenderPearl to retire the deferred frees before normal device close.
                if (++settledTicks == 30) client.stop();
                return;
            }
            started = true;
            me.cortex.voxy.common.Logger.info("VKXY_SMOKE_CLIENT_STARTED Java " + Runtime.version());
            try {
                var paths = FabricLoader.getInstance().getModContainer("voxy").orElseThrow().getOrigin().getPaths();
                if (paths.size() != 1 || !Files.isSameFile(paths.getFirst(), Path.of("mods/vkxy-mc26.4-vulkan-macos.jar"))) {
                    throw new IllegalStateException("Wrong mod origin: " + paths);
                }
                var targets = Files.readAllLines(Path.of("targets.txt"));
                for (String name : targets) Class.forName(name, false, getClass().getClassLoader());
                me.cortex.voxy.common.Logger.info("VKXY_SMOKE_JAR_TARGETS " + targets.size() + " " + paths);
            } catch (Exception failure) {
                throw new IllegalStateException("VKXY packaged mod probe failed", failure);
            }
            org.rocksdb.RocksDB.loadLibrary();
            me.cortex.voxy.common.Logger.info("VKXY_SMOKE_STORAGE lmdb=" + org.lwjgl.util.lmdb.LMDB.mdb_strerror(0)
                    + " zstd=" + org.lwjgl.util.zstd.Zstd.ZSTD_versionNumber());
            var bridge = VulkanBridge.instance();
            checkModelIds(bridge);
            var terrain = new VulkanTerrainPipeline(bridge);
            try {
                new VulkanSSAO(bridge).free();
                new VulkanHiZBuffer(bridge).free();
                new VulkanComputeCuller(bridge).free();
            } finally {
                terrain.free();
            }
            me.cortex.voxy.common.Logger.info("VKXY_SMOKE_PIPELINES_CREATED");
            try (var buffer = VulkanBuffer.createHostVisible(64, 0); var stack = MemoryStack.stackPush()) {
                long addr = buffer.map();
                var barrier = VkMemoryBarrier.calloc(1, stack).sType$Default()
                        .srcAccessMask(VK_ACCESS_TRANSFER_WRITE_BIT).dstAccessMask(VK_ACCESS_HOST_READ_BIT);
                for (int frame = 0; frame <= VulkanBridge.FRAMES_IN_FLIGHT; frame++) {
                    var cb = bridge.beginTransientCommandBuffer(frame);
                    buffer.fill(cb, 0, 64, 100 + frame);
                    vkCmdPipelineBarrier(cb, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_HOST_BIT,
                            0, barrier, null, null);
                    bridge.endAndSubmitTransientCommandBuffer(cb, frame);
                    bridge.waitIdle();
                    for (int i = 0; i < 64; i += 4) {
                        if (MemoryUtil.memGetInt(addr+i) != 100 + frame) throw new AssertionError("GPU readback");
                    }
                }
            }
            me.cortex.voxy.common.Logger.info("VKXY_SMOKE_READBACK_OK");
        });
    }
}
