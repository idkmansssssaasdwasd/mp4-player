package dev.customdisc;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;

public final class CustomDiscPlugin extends JavaPlugin {
    private Settings settings;
    private TrackStore store;
    private Items items;
    private Hud hud;
    private PackDelivery packs;
    private PackServer packServer;
    private AudioService audio;
    private PlaybackManager playback;
    private ChatInput chatInput;
    private Mp3Gui gui;
    private final Map<UUID, Long> cooldowns = new ConcurrentHashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        settings = Settings.from(getConfig());
        try {
            store = new TrackStore(getDataFolder().toPath().resolve("cache"), getLogger());
            store.load();
        } catch (IOException e) {
            getLogger().log(Level.SEVERE, "Could not prepare the cache folder", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        items = new Items(this);
        items.registerRecipes();
        hud = new Hud(this);
        packs = new PackDelivery(this);
        playback = new PlaybackManager(this);
        audio = new AudioService(this);
        chatInput = new ChatInput(this);
        gui = new Mp3Gui(this);
        startPackServer();

        PluginManager pm = getServer().getPluginManager();
        pm.registerEvents(packs, this);
        pm.registerEvents(new GeneralListener(this), this);
        pm.registerEvents(new JukeboxListener(this), this);
        pm.registerEvents(gui, this);
        pm.registerEvents(chatInput, this);

        PluginCommand cmd = Objects.requireNonNull(getCommand("customdisc"));
        CustomDiscCommand handler = new CustomDiscCommand(this);
        cmd.setExecutor(handler);
        cmd.setTabCompleter(handler);

        audio.checkToolsAsync();
        getLogger().info("CustomDisc enabled with " + store.all().size() + " cached track(s).");
    }

    @Override
    public void onDisable() {
        if (playback != null) playback.shutdown();
        if (hud != null) hud.shutdown();
        if (audio != null) audio.shutdown();
        if (packServer != null) packServer.stop();
        if (items != null) items.unregisterRecipes();
    }

    void reloadAll() {
        reloadConfig();
        settings = Settings.from(getConfig());
        startPackServer();
    }

    private void startPackServer() {
        if (packServer != null) {
            packServer.stop();
            packServer = null;
        }
        packs.setBaseSha1(null);
        if (!settings.packEnabled()) {
            getLogger().warning("Resource-pack hosting is disabled in config.yml - audio and textures will not reach players.");
            return;
        }
        if (settings.packPublicUrl().isBlank()) {
            getLogger().warning("resource-pack.public-url is empty. Set it (e.g. http://YOUR_IP:" + settings.packPort()
                    + ") or players cannot receive audio or textures.");
            return;
        }
        try {
            Path basePack = store.packsDir().resolve("base.zip");
            String sha1 = PackBuilder.writeBasePack(basePack, settings.packFormat());
            packServer = new PackServer(this, basePack);
            packServer.start();
            packs.setBaseSha1(sha1);
            getLogger().info("Resource-pack server listening on " + settings.packBindAddress() + ":" + settings.packPort()
                    + " (public URL " + settings.packPublicUrl() + ")");
        } catch (IOException e) {
            getLogger().log(Level.SEVERE, "Could not start the resource-pack server on port " + settings.packPort(), e);
        }
    }

    /** Runs on the main thread; safe to call from worker threads. */
    void sync(Runnable r) {
        if (isEnabled()) Bukkit.getScheduler().runTask(this, r);
    }

    /**
     * Gets a track (cache hit, or async download with progress messages and a per-player cooldown for new
     * downloads) and hands it to {@code onReady} on the main thread.
     */
    void requestTrack(Player p, String videoId, BiConsumer<Player, Track> onReady) {
        UUID uuid = p.getUniqueId();
        if (!store.isComplete(TrackStore.idFor(videoId))) {
            int cd = settings.downloadCooldownSeconds();
            if (cd > 0 && !p.hasPermission("customdisc.bypass")) {
                long now = System.currentTimeMillis();
                Long last = cooldowns.get(uuid);
                if (last != null && now - last < cd * 1000L) {
                    long wait = (cd * 1000L - (now - last) + 999) / 1000;
                    p.sendMessage(Msg.err("Please wait " + wait + "s before downloading another new song."));
                    return;
                }
                cooldowns.put(uuid, now);
            }
            p.sendMessage(Msg.info("Working on it - new songs can take a little while..."));
        }
        audio.fetch(videoId, msg -> sync(() -> {
            Player pl = Bukkit.getPlayer(uuid);
            if (pl != null) pl.sendMessage(Msg.info(msg));
        })).whenComplete((track, ex) -> sync(() -> {
            Player pl = Bukkit.getPlayer(uuid);
            if (pl == null) return;
            if (ex != null) {
                pl.sendMessage(Msg.err(AudioService.messageOf(ex)));
                return;
            }
            onReady.accept(pl, track);
        }));
    }

    Settings settings() { return settings; }

    TrackStore store() { return store; }

    Items items() { return items; }

    Hud hud() { return hud; }

    PackDelivery packs() { return packs; }

    AudioService audio() { return audio; }

    PlaybackManager playback() { return playback; }

    ChatInput chatInput() { return chatInput; }

    Mp3Gui gui() { return gui; }
}
