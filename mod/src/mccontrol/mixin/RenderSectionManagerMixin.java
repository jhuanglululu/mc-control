package mccontrol.mixin;

import java.util.concurrent.ConcurrentLinkedDeque;
import mccontrol.Meshes;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager;
import net.caffeinemc.mods.sodium.client.render.chunk.async.CullTask;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.BuilderTaskOutput;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.executor.ChunkBuilder;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.executor.ChunkJobResult;
import net.caffeinemc.mods.sodium.client.render.chunk.lists.DeferredTaskList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(value = RenderSectionManager.class, remap = false)
abstract class RenderSectionManagerMixin implements Meshes {
    @Shadow
    @Final
    private ChunkBuilder builder;

    @Shadow
    @Final
    private ConcurrentLinkedDeque<ChunkJobResult<? extends BuilderTaskOutput>> buildResults;

    @Shadow
    private DeferredTaskList taskLists;

    @Shadow
    private CullTask pendingTask;

    @Shadow
    private boolean needsGraphUpdate;

    @Shadow
    private Vector3dc cameraPosition;

    @Shadow
    private int frame;

    @Shadow
    private int cameraStableSince;

    @Unique
    private DeferredTaskList mccontrol$seen;

    @Unique
    private int mccontrol$searches;

    @Shadow
    private boolean isOutOfGraph(SectionPos pos) {
        throw new AssertionError();
    }

    @Override
    public void mccontrol$restart() {
        mccontrol$seen = taskLists;
        mccontrol$searches = 0;
    }

    @Override
    public boolean mccontrol$complete() {
        if (mccontrol$seen != taskLists) {
            mccontrol$seen = taskLists;
            mccontrol$searches++;
        }
        // Found but not given to a builder, waiting or in work there, built but not uploaded.
        if (
            taskLists == null
            || !taskLists.isEmpty()
            || !builder.isBuildQueueEmpty()
            || builder.getBusyThreadCount() > 0
            || !buildResults.isEmpty()
        )
            return false;
        // Sodium searches what is in view beside the game's thread. A search that is due or under way may find more.
        if (pendingTask == null && !needsGraphUpdate)
            return true;
        // Where no chunk is, it lists what is in view in every frame, without a search.
        if (cameraPosition != null) {
            var at = SectionPos.of(BlockPos.containing(
                cameraPosition.x(),
                cameraPosition.y(),
                cameraPosition.z()
            ));
            if (isOutOfGraph(at))
                return true;
        }
        // A camera that moves is always being searched for. The first search to end may be from before the restart.
        boolean moving = frame - cameraStableSince <= 1;
        return moving && mccontrol$searches >= 2;
    }
}
