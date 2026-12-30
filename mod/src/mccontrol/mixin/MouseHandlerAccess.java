package mccontrol.mixin;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(MouseHandler.class)
public interface MouseHandlerAccess {
    @Accessor("xpos")
    double mccontrol$x();

    @Accessor("xpos")
    void mccontrol$setX(double x);

    @Accessor("ypos")
    double mccontrol$y();

    @Accessor("ypos")
    void mccontrol$setY(double y);
}
