package mccontrol.mixin;

import mccontrol.Tags;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.common.ClientboundUpdateTagsPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
abstract class ClientPacketListenerMixin {
    // After the call that passes the packet on to the game's thread.
    @Inject(
        method = "handleUpdateTags",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/common/ClientboundUpdateTagsPacket;tags()Ljava/util/Map;",
            ordinal = 0
        ),
        cancellable = true
    )
    private void mccontrol$bindTags(ClientboundUpdateTagsPacket packet, CallbackInfo ci) {
        if (!Tags.bind(packet.tags()))
            ci.cancel();
    }
}
