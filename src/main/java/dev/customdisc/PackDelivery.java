package dev.customdisc;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;

/** Sends the base pack and per-track packs, and tells callers when a client has loaded them. */
final class PackDelivery implements Listener {
    static final UUID BASE_ID = UUID.nameUUIDFromBytes("customdisc:base".getBytes(StandardCharsets.UTF_8));

    private final CustomDiscPlugin plugin;
    private final Map<UUID, Set<UUID>> loaded = new ConcurrentHashMap<>();
    private final Map<UUID, Map<UUID, List<Consumer<Boolean>>>> waiting = new HashMap<>(); // main thread only
    private volatile String baseSha1;

    PackDelivery(CustomDiscPlugin plugin) {
        this.plugin = plugin;
    }

    void setBaseSha1(String sha1) { this.baseSha1 = sha1; }

    boolean enabled() { return baseSha1 != null; }

    static UUID packId(String trackId) {
        return UUID.nameUUIDFromBytes(("customdisc:track:" + trackId).getBytes(StandardCharsets.UTF_8));
    }

    void sendBase(Player p) {
        if (!enabled()) return;
        Settings s = plugin.settings();
        p.addResourcePack(BASE_ID, s.packPublicUrl() + "/base.zip?h=" + baseSha1,
                HexFormat.of().parseHex(baseSha1), s.packPrompt(), s.forceBasePack());
    }

    boolean hasTrack(Player p, Track t) {
        return loaded.getOrDefault(p.getUniqueId(), Set.of()).contains(packId(t.id()));
    }

    /** Calls back with true once the player's client has the track's sound loaded, false on failure. */
    void ensureTrack(Player p, Track t, Consumer<Boolean> callback) {
        if (!enabled()) {
            callback.accept(false);
            return;
        }
        if (hasTrack(p, t)) {
            callback.accept(true);
            return;
        }
        UUID player = p.getUniqueId();
        UUID pack = packId(t.id());
        Map<UUID, List<Consumer<Boolean>>> mine = waiting.computeIfAbsent(player, k -> new HashMap<>());
        List<Consumer<Boolean>> list = mine.get(pack);
        if (list != null) {
            list.add(callback);
            return;
        }
        list = new ArrayList<>();
        list.add(callback);
        mine.put(pack, list);
        String url = plugin.settings().packPublicUrl() + "/t/" + t.id() + ".zip?h=" + t.packSha1();
        p.addResourcePack(pack, url, HexFormat.of().parseHex(t.packSha1()), "CustomDisc audio: " + t.title(), false);
        Bukkit.getScheduler().runTaskLater(plugin, () -> complete(player, pack, false), 20L * 60);
    }

    private void complete(UUID player, UUID pack, boolean ok) {
        Map<UUID, List<Consumer<Boolean>>> mine = waiting.get(player);
        if (mine == null) return;
        List<Consumer<Boolean>> list = mine.remove(pack);
        if (mine.isEmpty()) waiting.remove(player);
        if (list != null) for (Consumer<Boolean> c : list) c.accept(ok);
    }

    @EventHandler
    public void onStatus(PlayerResourcePackStatusEvent e) {
        UUID player = e.getPlayer().getUniqueId();
        UUID id = e.getID();
        switch (e.getStatus()) {
            case SUCCESSFULLY_LOADED -> {
                loaded.computeIfAbsent(player, k -> ConcurrentHashMap.newKeySet()).add(id);
                complete(player, id, true);
            }
            case DECLINED, FAILED_DOWNLOAD, FAILED_RELOAD, INVALID_URL -> complete(player, id, false);
            default -> { }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        loaded.remove(e.getPlayer().getUniqueId());
        waiting.remove(e.getPlayer().getUniqueId());
    }
}
