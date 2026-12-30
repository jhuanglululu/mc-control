package mccontrol;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;
import mccontrol.mixin.CreativeScreenAccess;
import mccontrol.mixin.CreativeTabAccess;
import mccontrol.mixin.CreativeTabsAccess;
import mccontrol.mixin.GameRendererAccess;
import mccontrol.mixin.HudAccess;
import mccontrol.mixin.KeyMappingAccess;
import mccontrol.mixin.LevelExtractorAccess;
import mccontrol.mixin.MinecraftAccess;
import mccontrol.mixin.OptionAccess;
import mccontrol.mixin.OptionsAccess;
import mccontrol.mixin.ParticleEngineAccess;
import mccontrol.mixin.ToggleKeyMappingAccess;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.InputType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.User;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.client.gui.components.debug.DebugScreenEntry;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.main.GameConfig;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.server.DownloadedPackSource;
import net.minecraft.gizmos.SimpleGizmoCollector.GizmoInstance;
import net.minecraft.network.Connection;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.HitResult;

/**
 * All that the game keeps for its one player. Every account has a set of its own, and takes the game's place with it
 * for its ticks, its packets, its tasks, its operations and its pictures. In between, its things lie here.
 */
public final class Seat {
    /** Whose work a thread does that isn't the game's: one that connects, or one that reads from a connection. */
    private static final ThreadLocal<Seat> OWNER = new ThreadLocal<>();

    private static final List<Seat> ALL = new ArrayList<>();
    private static Minecraft mc;
    private static List<KeyMapping> keys;
    private static List<CreativeModeTab> tabs;
    /** The game's own, for when nobody is online. */
    private static Seat own;
    /** Whose things the game has now. */
    private static Seat current;
    /** Who used the game last: a person at the window sees this one and plays it. */
    private static Seat shown;
    /** Whose world the renderer has. It only changes for a picture, as all meshes are built anew then. */
    private static Seat drawn;

    /** Null for the game's own. */
    final Session session;
    /** Null for the game's own, which also loads what those of the accounts ask for. */
    final DownloadedPackSource source;
    /** Number of the folder for its downloads. */
    private final int number;
    final Packs.Wish wish = new Packs.Wish();
    /** What its server last said about tags, once it holds for the game. */
    Tags tags = new Tags();
    boolean gone;
    /** Raised when it leaves a server, so that what a thread still wants to say about that is dropped. */
    private int login;
    private Connection connection;
    private Object playAddon, configurationAddon;
    /** For `Drawing`, to see whether it ticked. */
    long seenTick;

    private Gui gui;
    private User user;
    private MultiPlayerGameMode gameMode;
    private ClientLevel level;
    private LocalPlayer player;
    private Connection pendingConnection;
    private Entity crosshairPick;
    private HitResult hit;
    private int rightClickDelay, missTime;
    /** Screens go by it for what has the focus at first. */
    private InputType inputType = InputType.NONE;
    private ParticleEngine particles;
    private DeltaTracker.Timer timer;
    private long ticks;
    private List<GizmoInstance> gizmos = new ArrayList<>();

    private Camera camera;
    private float darkening, darkeningBefore;
    private Identifier postEffect;
    private boolean postEffectActive;

    private CameraType cameraType = CameraType.FIRST_PERSON;
    private boolean smoothCamera;
    private Object fov, distance;
    private int serverDistance;
    /** What the debug keys of the game show. Null: what its own profile says, which this never changes. */
    Boolean hitboxes, chunkBorders;

    private final boolean[] down = new boolean[keys.size()];
    private final int[] clicks = new int[keys.size()];
    private final boolean[] released = new boolean[keys.size()];

    private CreativeModeTab tab = CreativeModeTabs.getDefaultTab();
    private CreativeModeTab.ItemDisplayParameters tabParameters;
    private final Object[] tabItems = new Object[tabs.size()];
    private final Object[] tabSearchItems = new Object[tabs.size()];
    private List<ItemStack> tabSlots;

    private int fittedReload;

    /** The game's own, which it has now. */
    private Seat() {
        session = null;
        source = null;
        number = 0;
        store();
    }

