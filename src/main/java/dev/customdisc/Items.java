package dev.customdisc;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

/** Creates and recognises the plugin's custom items and registers their recipes. */
final class Items {
    private final CustomDiscPlugin plugin;
    private final NamespacedKey typeKey;
    private final NamespacedKey mp3IdKey;
    private final NamespacedKey mp3TrackKey;
    private final NamespacedKey discTrackKey;
    private final NamespacedKey discVideoKey;
    private final NamespacedKey jukeboxKey;
    private final NamespacedKey mp3Recipe;
    private final NamespacedKey blankRecipe;

    Items(CustomDiscPlugin plugin) {
        this.plugin = plugin;
        typeKey = new NamespacedKey(plugin, "type");
        mp3IdKey = new NamespacedKey(plugin, "mp3_id");
        mp3TrackKey = new NamespacedKey(plugin, "mp3_track");
        discTrackKey = new NamespacedKey(plugin, "disc_track");
        discVideoKey = new NamespacedKey(plugin, "disc_video");
        jukeboxKey = new NamespacedKey(plugin, "jukebox_track");
        mp3Recipe = new NamespacedKey(plugin, "mp3_player");
        blankRecipe = new NamespacedKey(plugin, "blank_disc");
    }

    NamespacedKey jukeboxKey() { return jukeboxKey; }

    List<NamespacedKey> recipeKeys() { return List.of(mp3Recipe, blankRecipe); }

    // ---- recipes ---------------------------------------------------------

    void registerRecipes() {
        ShapedRecipe mp3 = new ShapedRecipe(mp3Recipe, createMp3Player());
        mp3.shape("IGI", "INI", "IRI");
        mp3.setIngredient('I', Material.IRON_INGOT);
        mp3.setIngredient('G', Material.GLASS_PANE);
        mp3.setIngredient('N', Material.NOTE_BLOCK);
        mp3.setIngredient('R', Material.REDSTONE);
        Bukkit.removeRecipe(mp3Recipe);
        Bukkit.addRecipe(mp3);

        ItemStack blankResult = createBlankDisc();
        blankResult.setAmount(2);
        ShapedRecipe blank = new ShapedRecipe(blankRecipe, blankResult);
        blank.shape(" I ", "ICI", " I ");
        blank.setIngredient('I', Material.IRON_INGOT);
        blank.setIngredient('C', Material.COAL);
        Bukkit.removeRecipe(blankRecipe);
        Bukkit.addRecipe(blank);
    }

    void unregisterRecipes() {
        Bukkit.removeRecipe(mp3Recipe);
        Bukkit.removeRecipe(blankRecipe);
    }

    // ---- creation --------------------------------------------------------

    private ItemStack base(Material material, String model, Component name, String type, List<Component> lore,
                           boolean unstackable) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.itemName(name);
        meta.lore(lore);
        meta.setItemModel(Objects.requireNonNull(NamespacedKey.fromString("customdisc:" + model)));
        if (unstackable) meta.setMaxStackSize(1);
        meta.getPersistentDataContainer().set(typeKey, PersistentDataType.STRING, type);
        item.setItemMeta(meta);
        return item;
    }

    ItemStack createMp3Player() {
        return base(Material.AMETHYST_SHARD, "mp3_player", Component.text("MP3 Player", NamedTextColor.AQUA), "mp3",
                List.of(Msg.plain("Hold it and right-click to open", NamedTextColor.GRAY)), true);
    }

    ItemStack createBlankDisc() {
        return base(Material.DISC_FRAGMENT_5, "blank_disc", Component.text("Blank Disc", NamedTextColor.GRAY), "blank",
                List.of(Msg.plain("Used to record a YouTube song", NamedTextColor.DARK_GRAY)), false);
    }

    ItemStack createDisc(Track t) {
        ItemStack item = base(Material.DISC_FRAGMENT_5, "custom_disc", Component.text(t.title(), NamedTextColor.LIGHT_PURPLE),
                "disc", List.of(
                        Msg.plain(t.uploader(), NamedTextColor.GRAY),
                        Msg.plain("Length " + t.durationText(), NamedTextColor.DARK_GRAY),
                        Msg.plain("Right-click a jukebox to play", NamedTextColor.DARK_GRAY)), true);
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(discTrackKey, PersistentDataType.STRING, t.id());
        meta.getPersistentDataContainer().set(discVideoKey, PersistentDataType.STRING, t.videoId());
        item.setItemMeta(meta);
        return item;
    }

    // ---- recognition -----------------------------------------------------

    private String type(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(typeKey, PersistentDataType.STRING);
    }

    boolean isMp3(ItemStack item) { return "mp3".equals(type(item)); }

    boolean isBlank(ItemStack item) { return "blank".equals(type(item)); }

    boolean isDisc(ItemStack item) { return "disc".equals(type(item)); }

    boolean isCustom(ItemStack item) { return type(item) != null; }

    String discTrackId(ItemStack item) {
        if (!isDisc(item)) return null;
        return item.getItemMeta().getPersistentDataContainer().get(discTrackKey, PersistentDataType.STRING);
    }

    String discVideoId(ItemStack item) {
        if (!isDisc(item)) return null;
        return item.getItemMeta().getPersistentDataContainer().get(discVideoKey, PersistentDataType.STRING);
    }

    // ---- MP3 player state -----------------------------------------------

    UUID mp3Id(ItemStack item) {
        if (!isMp3(item)) return null;
        String raw = item.getItemMeta().getPersistentDataContainer().get(mp3IdKey, PersistentDataType.STRING);
        try {
            return raw == null ? null : UUID.fromString(raw);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** Gives the item a unique id if it has none yet and returns it. */
    UUID ensureMp3Id(ItemStack item) {
        UUID id = mp3Id(item);
        if (id != null) return id;
        id = UUID.randomUUID();
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(mp3IdKey, PersistentDataType.STRING, id.toString());
        item.setItemMeta(meta);
        return id;
    }

    String mp3TrackId(ItemStack item) {
        if (!isMp3(item)) return null;
        return item.getItemMeta().getPersistentDataContainer().get(mp3TrackKey, PersistentDataType.STRING);
    }

    void setMp3Track(ItemStack item, Track t) {
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(mp3TrackKey, PersistentDataType.STRING, t.id());
        meta.lore(List.of(
                Msg.plain("Hold it and right-click to open", NamedTextColor.GRAY),
                Msg.plain("Loaded: " + t.title(), NamedTextColor.AQUA),
                Msg.plain(t.uploader() + " · " + t.durationText(), NamedTextColor.DARK_GRAY)));
        item.setItemMeta(meta);
    }

    /** Inventory slot holding the MP3 player with this id, or -1. */
    int findMp3(Player p, UUID mp3Id) {
        PlayerInventory inv = p.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            if (mp3Id.equals(mp3Id(inv.getItem(i)))) return i;
        }
        return -1;
    }

    boolean consumeBlank(Player p) {
        PlayerInventory inv = p.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            if (isBlank(it)) {
                if (it.getAmount() <= 1) {
                    inv.setItem(i, null);
                } else {
                    ItemStack rest = it.clone();
                    rest.setAmount(it.getAmount() - 1);
                    inv.setItem(i, rest);
                }
                return true;
            }
        }
        return false;
    }
}
