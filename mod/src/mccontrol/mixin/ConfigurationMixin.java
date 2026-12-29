package mccontrol.mixin;

import java.util.Map;
import mccontrol.Tags;
import net.minecraft.client.multiplayer.ClientConfigurationPacketListenerImpl;
import net.minecraft.network.protocol.common.ClientboundUpdateTagsPacket;
import net.minecraft.network.protocol.configuration.ClientboundFinishConfigurationPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientConfigurationPacketListenerImpl.class)
abstract class ConfigurationMixin {
    @Inject(
        method = "handleUpdateTags",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/RegistryDataCollector;appendTags(Ljava/util/Map;)V"
        )
    )
    private void mccontrol$receiveTags(ClientboundUpdateTagsPacket packet, CallbackInfo ci) {
        Tags.receive(packet.tags());
    }

    @Inject(
        method = "handleConfigurationFinished",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientConfigurationPacketListenerImpl;runWithResources(Ljava/util/function/Function;)Ljava/lang/Object;"
        ),
        cancellable = true
    )
    private void mccontrol$bindTags(ClientboundFinishConfigurationPacket packet, CallbackInfo ci) {
        if (!Tags.bind(Map.of()))
            ci.cancel();
    }
}
