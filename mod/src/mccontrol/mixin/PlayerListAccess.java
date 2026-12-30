package mccontrol.mixin;

import java.util.List;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(PlayerTabOverlay.class)
public interface PlayerListAccess {
    @Accessor("header")
    Component mccontrol$header();

    @Accessor("footer")
    Component mccontrol$footer();

    /** Those that are drawn, in their order. */
    @Invoker("getPlayerInfos")
    List<PlayerInfo> mccontrol$players();
}
