package dev.customdisc;

import java.util.Locale;
import org.bukkit.Bukkit;
import org.bukkit.Keyed;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import java.util.UUID;

final class GeneralListener implements Listener {
    private final CustomDiscPlugin plugin;

    GeneralListener(CustomDiscPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        p.discoverRecipes(plugin.items().recipeKeys());
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) plugin.packs().sendBase(p);
        }, 40L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        plugin.playback().onQuit(e.getPlayer());
        plugin.chatInput().cancel(e.getPlayer().getUniqueId());
    }

    /** Right-click with the MP3 player in the main hand opens the GUI. */
    @EventHandler
    public void onUse(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        ItemStack item = p.getInventory().getItemInMainHand();
        if (!plugin.items().isMp3(item)) return;
        Block clicked = e.getClickedBlock();
        if (clicked != null && clicked.getType().isInteractable() && !p.isSneaking()) return;
        e.setCancelled(true);
        if (!p.hasPermission("customdisc.mp3")) {
            p.sendMessage(Msg.err("You don't have permission to use the MP3 player."));
            return;
        }
        UUID id = plugin.items().ensureMp3Id(item);
        p.getInventory().setItemInMainHand(item);
        plugin.gui().open(p, id);
    }

    /** Custom items use vanilla base materials; stop them being consumed by unrelated recipes. */
    @EventHandler
    public void onPrepareCraft(PrepareItemCraftEvent e) {
        Recipe r = e.getRecipe();
        if (r instanceof Keyed k && k.getKey().getNamespace().equals(plugin.getName().toLowerCase(Locale.ROOT))) return;
        for (ItemStack s : e.getInventory().getMatrix()) {
            if (plugin.items().isCustom(s)) {
                e.getInventory().setResult(null);
                return;
            }
        }
    }
}
