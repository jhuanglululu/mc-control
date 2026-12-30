package mccontrol;

import com.mojang.blaze3d.platform.NativeImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.util.Mth;

/**
 * Six pictures of 90 degrees in one. Only the camera turns, for the frames of these pictures, so the player keeps its
 * head still for the server. Each face waits by itself until all in its view is drawn, as Sodium only builds and shows
 * what is in view.
 */
public final class Around {
    private static final String[] DIRECTIONS =
        {"south", "south-west", "west", "north-west", "north", "north-east", "east", "south-east"};
    /** The face that the frame of this moment is for. */
    private static Face now;

    private Around() {}

    /** Where the camera looks instead of along the player's head: yaw and pitch, or null. */
    public static float[] view() {
        return now == null ? null : new float[] {now.yaw, now.pitch};
    }

    /** The world is drawn, and the HUD and the screen aren't yet. */
    public static void worldDrawn() {
        if (now != null)
            now.take();
    }

    static void addTo(Operations operations, Drawing drawing) {
        operations
            .add(
                "around",
                (session, arguments) -> {
                    var file = Path.of(arguments.get("path").getAsString());
                    var window = session.mc.getWindow();
                    int size = arguments.get("size").getAsInt();
                    Problem.unless(
                        session.mc.player != null,
                        session.name + " isn't in a world. See `mcc state`."
                    );
                    Problem
                        .unless(
                            window.getHeight() <= window.getWidth(),
                            "A window that is higher than wide can't show 90 degrees to each side. Start the game with other"
                                + " --width and --height."
                        );
                    Problem
                        .unless(
                            size >= 200 && size <= window.getHeight(),
                            "A face can have 200 to "
                                + window.getHeight()
                                + " pixels, the height of the window. More takes a game started with --fine."
                        );
                    Labels.load(session.mc);
                    var cube = new Cube(drawing, file, size);
                    float yaw = Mth.wrapDegrees(session.mc.player.getYRot());
                    int seconds = arguments.get("wait").getAsInt();
                    // As NE, since the whole word doesn't fit.
                    String front =
                        compass(yaw).replaceAll("(\\w)\\w*-?", "$1").toUpperCase(Locale.ROOT);
                    for (int i = 0; i < 4; i++) {
                        float turned = Mth.wrapDegrees(yaw + 90 * i);
                        String side = new String[] {"FRONT", "RIGHT", "BACK", "LEFT"}[i];
                        cube.add(
                            session,
                            seconds,
                            turned,
                            0,
                            i,
                            side + "  " + compass(turned) + "  yaw " + degrees(turned) + " pitch 0"
                        );
                    }
                    cube.add(
                        session,
                        seconds,
                        yaw,
                        -90,
                        4,
                        "UP  yaw " + degrees(yaw) + " pitch -90  bottom edge " + front
                    );
                    cube.add(
                        session,
                        seconds,
                        yaw,
                        90,
                        5,
                        "DOWN  yaw " + degrees(yaw) + " pitch 90  top edge " + front
                    );
                    cube.faces.forEach(drawing::add);
                    // One that fails ends the others, and so does the end of whoever asked.
                    cube.reply.whenComplete((_, _) -> cube.faces.forEach(face -> face.reply.cancel(
                        false
                    )));
                    return cube.reply;
                }
            );
    }

    /** Never "-180" or "-0". */
    private static int degrees(float yaw) {
        int degrees = Math.round(yaw);
        return degrees == -180 ? 180 : degrees;
    }

    static String compass(float yaw) {
        return DIRECTIONS[Math.floorMod(Math.round(yaw / 45), 8)];
    }

    private static final class Cube {
        final CompletableFuture<Object> reply = new CompletableFuture<>();
        final ArrayList<Face> faces = new ArrayList<>();
        private final long begun = System.nanoTime();
        private final Drawing drawing;
        private final Path file;
        private final int size;
        private final NativeImage picture;
        private Labels.Line line;
        private int taken;

        Cube(Drawing drawing, Path file, int size) {
            this.drawing = drawing;
            this.file = file;
            this.size = size;
            picture = new NativeImage(3 * size, 2 * (size + Labels.HEIGHT), true);
            reply.whenComplete((_, error) -> {
                if (error != null)
                    Minecraft.getInstance().execute(picture::close);
            });
        }

        void add(Session session, int seconds, float yaw, float pitch, int place, String label) {
            var face = new Face(
                session,
                seconds,
                yaw,
                pitch,
                // All six are of about the same moment, and the first stands for them.
                () -> line = line == null ? Info.player(session, drawing) : line,
                image -> put(image, place, label)
            );
            face.reply.whenComplete((_, error) -> {
                if (error != null)
                    reply.completeExceptionally(error);
            });
            faces.add(face);
        }

        /** Adds the middle square of a frame. */
        private void put(NativeImage image, int place, String label) {
            if (reply.isDone()) {
                image.close();
                return;
            }
            int left = place % 3 * size, top = place / 3 * (size + Labels.HEIGHT);
            int edge = image.getHeight();
            try (
                image;
                var face = new NativeImage(size, size, false)
            ) {
                image.resizeSubRectTo((image.getWidth() - edge) / 2, 0, edge, edge, face);
                face.copyRect(picture, 0, 0, left, top + Labels.HEIGHT, size, size, false, false);
            }
            Labels.write(picture, left, top, size, new Labels.Line(label));
            if (++taken < 6)
                return;
            Thread.startVirtualThread(() -> {
                try (var picture = Labels.over(this.picture, line)) {
                    Pictures.write(picture, file);
                    var result = new LinkedHashMap<String, Object>();
                    result.put("path", file.toString());
                    result.put("width", picture.getWidth());
                    result.put("height", picture.getHeight());
                    result.put("seconds", (System.nanoTime() - begun) / 1_000_000 / 1000.0);
                    reply.complete(result);
                } catch (Exception e) {
                    reply.completeExceptionally(e);
                }
            });
        }
    }

    private static final class Face extends Drawing.Job {
        private final float yaw, pitch;
        private final Runnable note;
        private final java.util.function.Consumer<NativeImage> taker;
        private CameraType usual;
        private boolean ready, taken;

        Face(
            Session session,
            int seconds,
            float yaw,
            float pitch,
            Runnable note,
            java.util.function.Consumer<NativeImage> taker
        ) {
            super(session, seconds);
            this.yaw = yaw;
            this.pitch = pitch;
            this.note = note;
            this.taker = taker;
        }

        @Override
        boolean usesOwnCamera() {
            return true;
        }

        @Override
        void unsettle() {
            super.unsettle();
            ready = false;
        }

        @Override
        void before() {
            now = this;
            // In any other view, --hitboxes shows the player's own box, which would be around this camera.
            usual = session.mc.options.getCameraType();
            session.mc.options.setCameraType(CameraType.FIRST_PERSON);
            var renderer = session.mc.gameRenderer;
            // 90 degrees, and no hand.
            renderer.mainCamera().enablePanoramicMode();
            renderer.setRenderBlockOutline(false);
        }

        @Override
        void after() {
            now = null;
            session.mc.options.setCameraType(usual);
            var renderer = session.mc.gameRenderer;
            renderer.mainCamera().disablePanoramicMode();
            renderer.setRenderBlockOutline(true);
        }

        void take() {
            if (!ready || taken)
                return;
            taken = true;
            note.run();
            Screenshot.takeScreenshot(session.mc.gameRenderer.mainRenderTarget(), taker);
        }

        /** Only after a frame it is known that the frame had everything, so the picture is of the next one. */
        @Override
        boolean drawn() {
            ready = true;
            return taken;
        }
    }
}
