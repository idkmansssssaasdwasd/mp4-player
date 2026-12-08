package dev.customdisc;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/** The iPod-style chest GUI: paste link, play, stop, repeat. */
final class Mp3Gui implements Listener {
    private static final int PASTE = 10;
    private static final int PLAY = 12;
    private static final int INFO = 13;
    private static final int STOP = 14;
    private static final int REPEAT = 16;

    private static final class Holder implements InventoryHolder {
        final UUID mp3Id;
        Inventory inventory;

        Holder(UUID mp3Id) { this.mp3Id = mp3Id; }

        @Override public Inventory getInventory() { return inventory; }
    }

    private final CustomDiscPlugin plugin;

    Mp3Gui(CustomDiscPlugin plugin) {
        this.plugin = plugin;
    }

    void open(Player p, UUID mp3Id) {
        Holder holder = new Holder(mp3Id);
        Inventory inv = Bukkit.createInventory(holder, 27, Component.text("MP3 Player", NamedTextColor.DARK_AQUA));
        holder.inventory = inv;
        render(p, inv, mp3Id);
        p.openInventory(inv);
    }

    private Track loaded(Player p, UUID mp3Id) {
        int slot = plugin.items().findMp3(p, mp3Id);
        if (slot < 0) return null;
        String trackId = plugin.items().mp3TrackId(p.getInventory().getItem(slot));
        return trackId == null ? null : plugin.store().get(trackId).orElse(null);
    }

    private void render(Player p, Inventory inv, UUID mp3Id) {
        ItemStack filler = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta fm = filler.getItemMeta();
        fm.setHideTooltip(true);
        filler.setItemMeta(fm);
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, filler);

        Track loaded = loaded(p, mp3Id);
        Track playing = plugin.playback().currentPrivate(p);

        inv.setItem(PASTE, icon(Material.WRITABLE_BOOK, "Paste YouTube link", NamedTextColor.AQUA,
                List.of("Click, then paste a link in chat")));
        inv.setItem(PLAY, icon(Material.LIME_DYE, "Play", NamedTextColor.GREEN,
                List.of(loaded == null ? "Nothing loaded yet" : loaded.title())));
        inv.setItem(STOP, icon(Material.RED_DYE, "Stop", NamedTextColor.RED, List.of("Stops your private music")));
        inv.setItem(REPEAT, icon(Material.REPEATER, "Repeat: " + (plugin.playback().isRepeat(p) ? "ON" : "OFF"),
                NamedTextColor.YELLOW, List.of("Click to toggle")));

        List<String> info = new ArrayList<>();
        Track shown = playing != null ? playing : loaded;
        if (shown == null) {
            info.add("No song loaded");
        } else {
            info.add(shown.title());
            info.add(shown.uploader() + " · " + shown.durationText());
        }
        inv.setItem(INFO, icon(Material.NOTE_BLOCK, playing != null ? "Now playing" : "Idle", NamedTextColor.LIGHT_PURPLE, info));
    }

    private static ItemStack icon(Material m, String name, NamedTextColor color, List<String> lore) {
        ItemStack item = new ItemStack(m);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Msg.plain(name, color));
        List<Component> lines = new ArrayList<>();
        for (String l : lore) lines.add(Msg.plain(l, NamedTextColor.GRAY));
        meta.lore(lines);
        item.setItemMeta(meta);
        return item;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Holder holder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;
        switch (e.getRawSlot()) {
            case PASTE -> {
                p.closeInventory();
                plugin.chatInput().await(p, holder.mp3Id);
            }
            case PLAY -> {
                Track t = loaded(p, holder.mp3Id);
                if (t == null) {
                    p.sendMessage(Msg.err("Nothing loaded yet - paste a YouTube link first."));
                    return;
                }
                p.closeInventory();
                plugin.playback().playPrivate(p, t);
            }
            case STOP -> {
                plugin.playback().stopPrivate(p, true);
                render(p, holder.inventory, holder.mp3Id);
            }
            case REPEAT -> {
                plugin.playback().toggleRepeat(p);
                render(p, holder.inventory, holder.mp3Id);
            }
            default -> { }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }
}
