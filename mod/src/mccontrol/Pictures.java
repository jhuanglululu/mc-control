package mccontrol;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.NativeImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.CameraType;
import net.minecraft.client.Screenshot;

/** What an account sees: how it looks, and pictures of it. */
final class Pictures {
    private Pictures() {}

    static void addTo(Operations operations, Drawing drawing) {
        operations.add("view", Pictures::view);
        operations.add("screenshot", (session, arguments) -> {
            var file = Path.of(arguments.get("path").getAsString());
            Problem.unless(
                file.isAbsolute() && Files.isDirectory(file.getParent()),
                "There is no folder " + file.getParent() + "."
            );
            Labels.load(session.mc);
            return drawing.add(new Picture(
                session,
                drawing,
                arguments.get("wait").getAsInt(),
                file,
                arguments.get("info").getAsBoolean()
            ));
        });
        operations.add("record", (session, arguments) -> {
            var folder = Path.of(arguments.get("folder").getAsString());
            int ticks = arguments.get("frames").getAsInt();
            int shrink = arguments.get("shrink").getAsInt();
            Problem.unless(
                folder.isAbsolute() && Files.isDirectory(folder),
                "There is no folder " + folder + "."
            );
            Problem.unless(
                ticks >= 1 && ticks <= 500,
                "Record 1 to 500 frames, one for each tick."
            );
            var target = session.mc.gameRenderer.mainRenderTarget();
            Problem.unless(
                shrink >= 1
                    && shrink <= 8
                    && target.width % shrink == 0
                    && target.height % shrink == 0,
                "A picture of "
                    + target.width
                    + " by "
                    + target.height
                    + " pixels can only shrink by a number up to 8 that divides both."
            );
            return drawing.add(new Recording(
                session,
                drawing,
                arguments.get("wait").getAsInt(),
                folder,
                ticks,
                shrink
            ));
        });
        operations.add("wait_drawn", (session, arguments) -> drawing.add(new Drawing.Job(
            session,
            arguments.get("wait").getAsInt()
        ) {
            @Override
            boolean drawn() {
                return reply.complete(State.of(session, drawing));
            }
        }));
    }

    private static final class Picture extends Drawing.Job {
        private final Drawing drawing;
        private final Path file;
        private final boolean withInfo;
        private final long begun = System.nanoTime();

        Picture(Session session, Drawing drawing, int seconds, Path file, boolean withInfo) {
            super(session, seconds);
            this.drawing = drawing;
            this.file = file;
            this.withInfo = withInfo;
        }

        @Override
        boolean drawn() {
            var info = withInfo ? Info.of(session, drawing) : null;
            Screenshot.takeScreenshot(
                session.mc.gameRenderer.mainRenderTarget(),
                frame -> Thread.startVirtualThread(() -> {
                    try (var image = info == null ? frame : info.over(frame)) {
                        write(image, file);
                        var result = new LinkedHashMap<String, Object>();
                        result.put("path", file.toString());
                        result.put("width", image.getWidth());
                        result.put("height", image.getHeight());
                        result.put("seconds", (System.nanoTime() - begun) / 1_000_000 / 1000.0);
                        reply.complete(result);
                    } catch (Exception e) {
                        reply.completeExceptionally(e);
                    }
                })
            );
            return true;
        }
    }

    /** A picture of each of the next ticks, made smaller by `shrink`, in a folder. */
    private static final class Recording extends Drawing.Job {
        private final Drawing drawing;
        private final Path folder;
        private final int count, shrink;
        private final AtomicInteger written = new AtomicInteger();
        private long firstTick = -1;
        private int taken;

        Recording(
            Session session,
            Drawing drawing,
            int seconds,
            Path folder,
            int count,
            int shrink
        ) {
            super(session, seconds);
            this.drawing = drawing;
            this.folder = folder;
            this.count = count;
            this.shrink = shrink;
        }

        @Override
        String product() {
            return "film";
        }

        @Override
        boolean wantsFrame(boolean ticked) {
            return ticked;
        }

        @Override
        boolean drawn() {
            if (firstTick < 0)
                firstTick = drawing.ticks();
            // When the game does several ticks at once, the frame stands for all of them, so that the time stays right.
            while (taken < count && taken <= drawing.ticks() - firstTick)
                take(folder.resolve("%04d.png".formatted(taken++)));
            return taken == count;
        }

        private void take(Path file) {
            Screenshot.takeScreenshot(
                session.mc.gameRenderer.mainRenderTarget(),
                shrink,
                image -> Thread.startVirtualThread(() -> {
                    try (image) {
                        write(image, file);
                        if (written.incrementAndGet() == count)
                            reply.complete(Map.of("folder", folder.toString(), "frames", count));
                    } catch (Exception e) {
                        reply.completeExceptionally(e);
                    }
                })
            );
        }
    }

    /** Whoever sees the file sees all of it. */
    static void write(NativeImage image, Path file) throws java.io.IOException {
        var part = file.resolveSibling(file.getFileName() + ".part");
        image.writeToFile(part);
        Files.move(part, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    private static Object view(Session session, JsonObject arguments) {
        var mc = session.mc;
        var options = mc.options;
        if (arguments.has("fov")) {
            int fov = arguments.get("fov").getAsInt();
            Problem.unless(
                fov >= 30 && fov <= 110,
                "The field of view goes from 30 to 110 degrees."
            );
            options.fov().set(fov);
        }
        if (arguments.has("distance")) {
            int distance = arguments.get("distance").getAsInt();
            Problem.unless(
                distance >= 2 && distance <= 32,
                "The render distance goes from 2 to 32 chunks."
            );
            options.renderDistance().set(distance);
            session.expectChunks();
        }
        if (arguments.has("camera"))
            options.setCameraType(CameraType.valueOf(arguments.get("camera").getAsString()));
        if (arguments.has("hud") && arguments.get("hud").getAsBoolean() == mc.gui.hud.isHidden())
            mc.gui.hud.toggle();
        if (arguments.has("hitboxes"))
            session.seat.hitboxes = arguments.get("hitboxes").getAsBoolean();
        if (arguments.has("chunk_borders"))
            session.seat.chunkBorders = arguments.get("chunk_borders").getAsBoolean();
        session.act();
        return null;
    }
}
