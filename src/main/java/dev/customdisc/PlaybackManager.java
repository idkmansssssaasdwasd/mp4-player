package dev.customdisc;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.sound.SoundStop;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Jukebox;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

/** Private (MP3) and positional (jukebox) playback. Main thread only. */
final class PlaybackManager {
    private static final class JukeboxSession {
        final String key;
        final Location loc;
        final Track track;
        final Set<UUID> heard = new HashSet<>();
        BukkitTask endTask;

        JukeboxSession(String key, Location loc, Track track) {
            this.key = key;
            this.loc = loc;
            this.track = track;
        }
    }

    private record PrivateSession(Track track, BukkitTask endTask) {}

    private final CustomDiscPlugin plugin;
    private final Map<UUID, PrivateSession> sessions = new HashMap<>();
    private final Map<UUID, String> pending = new HashMap<>();
    private final Set<UUID> repeat = new HashSet<>();
    private final Map<String, JukeboxSession> jukeboxes = new HashMap<>();
    private BukkitTask scanTask;

    PlaybackManager(CustomDiscPlugin plugin) {
        this.plugin = plugin;
    }

    // ---- private (MP3 player) -------------------------------------------

    Track currentPrivate(Player p) {
        PrivateSession s = sessions.get(p.getUniqueId());
        return s == null ? null : s.track();
    }

    boolean isRepeat(Player p) { return repeat.contains(p.getUniqueId()); }

    boolean toggleRepeat(Player p) {
        if (!repeat.remove(p.getUniqueId())) {
            repeat.add(p.getUniqueId());
            return true;
        }
        return false;
    }

    void playPrivate(Player p, Track t) {
        stopPrivate(p, false);
        if (!plugin.packs().enabled()) {
            p.sendMessage(Msg.err("Audio needs the resource-pack server. Ask an admin to set resource-pack.public-url in config.yml."));
            return;
        }
        UUID id = p.getUniqueId();
        pending.put(id, t.id());
        if (!plugin.packs().hasTrack(p, t)) {
            p.sendMessage(Msg.info("Sending the song to your client - accept the resource pack prompt if one appears."));
        }
        plugin.packs().ensureTrack(p, t, ok -> {
            if (!t.id().equals(pending.get(id))) return; // a newer request replaced this one
            pending.remove(id);
            if (!p.isOnline()) return;
            if (!ok) {
                p.sendMessage(Msg.err("Your client did not load the audio pack, so the song can't play."));
                return;
            }
            startPrivateNow(p, t);
        });
    }

    private void startPrivateNow(Player p, Track t) {
        UUID id = p.getUniqueId();
        Sound sound = Sound.sound(t.soundKey(), Sound.Source.RECORD, (float) plugin.settings().mp3Volume(), 1.0f);
        p.playSound(sound, Sound.Emitter.self());
        BukkitTask end = Bukkit.getScheduler().runTaskLater(plugin, () -> onPrivateEnd(id), (t.durationSeconds() + 1L) * 20L);
        sessions.put(id, new PrivateSession(t, end));
        plugin.hud().show(p, t);
    }

    private void onPrivateEnd(UUID id) {
        PrivateSession s = sessions.remove(id);
        if (s == null) return;
        Player p = Bukkit.getPlayer(id);
        if (p != null && p.isOnline() && repeat.contains(id)) startPrivateNow(p, s.track());
    }

    void stopPrivate(Player p, boolean notify) {
        UUID id = p.getUniqueId();
        pending.remove(id);
        PrivateSession s = sessions.remove(id);
        if (s == null) return;
        s.endTask().cancel();
        p.stopSound(SoundStop.named(s.track().soundKey()));
        plugin.hud().clear(p);
        if (notify) p.sendMessage(Msg.info("Stopped."));
    }

    void onQuit(Player p) {
        UUID id = p.getUniqueId();
        pending.remove(id);
        repeat.remove(id);
        PrivateSession s = sessions.remove(id);
        if (s != null) s.endTask().cancel();
        plugin.hud().clear(p);
    }

