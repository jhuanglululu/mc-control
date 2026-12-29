package mccontrol.mixin;

import java.util.Deque;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.extract.TransientBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LevelExtractor.class)
public interface LevelExtractorAccess {
    @Accessor("transientBlockQueue")
    Deque<TransientBlock> mccontrol$transientBlocks();
}
