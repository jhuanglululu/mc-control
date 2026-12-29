package mccontrol.mixin;

import net.minecraft.client.resources.server.DownloadedPackSource;
import net.minecraft.client.resources.server.PackReloadConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(DownloadedPackSource.class)
public interface DownloadedPackSourceAccess {
    @Invoker("startReload")
    void mccontrol$startReload(PackReloadConfig.Callbacks callbacks);
}
