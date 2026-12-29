package mccontrol;

import net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer;

/** What Sodium still has to do for the chunks in view. Its own answer only knows of what waits for a builder. */
public interface Meshes {
    /** Forgets what was found while nothing was drawn. */
    void mccontrol$restart();

    /** After a frame: whether this frame showed every loaded chunk in view with its newest mesh. */
    boolean mccontrol$complete();

    /** Those of the level that is drawn, or null without one. */
    static Meshes current() {
        var renderer =
            (mccontrol.mixin.SodiumWorldRendererAccess) SodiumWorldRenderer.instanceNullable();
        return renderer == null ? null : (Meshes) renderer.mccontrol$sections();
    }
}
