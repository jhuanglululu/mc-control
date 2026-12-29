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
 * Draws only when somebody wants to see something. In every other turn it does what the game does while drawing besides
 * the drawing. After a round in which nobody was drawn, it sleeps until the next tick of any account.
 */
final class Drawing {
    private static final int UNLIMITED = 260;

    /** Something that needs drawn frames. They come one after another, each until it needs no more. */
    abstract static class Job {
        final Session session;
        final CompletableFuture<Object> reply = new CompletableFuture<>();
        /** Whether it also waits for what the server may still send. */
        private final boolean patient;
        /** Whether all that can be seen from here is drawn, so that frames count. */
        private boolean settled;
        private boolean started;
        private int completeFrames;
        private final int seconds;
        private long deadline;

        /**
         * `seconds` is how long it may take until everything in view is drawn, 0 to take what there is. That is what the
         * account has: if the renderer had the world of another, its chunks are built first.
         */
        Job(Session session, int seconds) {
            this.session = session;
            patient = seconds > 0;
            this.seconds = patient ? seconds : 10;
        }

        /** Its first turn. The time that it waited for others before doesn't count. */
        private void start() {
            started = true;
            deadline = Util.getMillis() + seconds * 1000L;
        }

        /** All has to be drawn anew, as the renderer had another world or other resources. */
        void unsettle() {
            settled = started = false;
            completeFrames = 0;
        }

        /** Whether it needs a frame in this turn, which had a tick or not. */
        boolean wantsFrame(boolean ticked) {
            return true;
        }

        /** Whether its frames look elsewhere than the player, so that no other job can use them. */
        boolean usesOwnCamera() {
            return false;
        }

        /** What it makes, for those who wait for it. */
        String product() {
            return "picture";
        }

        /** Right before and after each frame that is drawn for it. */
        void before() {}

        void after() {}

        /** Its account leaves or loses its server. */
        void end(String why) {
            reply.completeExceptionally(new Problem(why));
        }

        /** Called after each frame that it wanted, from the first on that shows everything. Returns whether it is done. */
        abstract boolean drawn();
    }

    /** Whether it draws all the time, for a person who watches. */
    final boolean live = Boolean.getBoolean("mccontrol.live");
    private final Minecraft mc;
    private final ArrayDeque<Job> jobs = new ArrayDeque<>();
    private long frames;
    /** Whether all chunks have been built since the renderer got this world. */
    private boolean whole;
    /** Whether an account was drawn in this round, and else when the first of them ticks next. */
    private boolean drew;
    private double due = Double.MAX_VALUE;

    Drawing(Minecraft mc) {
        this.mc = mc;
    }

    /** Of the account that is there. */
    long ticks() {
        return ((MinecraftAccess) mc).mccontrol$ticks();
    }

    long frames() {
        return frames;
    }

    /** Draws for this job, after those before it. Its reply is the answer. */
    CompletableFuture<Object> add(Job job) {
        String refused = job.session.seat.wish.refused;
        Problem.unless(refused == null, refused);
        jobs.add(job);
        return job.reply;
    }

    /** Ends the jobs of one account, and returns their answers. */
    List<CompletableFuture<Object>> end(Session session, String why) {
        var ended = jobs.stream().filter(job -> job.session == session).toList();
        jobs.removeAll(ended);
        ended.forEach(job -> job.end(why));
        return ended.stream().map(job -> job.reply).toList();
    }

    /** What the jobs of this account wait for, as a sentence after others, or nothing. */
    String delay(Session session) {
        var first = jobs.peek();
        if (
            first == null
            || first.session == session
            || jobs.stream().noneMatch(job -> job.session == session)
        )
            return "";
        return " Pictures of "
            + session.name
            + " wait until the "
            + first.product()
            + " of "
            + first.session.name
            + " is done, as the game draws one account at a time.";
    }

    /** The turn of one account, or of the game while nobody is online. */
    void turn(boolean advanceGameTime) {
        var seat = Seat.current();
        jobs.removeIf(job -> job.reply.isDone());
        boolean ticked = ticks() != seat.seenTick;
        seat.seenTick = ticks();
        // The loading screen moves on with frames.
        boolean loading = !mc.isGameLoadFinished() || mc.gui.overlay() != null;
        if (loading) {
            // Afterwards, everything is built anew.
            whole = false;
            jobs.forEach(Job::unsettle);
        }
        var wanting = loading ? List.<Job>of() : wanting(seat, ticked);
        if (wanting.isEmpty() && !isWatched(seat, loading) || seat.gone) {
            keepUp();
            return;
        }

        drew = true;
        if (Seat.drawCurrent()) {
            whole = false;
            wanting.forEach(Job::unsettle);
        }
        boolean arrived = false;
        for (var job : wanting) {
            if (!job.patient && whole)
                job.settled = true;
            arrived |= hasArrived(job);
        }
        // Frames are what the jobs wait for now. While chunks still come, they only keep the builders busy.
        mc
            .getFramerateLimitTracker()
            .setFramerateLimit(arrived ? UNLIMITED : mc.options.framerateLimit().get());
        var meshes = Meshes.current();
        for (var job : wanting)
            if (!job.started) {
                job.start();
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
        whole |= isComplete();
        for (var job : wanting)
            follow(job, hasArrived(job));
    }

    /**
     * The jobs that a frame in this turn is for. Those of other accounts than the first one's wait, as a change of
     * world can cost a second and would tear gaps into a film. Those that see the same as the first share its frames,
     * such as a picture during a film.
     */
    private List<Job> wanting(Seat seat, boolean ticked) {
        var first = jobs.peek();
        if (first == null || first.session.seat != seat)
            return List.of();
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

    /** Whether to draw without a job: for a person who watches, or the loading screen. */
    private boolean isWatched(Seat seat, boolean loading) {
        // A window that alternates between two accounts would build all chunks anew each time.
        var first = jobs.peek();
        return (loading || live) && (first == null ? Seat.isShown() : first.session.seat == seat);
    }

    private static boolean hasArrived(Job job) {
        return job.settled || !job.patient || job.session.hasArrived();
    }

    private boolean isComplete() {
        var meshes = Meshes.current();
        return mc.level == null || meshes != null && meshes.mccontrol$complete();
    }

    private void follow(Job job, boolean arrived) {
        try {
            if (!job.settled) {
                boolean complete = arrived && isComplete();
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

    /** What the game does in a frame that isn't about pixels. */
    private void keepUp() {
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
        due = Math.min(
            due,
            ((TimerAccess) time).mccontrol$lastMillis()
                + (1 - time.getGameTimeDeltaPartialTick(true)) * game.mccontrol$tickMillis(50)
        );
    }

    /** After all turns: nothing until the next tick is due, unless something was drawn. */
    void endRound() {
        double wait = due - Util.getMillis();
        due = Double.MAX_VALUE;
        if (drew) {
            drew = false;
            return;
        }
        RenderSystem.executePendingTasks();
        // Animated textures use memory of the frame, and Vulkan frees nothing before a frame ends.
        RenderSystem.getDevice().createCommandEncoder().submit();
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
        if (!Seat.isDrawn())
            return;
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
