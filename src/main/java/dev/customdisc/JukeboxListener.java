package dev.customdisc;

import java.util.Optional;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Jukebox;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/**
 * Custom discs are stored in a real jukebox block (so players see/eject/break it normally) but the audio is
 * played by the plugin through the resource-pack sound, because vanilla jukeboxes can only play registered songs.
 */
final class JukeboxListener implements Listener {
    private final CustomDiscPlugin plugin;

    JukeboxListener(CustomDiscPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getHand() != EquipmentSlot.HAND) return;
        Block block = e.getClickedBlock();
        if (block == null || block.getType() != Material.JUKEBOX) return;

        Player p = e.getPlayer();
        ItemStack hand = p.getInventory().getItemInMainHand();
        Jukebox state = (Jukebox) block.getState();
        PersistentDataContainer pdc = state.getPersistentDataContainer();
        boolean ours = pdc.has(plugin.items().jukeboxKey(), PersistentDataType.STRING);

        if (ours) {
            // Let vanilla pop the stored disc out; we only stop the audio and clear our marker.
            if (p.isSneaking() && !hand.getType().isAir()) return;
            plugin.playback().stopJukebox(block);
            pdc.remove(plugin.items().jukeboxKey());
            state.update(true);
            return;
        }

        String trackId = plugin.items().discTrackId(hand);
        if (trackId == null) return;
        e.setCancelled(true);
        if (state.hasRecord()) return;
        if (!p.hasPermission("customdisc.mp3")) {
            p.sendMessage(Msg.err("You can't use custom discs."));
            return;
        }

        Optional<Track> cached = plugin.store().get(trackId).filter(t -> plugin.store().isComplete(t.id()));
        if (cached.isPresent()) {
            insert(p, block, cached.get());
            return;
        }
        String videoId = plugin.items().discVideoId(hand);
        if (videoId == null) {
            p.sendMessage(Msg.err("This disc's audio is missing from the cache and it has no source link."));
            return;
        }
        p.sendMessage(Msg.info("This disc's audio isn't cached - downloading it again..."));
        plugin.audio().fetch(videoId, msg -> { }).whenComplete((track, ex) -> plugin.sync(() -> {
            if (ex != null) {
                p.sendMessage(Msg.err(AudioService.messageOf(ex)));
                return;
            }
            insert(p, block, track);
        }));
    }

    private void insert(Player p, Block block, Track t) {
        if (!p.isOnline() || block.getType() != Material.JUKEBOX) return;
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (!t.id().equals(plugin.items().discTrackId(hand))) return; // player switched items meanwhile
        Jukebox state = (Jukebox) block.getState();
        if (state.hasRecord()) return;

        ItemStack disc = hand.clone();
        disc.setAmount(1);
        state.setRecord(disc);
        state.getPersistentDataContainer().set(plugin.items().jukeboxKey(), PersistentDataType.STRING, t.id());
        state.update(true);

        if (p.getGameMode() != GameMode.CREATIVE) {
            if (hand.getAmount() <= 1) {
                p.getInventory().setItemInMainHand(null);
            } else {
                ItemStack rest = hand.clone();
                rest.setAmount(hand.getAmount() - 1);
                p.getInventory().setItemInMainHand(rest);
            }
        }
        plugin.playback().startJukebox(block, t);
        if (!plugin.packs().enabled()) {
            p.sendMessage(Msg.err("Jukebox audio is disabled: resource-pack.public-url is not configured."));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (e.getBlock().getType() == Material.JUKEBOX) plugin.playback().stopJukebox(e.getBlock());
    }
}
