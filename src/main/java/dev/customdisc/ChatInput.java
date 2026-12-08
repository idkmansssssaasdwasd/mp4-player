package dev.customdisc;

import io.papermc.paper.event.player.AsyncChatEvent;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;

/** Captures the player's next chat message as a pasted YouTube link. */
final class ChatInput implements Listener {
    private record Await(UUID mp3Id, long expiresAt) {}

    private final CustomDiscPlugin plugin;
    private final Map<UUID, Await> awaiting = new ConcurrentHashMap<>();

    ChatInput(CustomDiscPlugin plugin) {
        this.plugin = plugin;
    }

    void await(Player p, UUID mp3Id) {
        awaiting.put(p.getUniqueId(), new Await(mp3Id, System.currentTimeMillis() + 60_000L));
        p.sendMessage(Msg.info("Paste a YouTube link in chat now (or type 'cancel'). You have 60 seconds."));
    }

    void cancel(UUID id) { awaiting.remove(id); }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        Await a = awaiting.remove(e.getPlayer().getUniqueId());
        if (a == null || System.currentTimeMillis() > a.expiresAt()) return;
        e.setCancelled(true);
        String text = PlainTextComponentSerializer.plainText().serialize(e.message()).trim();
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> handle(p, a.mp3Id(), text));
    }

    private void handle(Player p, UUID mp3Id, String text) {
        if (!p.isOnline()) return;
        if (text.equalsIgnoreCase("cancel")) {
            p.sendMessage(Msg.info("Cancelled."));
            return;
        }
        if (!p.hasPermission("customdisc.mp3.download")) {
            p.sendMessage(Msg.err("You don't have permission to load songs."));
            return;
        }
        Optional<String> video = YouTubeUrl.parseVideoId(text);
        if (video.isEmpty()) {
            p.sendMessage(Msg.err("That doesn't look like a YouTube link (youtube.com or youtu.be)."));
            return;
        }
        if (plugin.items().findMp3(p, mp3Id) < 0) {
            p.sendMessage(Msg.err("Couldn't find your MP3 player - keep it in your inventory."));
            return;
        }
        plugin.requestTrack(p, video.get(), (pl, track) -> {
            int slot = plugin.items().findMp3(pl, mp3Id);
            if (slot >= 0) {
                ItemStack item = pl.getInventory().getItem(slot);
                plugin.items().setMp3Track(item, track);
                pl.getInventory().setItem(slot, item);
            }
            pl.sendMessage(Msg.ok("Loaded: " + track.title()));
            plugin.playback().playPrivate(pl, track);
        });
    }
}