    // ---- jukebox ---------------------------------------------------------

    private static String key(Block b) {
        return b.getWorld().getUID() + ":" + b.getX() + "," + b.getY() + "," + b.getZ();
    }

    void startJukebox(Block block, Track t) {
        stopJukebox(block);
        Location loc = block.getLocation().add(0.5, 0.5, 0.5);
        JukeboxSession js = new JukeboxSession(key(block), loc, t);
        js.endTask = Bukkit.getScheduler().runTaskLater(plugin, () -> onJukeboxEnd(js), (t.durationSeconds() + 1L) * 20L);
        jukeboxes.put(js.key, js);
        scan(js);
        if (scanTask == null) scanTask = Bukkit.getScheduler().runTaskTimer(plugin, this::scanAll, 20L, 20L);
    }

    void stopJukebox(Block block) {
        JukeboxSession js = jukeboxes.get(key(block));
        if (js != null) stopSession(js);
    }

    private void stopSession(JukeboxSession js) {
        if (js.endTask != null) js.endTask.cancel();
        jukeboxes.remove(js.key);
        for (UUID id : js.heard) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) {
                p.stopSound(SoundStop.named(js.track.soundKey()));
                plugin.hud().clear(p);
            }
        }
    }

    private void onJukeboxEnd(JukeboxSession js) {
        if (jukeboxes.get(js.key) != js) return;
        if (plugin.settings().jukeboxLoop()) {
            js.heard.clear();
            js.endTask = Bukkit.getScheduler().runTaskLater(plugin, () -> onJukeboxEnd(js), (js.track.durationSeconds() + 1L) * 20L);
            scan(js);
        } else {
            jukeboxes.remove(js.key);
        }
    }

    private void scanAll() {
        for (JukeboxSession js : new ArrayList<>(jukeboxes.values())) {
            World w = js.loc.getWorld();
            if (w == null) {
                stopSession(js);
                continue;
            }
            if (w.isChunkLoaded(js.loc.getBlockX() >> 4, js.loc.getBlockZ() >> 4)) {
                Block b = js.loc.getBlock();
                boolean valid = b.getType() == Material.JUKEBOX && b.getState(false) instanceof Jukebox jb && jb.hasRecord();
                if (!valid) {
                    stopSession(js);
                    continue;
                }
            }
            scan(js);
        }
        if (jukeboxes.isEmpty() && scanTask != null) {
            scanTask.cancel();
            scanTask = null;
        }
    }

    /** Starts the sound for every player in range who hasn't been served yet (also covers walk-ins). */
    private void scan(JukeboxSession js) {
        World w = js.loc.getWorld();
        if (w == null) return;
        final double range = plugin.settings().jukeboxRange();
        final double range2 = range * range;
        for (Player p : w.getPlayers()) {
            if (js.heard.contains(p.getUniqueId())) continue;
            if (p.getLocation().distanceSquared(js.loc) > range2) continue;
            js.heard.add(p.getUniqueId());
            if (!plugin.packs().enabled()) continue;
            plugin.packs().ensureTrack(p, js.track, ok -> {
                if (!p.isOnline() || jukeboxes.get(js.key) != js) return;
                if (!ok) {
                    p.sendMessage(Msg.err("A jukebox is playing nearby, but your client didn't load its audio pack."));
                    return;
                }
                // Minecraft sound range is 16 blocks x volume, so volume encodes the audible radius.
                float volume = (float) (range / 16.0);
                p.playSound(Sound.sound(js.track.soundKey(), Sound.Source.RECORD, volume, 1.0f),
                        js.loc.getX(), js.loc.getY(), js.loc.getZ());
                plugin.hud().show(p, js.track);
            });
        }
    }

    void shutdown() {
        for (JukeboxSession js : new ArrayList<>(jukeboxes.values())) stopSession(js);
        for (PrivateSession s : sessions.values()) s.endTask().cancel();
        sessions.clear();
        pending.clear();
        if (scanTask != null) scanTask.cancel();
        scanTask = null;
    }
}
