package mccontrol;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.NativeImage;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import net.minecraft.client.Screenshot;

/** What an account sees over some ticks, for as many as asked or while a script runs. */
abstract class Filming extends Drawing.Job {
    /** On one sheet. When there are more, it keeps every other one, so that a long script still fits. */
    private static final int MOST_PICTURES = 48;

    final Drawing drawing;
    /** Whether the pictures say where the account is. */
    final boolean withInfo;
    private final int length;
    private final Script script;
    private long firstTick;
    private long lastTaken = -1;
    /** Pictures that the graphics card still has. */
    private int onTheWay;
    /** Whether the last picture is taken. */
    private boolean over;
    /** Why it was ended before that, or null. */
    private String ended;

    static void addTo(Operations operations, Drawing drawing) {
        // Whoever makes a film of the frames has to know their size before the first one.
        operations.add("film_size", (session, arguments) -> {
            var target = session.mc.gameRenderer.mainRenderTarget();
            int more = arguments.get("info").getAsBoolean() ? Info.height(target.width) : 0;
            return Map.of("width", target.width, "height", target.height + more);
        });
        operations.add("film", (session, arguments) -> {
            var pipe = Path.of(arguments.get("pipe").getAsString());
            Problem.unless(Files.exists(pipe), "There is no " + pipe + ".");
            Labels.load(session.mc);
            return drawing.add(new Film(session, drawing, operations, arguments, pipe));
        });
        operations.add("sheet", (session, arguments) -> {
            Labels.load(session.mc);
            return drawing.add(new Sheet(session, drawing, operations, arguments));
        });
    }

    private Filming(Session session, Drawing drawing, Operations operations, JsonObject arguments) {
        super(session, arguments.get("wait").getAsInt());
        this.drawing = drawing;
        withInfo = arguments.get("info").getAsBoolean();
        script = arguments.has("steps") ? new Script(session, operations, arguments) : null;
        length = script == null ? arguments.get("ticks").getAsInt() : 0;
        Problem.unless(script != null || length >= 1, "Give at least 1 tick.");
        reply.whenComplete((_, error) -> {
            // Nobody waits for the steps any more. The script sees this in its next tick.
            if (error != null && script != null)
                script.reply.completeExceptionally(error);
        });
    }

    /** Takes what is drawn, if it wants this tick. It is so for the ticks after `last` up to `tick`. */
    abstract void take(long last, long tick, boolean end);

    /** Gives what there is as the answer. Called once, after the last picture. */
    abstract void finish();

    /** Has the colors of this frame brought here, which takes some more frames. */
    void fetch(Consumer<NativeImage> taker) {
        onTheWay++;
        Screenshot.takeScreenshot(session.mc.gameRenderer.mainRenderTarget(), image -> {
            onTheWay--;
            if (reply.isDone())
                image.close();
            else
                taker.accept(image);
            finishAfterLast();
        });
    }

    private void finishAfterLast() {
        if (over && onTheWay == 0 && !reply.isDone())
            finish();
    }

    /** What there is so far is still worth something. */
    @Override
    void end(String why) {
        if (lastTaken < 0) {
            super.end(why);
            return;
        }
        ended = why;
        over = true;
        finishAfterLast();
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
        if (lastTaken < 0)
            firstTick = drawing.ticks();
        long tick = drawing.ticks() - firstTick;
        if (tick == lastTaken)
            return false;
        boolean end = script == null ? tick >= length : script.reply.isDone();
        take(lastTaken, tick, end);
        // The first picture shows how it was before.
        if (lastTaken < 0 && script != null)
            script.start();
        lastTaken = tick;
        over = end;
        return end;
    }

    /** What the caller hears besides what came out: how the steps went. */
    Map<String, Object> result() {
        var result = new LinkedHashMap<String, Object>();
        result.put("ticks", lastTaken);
        if (script != null && script.reply.join() instanceof Map<?, ?> steps)
            steps.forEach((key, value) -> result.put((String) key, value));
        if (ended != null)
            result.put("ended", ended);
        return result;
    }

    /** Sends the colors of each tick's picture through a pipe, where ffmpeg makes a film of them. */
    private static final class Film extends Filming {
        private final ExecutorService writer = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().daemon().name("mc-control film").factory()
        );
        private final Path path;
        private final int width, height;
        private FileChannel pipe;

        Film(
            Session session,
            Drawing drawing,
            Operations operations,
            JsonObject arguments,
            Path path
        ) {
            super(session, drawing, operations, arguments);
            this.path = path;
            width = arguments.get("width").getAsInt();
            height = arguments.get("height").getAsInt();
            // Closes the pipe in any case, or ffmpeg would wait for more.
            reply.whenComplete((_, _) -> {
                writer.execute(this::close);
                writer.shutdown();
            });
        }

