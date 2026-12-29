package mccontrol.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import mccontrol.Seat;
import net.fabricmc.fabric.impl.networking.client.ClientConfigurationNetworkAddon;
import net.fabricmc.fabric.impl.networking.client.ClientNetworkingImpl;
import net.fabricmc.fabric.impl.networking.client.ClientPlayNetworkAddon;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;

/** Fabric API keeps the connection of the one player, and fails when one logs in while another configures. */
@Mixin(value = ClientNetworkingImpl.class, remap = false)
abstract class FabricNetworkingMixin {
    @WrapMethod(method = "setClientPlayAddon")
    private static void mccontrol$setPlay(ClientPlayNetworkAddon addon, Operation<Void> original) {
        if (Seat.ownerOrNull() == null)
            original.call(addon);
        else
            Seat.setPlayAddon(addon);
    }

    @WrapMethod(method = "getClientPlayAddon")
    private static ClientPlayNetworkAddon mccontrol$play(
        Operation<ClientPlayNetworkAddon> original
    ) {
        if (Seat.ownerOrNull() == null)
            return original.call();
        var mc = Minecraft.getInstance();
        return mc.isSameThread() && mc.getConnection() != null
            ? original.call()
            : (ClientPlayNetworkAddon) Seat.playAddon();
    }

    @WrapMethod(method = "setClientConfigurationAddon")
    private static void mccontrol$setConfiguration(
        ClientConfigurationNetworkAddon addon,
        Operation<Void> original
    ) {
        if (Seat.ownerOrNull() == null)
            original.call(addon);
        else
            Seat.setConfigurationAddon(addon);
    }

    @WrapMethod(method = "getClientConfigurationAddon")
    private static ClientConfigurationNetworkAddon mccontrol$configuration(
        Operation<ClientConfigurationNetworkAddon> original
    ) {
        return Seat.ownerOrNull() == null
            ? original.call()
            : (ClientConfigurationNetworkAddon) Seat.configurationAddon();
    }
}
