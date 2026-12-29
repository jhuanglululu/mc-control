package mccontrol.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import java.util.OptionalLong;
import mccontrol.Packs;
import net.minecraft.client.resources.server.DownloadedPackSource;
import net.minecraft.client.resources.server.PackReloadConfig;
import net.minecraft.util.HttpUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DownloadedPackSource.class)
abstract class DownloadedPackSourceMixin {
    @Inject(method = "startReload", at = @At("HEAD"), cancellable = true)
    private void mccontrol$loadForAll(PackReloadConfig.Callbacks callbacks, CallbackInfo ci) {
        if (Packs.wish((DownloadedPackSource) (Object) this, callbacks))
            ci.cancel();
    }

    // The thread that downloads would show its progress to whoever is there.
    @ModifyReturnValue(method = "createDownloadNotifier", at = @At("RETURN"))
    private HttpUtil.DownloadProgressListener mccontrol$downloadSilently(
        HttpUtil.DownloadProgressListener usual
    ) {
        if (!Packs.isOfAccount((DownloadedPackSource) (Object) this))
            return usual;
        return new HttpUtil.DownloadProgressListener() {
            @Override
            public void requestStart() {}

            @Override
            public void downloadStart(OptionalLong size) {}

            @Override
            public void downloadedBytes(long soFar) {}

            @Override
            public void requestFinished(boolean success) {}
        };
    }
}