    Seat(Session session, User user) {
        this.session = session;
        this.user = user;
        number = Stream.iterate(1, n -> n + 1)
            .filter(n -> ALL.stream().noneMatch(seat -> seat.number == n))
            .findFirst()
            .orElseThrow();
        source = new DownloadedPackSource(
            mc,
            mc.gameDirectory.toPath().resolve("downloads/account-" + number),
            new GameConfig.UserData(user, mc.getProxy())
        );
        ALL.add(this);
        gui = new Gui(mc, new Hud(mc), mc.gameRenderer.gameRenderState().guiRenderState);
        // Those that the game's reloads fill.
        ((HudAccess) gui.hud).mccontrol$setWaypointStyles(
            ((HudAccess) mc.gui.hud).mccontrol$waypointStyles()
        );
        particles = new ParticleEngine(
            null,
            ((ParticleEngineAccess) mc.particleEngine).mccontrol$resources()
        );
        timer = new DeltaTracker.Timer(
            20,
            Util.getMillis(),
            ((MinecraftAccess) mc)::mccontrol$tickMillis
        );
        camera = new Camera();
        // How the game was started. What `mcc view` sets is of one account.
        fov = own.option(mc.options.fov(), own.fov);
        distance = own.option(mc.options.renderDistance(), own.distance);
        for (int i = 0; i < tabItems.length; i++) {
            tabItems[i] = new java.util.LinkedHashSet<>();
            tabSearchItems[i] = new java.util.LinkedHashSet<>();
        }
    }

    private Object option(OptionInstance<?> option, Object stored) {
        return this == current ? option.get() : stored;
    }

    static void start(Minecraft minecraft) {
        mc = minecraft;
        keys = List.copyOf(KeyMappingAccess.mccontrol$all().values());
        tabs = List.copyOf(CreativeModeTabs.allTabs());
        own = new Seat();
        current = shown = drawn = own;
        ALL.add(own);
        ((ParticleEngineAccess) mc.particleEngine).mccontrol$resources().onReload(() -> {
            current.store();
            ALL.forEach(seat -> seat.particles.clearParticles());
        });
    }

    /** Null before the start, and in a game that mcc didn't start. */
    static Seat current() {
        return current;
    }

    static Seat own() {
        return own;
    }

    static Seat of(DownloadedPackSource source) {
        for (var seat : ALL)
            if (seat.source == source)
                return seat;
        return null;
    }

    /** The accounts on servers, without the one that is there. */
    static Stream<Seat> others() {
        return ALL.stream()
            .filter(seat -> seat != current && seat.session != null && seat.isConnected());
    }

    /** The latest that it made, or null. */
    Connection connection() {
        return connection;
    }

    boolean isConnected() {
        return connection != null && connection.isConnected();
    }

    // Taking the game's place

    /** Gives the game this one's things. */
    void enter() {
        if (current == this)
            return;
        // The loading screen is the game's own, whoever is there.
        var overlay = mc.gui.overlay();
        current.store();
        load();
        current = this;
        mc.gui.setOverlay(overlay);
        // The window or the fonts may have changed in the meantime.
        var screen = mc.gui.screen();
        var window = mc.getWindow();
        int width = window.getGuiScaledWidth(), height = window.getGuiScaledHeight();
        if (
            screen != null
            && (screen.width != width || screen.height != height || fittedReload != Packs.reloads)
        )
            screen.resize(width, height);
        fittedReload = Packs.reloads;
    }

    <T> T with(Supplier<T> work) {
        var before = current;
        enter();
        try {
            return work.get();
        } finally {
            before.enter();
        }
    }

    void run(Runnable work) {
        with(() -> {
            work.run();
            return null;
        });
    }

