package mccontrol;

import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayDeque;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.locks.LockSupport;
import mccontrol.mixin.LevelExtractorAccess;
import mccontrol.mixin.MinecraftAccess;
import mccontrol.mixin.RenderSystemAccess;
import mccontrol.mixin.TimerAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;

/**
 * Draws only when somebody wants to see something. In every other turn of the game's loop it does what the game does
 * while drawing besides the drawing, and sleeps until the next tick.
 */
final class Drawing {
    private static final int UNLIMITED = 260;

    /** Something that needs drawn frames. They come one after another, each until it needs no more. */
    abstract static class Job {
        final Session session;
        final CompletableFuture<Object> reply = new CompletableFuture<>();
        /** Whether all that can be seen from here is drawn, so that frames count. */
        private boolean settled;
        private boolean started;
        private int completeFrames;
        private final long deadline;

        /** `seconds` is how long it may take until everything in view is drawn, 0 to take what there is. */
        Job(Session session, int seconds) {
            this.session = session;
            settled = seconds == 0;
            deadline = Util.getMillis() + seconds * 1000L;
        }

        /** Whether it needs a frame in this turn, which had a tick or not. */
        boolean wantsFrame(boolean ticked) {
            return true;
        }

        /** Whether its frames look elsewhere than the player, so that no other job can use them. */
        boolean usesOwnCamera() {
            return false;
        }

        /** Right before and after each frame that is drawn for it. */
        void before() {}

        void after() {}

        /** Called after each frame that it wanted, from the first on that shows everything. Returns whether it is done. */
        abstract boolean drawn();
    }

    /** Whether it draws all the time, for a person who watches. */
    final boolean live = Boolean.getBoolean("mccontrol.live");
    private final Minecraft mc;
    private final ArrayDeque<Job> jobs = new ArrayDeque<>();
    private long lastTick;
    private long frames;

    Drawing(Minecraft mc) {
        this.mc = mc;
    }

    long ticks() {
        return ((MinecraftAccess) mc).mccontrol$ticks();
    }

    long frames() {
        return frames;
    }

    /** Draws for this job, after those before it. Its reply is the answer. */
    CompletableFuture<Object> add(Job job) {
        jobs.add(job);
        return job.reply;
    }

    /** Ends the jobs of one that leaves. */
    void drop(Session session) {
        for (var job : jobs)
            if (job.session == session)
                job.reply.completeExceptionally(new Problem(
                    session.name + " left before the picture was taken."
                ));
    }

    void turn(boolean advanceGameTime) {
        jobs.removeIf(job -> job.reply.isDone());
        boolean ticked = ticks() != lastTick;
        lastTick = ticks();
        // The loading screen moves on with frames.
        boolean loading = !mc.isGameLoadFinished() || mc.gui.overlay() != null;
        var wanting = loading ? List.<Job>of() : wanting(ticked);
        if (wanting.isEmpty() && !loading && !live) {
            rest();
            return;
        }

        boolean arrived = wanting.stream().anyMatch(job -> job.settled || job.session.hasArrived());
        // Frames are what the job waits for now. While chunks still come, they only keep the builders busy.
        mc
            .getFramerateLimitTracker()
            .setFramerateLimit(arrived ? UNLIMITED : mc.options.framerateLimit().get());
        var meshes = Meshes.current();
        for (var job : wanting)
            if (!job.started) {
                job.started = true;
                if (meshes != null)
                    meshes.mccontrol$restart();
            }
        wanting.forEach(Job::before);
        try {
            mc.renderFrame(advanceGameTime);
        } finally {
            wanting.forEach(Job::after);
        }
        frames++;
        for (var job : wanting)
            follow(job, job.settled || job.session.hasArrived());
    }

    /** The jobs that this frame is for: the first one, and others that see the same, as a picture during a film. */
    private List<Job> wanting(boolean ticked) {
        var first = jobs.peek();
        return jobs.stream()
            .filter(
                job -> job == first
                    || job.session == first.session
                        && !job.usesOwnCamera()
                        && !first.usesOwnCamera()
            )
            .filter(job -> !job.settled || job.wantsFrame(ticked))
            .toList();
    }

    private void follow(Job job, boolean arrived) {
        try {
            if (!job.settled) {
                var meshes = Meshes.current();
                boolean complete =
                    arrived && (mc.level == null || meshes != null && meshes.mccontrol$complete());
                // A builder that has just taken its work looks idle for a moment.
                job.completeFrames = complete ? job.completeFrames + 1 : 0;
                job.settled = job.completeFrames >= 2;
                if (!job.settled) {
                    Problem.unless(
                        Util.getMillis() < job.deadline,
                        unfinished(job.session, arrived)
                    );
                    return;
                }
            }
            if (job.drawn())
                jobs.remove(job);
        } catch (Exception e) {
            jobs.remove(job);
            job.reply.completeExceptionally(e);
        }
    }

    private String unfinished(Session session, boolean arrived) {
        String why = mc.level == null
            ? "The game is still connecting"
            : arrived
                ? "Chunks in view are still being built"
                : session.missingChunks()
                    + " chunks in view haven't come from the server, and others still come";
        return why + ". Try again with a longer --timeout, or take what there is with --now.";
    }

    /** What the game does in a frame that isn't about pixels, and then nothing until the next tick is due. */
    private void rest() {
        var game = (MinecraftAccess) mc;
        var time = game.mccontrol$timer();
        time.advanceRealTime(Util.getMillis());
        mc.gui.update(time);
        if (mc.level != null) {
            // Light that changed. It would pile up.
            mc.level.update();
            forgetForRenderer();
            letIn();
        }
        // Sounds, entity culling and the end of loading a level go by the camera.
        mc.gameRenderer.update(time);
        RenderSystem.executePendingTasks();
        // Animated textures use memory of the frame, and Vulkan frees nothing before a frame ends.
        RenderSystem.getDevice().createCommandEncoder().submit();

        float tickMillis = game.mccontrol$tickMillis(50);
        double due = ((TimerAccess) time).mccontrol$lastMillis()
            + (1 - time.getGameTimeDeltaPartialTick(true)) * tickMillis;
        double wait = due - Util.getMillis();
        // A picture on its way from the graphics card is only looked for here.
        if (!RenderSystemAccess.mccontrol$waitingForGpu().isEmpty())
            wait = Math.min(wait, 1);
        // A request ends the sleep early, as the game wakes its thread for tasks.
        if (wait > 0)
            LockSupport.parkNanos((long) (wait * 1_000_000));
    }

    /** Lists that only a frame empties. */
    private void forgetForRenderer() {
        // Which sections came and went, for the renderer that Sodium replaces.
        mc.level.getChunkSource().flipUpdateTrackingSets();
        // Blocks shown for a second. The next picture would show them all.
        var blocks = ((LevelExtractorAccess) mc.levelExtractor).mccontrol$transientBlocks();
        while (
            !blocks.isEmpty()
            && Util.getNanos() - blocks.peek().createTimeNs() > blocks.peek().timeToLive() * 1e9
        )
            blocks.remove();
    }

    /** The screen that covers a new level waits until the player's section is drawn. Here, the chunk is enough. */
    private void letIn() {
        var ready = mc.getConnection() == null
            ? null
            : mc.getConnection().getPlayerCompiledSectionCallback();
        if (ready == null || mc.player == null)
            return;
        var chunk = mc.player.chunkPosition();
        if (mc.level.getChunkSource().hasChunk(chunk.x(), chunk.z()))
            ready.run();
    }
}
