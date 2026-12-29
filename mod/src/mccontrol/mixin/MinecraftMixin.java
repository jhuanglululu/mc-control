package mccontrol.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import mccontrol.Control;
import mccontrol.Seat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.resources.model.sprite.AtlasManager;
import net.minecraft.client.resources.server.DownloadedPackSource;
import net.minecraft.client.sounds.MusicManager;
import net.minecraft.client.sounds.SoundManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
    // The game's loop

    @WrapOperation(
        method = "run",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;runTick(Z)V")
    )
    private void mccontrol$takeTurns(
        Minecraft mc,
        boolean advanceGameTime,
        Operation<Void> original
    ) {
        Control.round(() -> original.call(mc, advanceGameTime));
    }

    // Only the call of the game's loop. Those that show a progress screen while the game blocks still draw.
    @Redirect(
        method = "runTick",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;renderFrame(Z)V")
    )
    private void mccontrol$drawOnDemand(Minecraft mc, boolean advanceGameTime) {
        Control.frame(mc, advanceGameTime);
    }

    // What there is once ticks once, and not for each account.

    @WrapWithCondition(
        method = "runTick",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/resources/model/sprite/AtlasManager;tick()V"
        )
    )
    private boolean mccontrol$animateOnce(AtlasManager atlases) {
        return Seat.isShown();
    }

    @WrapWithCondition(
        method = "runTick",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/sounds/SoundManager;updateSource(Lnet/minecraft/client/Camera;)V"
        )
    )
    private boolean mccontrol$listenOnce(SoundManager sounds, Camera camera) {
        return Seat.isShown();
    }

    @WrapWithCondition(
        method = "tick",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sounds/SoundManager;tick(Z)V")
    )
    private boolean mccontrol$soundOnce(SoundManager sounds, boolean paused) {
        return Seat.isShown();
    }

    @WrapWithCondition(
        method = "tick",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sounds/MusicManager;tick()V")
    )
    private boolean mccontrol$playOnce(MusicManager music) {
        return Seat.isShown();
    }

    @ModifyExpressionValue(
        method = "handleKeybinds",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/MouseHandler;isMouseGrabbed()Z")
    )
    private boolean mccontrol$digWithoutFocus(boolean grabbed) {
        return grabbed || Seat.holdsKeys();
    }

    // What other threads ask for, or give the game's thread to do

    @ModifyReturnValue(method = "getUser", at = @At("RETURN"))
    private User mccontrol$userOfThread(User user) {
        return Seat.user(user);
    }

    @ModifyReturnValue(method = "getDownloadedPackSource", at = @At("RETURN"))
    private DownloadedPackSource mccontrol$sourceOfAccount(DownloadedPackSource source) {
        return Seat.source(source);
    }

    @ModifyReturnValue(method = "wrapRunnable", at = @At("RETURN"))
    private Runnable mccontrol$taskOfAccount(Runnable task) {
        return Seat.task(task);
    }

    // Leaving a server, or a world, without ending those of the others

    @WrapWithCondition(
        method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;dropAllTasks()V")
    )
    private boolean mccontrol$dropOwnTasks(Minecraft mc) {
        return Seat.dropTasks();
    }

    @WrapMethod(method = "clearDownloadedResourcePacks")
    private void mccontrol$clearOwnPacks(Operation<Void> original) {
        if (Seat.isAccount())
            Minecraft.getInstance().getDownloadedPackSource().cleanupAfterDisconnect();
        else
            original.call();
    }

    // It would draw one world with the things of another, for a screen that is gone in a moment.
    @WrapWithCondition(
        method = "setScreenAndShow",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;renderFrame(Z)V")
    )
    private boolean mccontrol$leaveUndrawn(Minecraft mc, boolean advanceGameTime) {
        return !Seat.isAccount();
    }

    @WrapWithCondition(
        method = "updateLevelInEngines(Lnet/minecraft/client/multiplayer/ClientLevel;Z)V",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/extract/LevelExtractor;setLevel(Lnet/minecraft/client/multiplayer/ClientLevel;)V"
        )
    )
    private boolean mccontrol$keepDrawnLevel(LevelExtractor renderer, ClientLevel level) {
        return Seat.isDrawn();
    }

    @WrapOperation(
        method = "updateLevelInEngines(Lnet/minecraft/client/multiplayer/ClientLevel;Z)V",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;setLevel(Lnet/minecraft/client/multiplayer/ClientLevel;)V"
        )
    )
    private void mccontrol$keepDrawnLight(
        GameRenderer renderer,
        ClientLevel level,
        Operation<Void> original
    ) {
        if (Seat.isDrawn())
            original.call(renderer, level);
        else
            renderer.mainCamera().setLevel(level);
    }
}