    private void store() {
        var game = (MinecraftAccess) mc;
        gui = mc.gui;
        user = mc.getUser();
        gameMode = mc.gameMode;
        level = mc.level;
        player = mc.player;
        pendingConnection = game.mccontrol$pendingConnection();
        crosshairPick = mc.crosshairPickEntity;
        hit = mc.hitResult;
        rightClickDelay = game.mccontrol$rightClickDelay();
        missTime = game.mccontrol$missTime();
        inputType = mc.getLastInputType();
        particles = mc.particleEngine;
        timer = game.mccontrol$timer();
        ticks = game.mccontrol$ticks();
        gizmos = game.mccontrol$gizmos();

        var renderer = (GameRendererAccess) mc.gameRenderer;
        camera = mc.gameRenderer.mainCamera();
        darkening = renderer.mccontrol$darkening();
        darkeningBefore = renderer.mccontrol$darkeningBefore();
        postEffect = mc.gameRenderer.spectatedEntityPostEffect();
        postEffectActive = renderer.mccontrol$postEffectActive();

        cameraType = mc.options.getCameraType();
        smoothCamera = mc.options.smoothCamera;
        fov = mc.options.fov().get();
        distance = mc.options.renderDistance().get();
        serverDistance = ((OptionsAccess) mc.options).mccontrol$serverDistance();

        for (int i = 0; i < down.length; i++) {
            var key = (KeyMappingAccess) keys.get(i);
            down[i] = key.mccontrol$down();
            clicks[i] = key.mccontrol$clicks();
            if (key instanceof ToggleKeyMappingAccess toggle)
                released[i] = toggle.mccontrol$released();
        }

        tab = CreativeScreenAccess.mccontrol$tab();
        tabParameters = CreativeTabsAccess.mccontrol$parameters();
        for (int i = 0; i < tabItems.length; i++) {
            var items = (CreativeTabAccess) tabs.get(i);
            tabItems[i] = items.mccontrol$items();
            tabSearchItems[i] = items.mccontrol$searchItems();
        }
        // The slots are the same ones for every such screen.
        tabSlots = mc.gui.screen() instanceof CreativeModeInventoryScreen
            ? List.copyOf(CreativeScreenAccess.mccontrol$slots().getItems())
            : null;
    }

    @SuppressWarnings("unchecked")
    private void load() {
        var game = (MinecraftAccess) mc;
        game.mccontrol$setGui(gui);
        game.mccontrol$setUser(user);
        mc.gameMode = gameMode;
        mc.level = level;
        mc.player = player;
        game.mccontrol$setPendingConnection(pendingConnection);
        mc.crosshairPickEntity = crosshairPick;
        mc.hitResult = hit;
        game.mccontrol$setRightClickDelay(rightClickDelay);
        game.mccontrol$setMissTime(missTime);
        game.mccontrol$setLastInputType(inputType);
        game.mccontrol$setParticleEngine(particles);
        game.mccontrol$setTimer(timer);
        game.mccontrol$setTicks(ticks);
        game.mccontrol$setGizmos(gizmos);

        var renderer = (GameRendererAccess) mc.gameRenderer;
        renderer.mccontrol$setCamera(camera);
        renderer.mccontrol$setDarkening(darkening);
        renderer.mccontrol$setDarkeningBefore(darkeningBefore);
        renderer.mccontrol$setPostEffect(postEffect);
        renderer.mccontrol$setPostEffectActive(postEffectActive);

        mc.options.setCameraType(cameraType);
        mc.options.smoothCamera = smoothCamera;
        // Without what the game does when a person changes them.
        ((OptionAccess<Object>) (Object) mc.options.fov()).mccontrol$setValue(fov);
        ((OptionAccess<Object>) (Object) mc.options.renderDistance()).mccontrol$setValue(distance);
        mc.options.setServerRenderDistance(serverDistance);

        for (int i = 0; i < down.length; i++) {
            var key = (KeyMappingAccess) keys.get(i);
            key.mccontrol$setDown(down[i]);
            key.mccontrol$setClicks(clicks[i]);
            if (key instanceof ToggleKeyMappingAccess toggle)
                toggle.mccontrol$setReleased(released[i]);
        }

        CreativeScreenAccess.mccontrol$setTab(tab);
        CreativeTabsAccess.mccontrol$setParameters(tabParameters);
        for (int i = 0; i < tabItems.length; i++) {
            var items = (CreativeTabAccess) tabs.get(i);
            items.mccontrol$setItems((java.util.Collection<ItemStack>) tabItems[i]);
            items.mccontrol$setSearchItems((java.util.Set<ItemStack>) tabSearchItems[i]);
        }
        if (tabSlots != null)
            for (int i = 0; i < tabSlots.size(); i++)
                CreativeScreenAccess.mccontrol$slots().setItem(i, tabSlots.get(i));
    }

    // Who a person sees, and whose world the renderer has

    static Seat shown() {
        return shown;
    }

    /** From now on, between the turns of the accounts, the game has this one's things. */
    void show() {
        shown = this;
    }

    /** After the turns. The mouse goes with who is shown. */
    static void enterShown() {
        if (current == shown)
            return;
        shown.enter();
        if (mc.gui.screen() == null && mc.level != null)
            mc.mouseHandler.grabMouse();
        else
            mc.mouseHandler.releaseMouse();
    }

