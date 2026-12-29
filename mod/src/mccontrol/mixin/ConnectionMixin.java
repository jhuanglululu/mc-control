package mccontrol.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.netty.channel.ChannelHandlerContext;
import mccontrol.Seat;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Connection.class)
abstract class ConnectionMixin {
    @Unique
    private Seat mccontrol$seat;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void mccontrol$begin(PacketFlow receiving, CallbackInfo ci) {
        mccontrol$seat = Seat.ownerOrNull();
        Seat.connecting((Connection) (Object) this);
    }

    @WrapMethod(
        method = "channelRead0(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/protocol/Packet;)V"
    )
    private void mccontrol$readFor(
        ChannelHandlerContext context,
        Packet<?> packet,
        Operation<Void> original
    ) {
        Seat.own(mccontrol$seat, () -> original.call(context, packet));
    }
}