        private void close() {
            try {
                if (pipe != null)
                    pipe.close();
            } catch (java.io.IOException ignored) {}
        }

        @Override
        void take(long last, long tick, boolean end) {
            var info = withInfo ? Info.of(session, drawing) : null;
            fetch(image -> {
                try {
                    writer.execute(() -> write(image, info, tick - last));
                } catch (RejectedExecutionException e) {
                    // It has ended in this moment, by an error or by the caller.
                    image.close();
                }
            });
        }

        @Override
        void finish() {
            var result = result();
            try {
                writer.execute(() -> reply.complete(result));
            } catch (RejectedExecutionException ignored) {}
        }

        /** When the game did several ticks at once, the picture stands for all of them, so that the time stays right. */
        private void write(NativeImage frame, Info info, long times) {
            try (var image = info == null ? frame : info.over(frame)) {
                Problem.unless(
                    image.getWidth() == width && image.getHeight() == height,
                    "The window changed its size. Film again, and leave the window alone."
                );
                if (pipe == null)
                    pipe = FileChannel.open(path, StandardOpenOption.WRITE);
                for (long i = 0; i < times; i++)
                    for (var bytes = image.getPixelBytes(); bytes.hasRemaining();)
                        pipe.write(bytes);
            } catch (Exception e) {
                reply.completeExceptionally(e);
            }
        }
    }

    /** Puts every so many ticks a small picture on one large one. */
    private static final class Sheet extends Filming {
        private record Picture(NativeImage image, long tick, Labels.Line position) {}

        private final ArrayList<Picture> pictures = new ArrayList<>();
        private final Path file;
        private final int columns, cell;
        private int every;
        private long next;

        Sheet(Session session, Drawing drawing, Operations operations, JsonObject arguments) {
            super(session, drawing, operations, arguments);
            file = Path.of(arguments.get("path").getAsString());
            every = arguments.get("every").getAsInt();
            columns = arguments.get("columns").getAsInt();
            cell = arguments.get("width").getAsInt() / columns;
            Problem.unless(
                every >= 1 && columns >= 1,
                "Give at least 1 for --every and --columns."
            );
            reply.whenComplete((_, error) -> {
                if (error != null)
                    session.mc.execute(() -> pictures.forEach(picture -> picture.image.close()));
            });
            Problem.unless(
                cell >= 60,
                "Pictures of " + cell + " pixels show nothing. Use fewer --columns or more --width."
            );
        }

        @Override
        void take(long last, long tick, boolean end) {
            if (tick < next && !end)
                return;
            next = tick - tick % every + every;
            var position = withInfo ? Info.position(session) : null;
            fetch(image -> {
                var small =
                    new NativeImage(cell, cell * image.getHeight() / image.getWidth(), false);
                try (image) {
                    image.resizeSubRectTo(0, 0, image.getWidth(), image.getHeight(), small);
                }
                pictures.add(new Picture(small, tick, position));
                if (!end && pictures.size() == MOST_PICTURES)
                    thinOut();
            });
        }

        private void thinOut() {
            every *= 2;
            for (int i = pictures.size() - 1; i > 0; i -= 2)
                pictures.remove(i).image.close();
        }

        @Override
        void finish() {
            int strip = (withInfo ? 2 : 1) * Labels.HEIGHT;
            int high = pictures.getFirst().image.getHeight() + strip;
            int rows = Math.ceilDiv(pictures.size(), columns);
            var sheet =
                new NativeImage(cell * Math.min(columns, pictures.size()), high * rows, true);
            // Black where there is no picture.
            sheet.fillRect(0, 0, sheet.getWidth(), sheet.getHeight(), 0xFF000000);
            for (int i = 0; i < pictures.size(); i++) {
                int left = i % columns * cell, top = i / columns * high;
                var picture = pictures.get(i);
                try (var image = picture.image) {
                    image.copyRect(
                        sheet,
                        0,
                        0,
                        left,
                        top + strip,
                        cell,
                        image.getHeight(),
                        false,
                        false
                    );
                }
                Labels.write(sheet, left, top, cell, new Labels.Line("tick " + picture.tick));
                if (withInfo)
                    Labels.write(sheet, left, top + Labels.HEIGHT, cell, picture.position);
            }
            Thread.startVirtualThread(() -> {
                try (sheet) {
                    Pictures.write(sheet, file);
                    var result = new LinkedHashMap<String, Object>();
                    result.put("path", file.toString());
                    result.put("width", sheet.getWidth());
                    result.put("height", sheet.getHeight());
                    result.put("every", every);
                    result.putAll(result());
                    reply.complete(result);
                } catch (Exception e) {
                    reply.completeExceptionally(e);
                }
            });
        }
    }
}