    /** Before a frame of the one that is there. Returns whether the renderer had another world. */
    static boolean drawCurrent() {
        // The boxes and borders of this one. The game asks for that only when its own list changes.
        mc.levelExtractor.debugRenderer.refreshRendererList();
        if (drawn == current)
            return false;
        drawn = current;
        ((LevelExtractorAccess) mc.levelExtractor).mccontrol$transientBlocks().clear();
        mc.levelExtractor.setLevel(mc.level);
        // The direction of light differs between dimensions.
        mc.gameRenderer.setLevel(mc.level);
        return true;
    }

    /** When it has left. The game goes on with its turn before another takes the place. */
    void close(Seat next) {
        gone = true;
        ALL.remove(this);
        if (shown == this)
            shown = next;
        if (drawn == this) {
            mc.levelExtractor.setLevel(null);
            drawn = null;
        }
        if (connection != null)
            connection.disconnect(net.minecraft.network.chat.Component.literal("Left"));
        try {
            source.close();
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /** Ends its connection from this side, for a reason that its screen then tells. */
    void refuse(String why) {
        connection.disconnect(net.minecraft.network.chat.Component.literal(why));
    }

    // What the game asks, through the mixins

    /** Whose work this thread does now, or null if that is nobody's. */
    private static Seat owner() {
        return current != null && mc.isSameThread() ? current : OWNER.get();
    }

    public static Seat ownerOrNull() {
        return owner();
    }

    /** Does the work of another thread for this one. */
    public static void own(Seat seat, Runnable work) {
        var before = OWNER.get();
        OWNER.set(seat);
        try {
            work.run();
        } finally {
            OWNER.set(before);
        }
    }

    /** Has the game's thread do this in the place of whom it is for. */
    public static void handle(Seat seat, Runnable work) {
        if (seat == null || current == null)
            work.run();
        else if (!seat.gone)
            seat.run(work);
    }

    /** A task for the game's thread, which is for the one that gives it. */
    public static Runnable task(Runnable task) {
        var seat = owner();
        if (seat == null)
            return task;
        // What a thread that connects still says after its account left the server would end the next connection.
        boolean connects = !mc.isSameThread();
        int login = seat.login;
        return () -> {
            if (!seat.gone && (!connects || login == seat.login))
                seat.run(task);
            else if (!connects)
                task.run();
        };
    }

    /** Instead of dropping the tasks of all. Returns whether the game must do it itself. */
    public static boolean dropTasks() {
        if (current == null)
            return true;
        current.login++;
        current.playAddon = null;
        return false;
    }

    public static void connecting(Connection connection) {
        var seat = owner();
        if (seat != null)
            seat.connection = connection;
    }

    public static User user(User usual) {
        var seat = current == null || mc.isSameThread() ? null : OWNER.get();
        return seat == null ? usual : seat.user;
    }

    /** What a login tells of the view distance, on the thread of its connection. */
    public static Object distance(Object usual) {
        var seat = current == null || mc.isSameThread() ? null : OWNER.get();
        return seat == null || seat == current ? usual : seat.distance;
    }

    /** Whether something of the game's debug screen is on. */
    public static boolean shows(ResourceKey<DebugScreenEntry> entry, boolean usual) {
        if (current == null)
            return usual;
        Boolean wanted = entry == DebugScreenEntries.ENTITY_HITBOXES
            ? current.hitboxes
            : entry == DebugScreenEntries.CHUNK_BORDERS ? current.chunkBorders : null;
        return wanted == null ? usual : wanted;
    }

    public static DownloadedPackSource source(DownloadedPackSource usual) {
        var seat = owner();
        return seat == null || seat.source == null ? usual : seat.source;
    }

    public static boolean isAccount() {
        return current != null && current.session != null;
    }

    /** For what happens once in the game: its sound, its animated textures, its mouse. */
    public static boolean isShown() {
        return current == shown;
    }

    /** Whether the renderer has the world of the one that is there. */
    public static boolean isDrawn() {
        return current == drawn;
    }

    /** The game digs only while it has grabbed the mouse, which it can't in a window without focus. */
    public static boolean holdsKeys() {
        return isAccount() && current.session.holdsKeys();
    }

    // Fabric API keeps these once for the game, and two may log in at the same time.

    public static void setPlayAddon(Object addon) {
        owner().playAddon = addon;
    }

    public static Object playAddon() {
        return owner().playAddon;
    }

    public static void setConfigurationAddon(Object addon) {
        owner().configurationAddon = addon;
    }

    public static Object configurationAddon() {
        return owner().configurationAddon;
    }
}
