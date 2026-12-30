package mccontrol.mixin;

import mccontrol.Played;
import mccontrol.Tags;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.common.ClientboundUpdateTagsPacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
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

    // On the thread of the connection these end with an exception, which hands the packet to the game's thread. So
    // they only return there, once for each packet.

    @Inject(method = "handleSoundEvent", at = @At("RETURN"))
    private void mccontrol$sound(ClientboundSoundPacket packet, CallbackInfo ci) {
        Played.hear(packet);
    }

    @Inject(method = "handleSoundEntityEvent", at = @At("RETURN"))
    private void mccontrol$entitySound(ClientboundSoundEntityPacket packet, CallbackInfo ci) {
        Played.hear(packet);
    }

    @Inject(method = "handleExplosion", at = @At("RETURN"))
    private void mccontrol$explosion(ClientboundExplodePacket packet, CallbackInfo ci) {
        Played.explode(packet);
    }

    @Inject(method = "handleParticleEvent", at = @At("RETURN"))
    private void mccontrol$particles(ClientboundLevelParticlesPacket packet, CallbackInfo ci) {
        Played.see(packet);
    }
}
