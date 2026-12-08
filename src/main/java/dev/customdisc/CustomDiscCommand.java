package dev.customdisc;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

final class CustomDiscCommand implements TabExecutor {
    private final CustomDiscPlugin plugin;

    CustomDiscCommand(CustomDiscPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        if (a.length == 0) {
            help(s);
            return true;
        }
        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "create" -> create(s, a);
            case "give" -> give(s, a);
            case "list" -> list(s);
            case "status" -> status(s);
            case "clearcache" -> clearCache(s);
            case "reload" -> reload(s);
            default -> help(s);
        }
        return true;
    }

    private void help(CommandSender s) {
        s.sendMessage(Msg.info("/customdisc create <youtube-link>  - make a custom disc"));
        s.sendMessage(Msg.info("/customdisc give <mp3|blank> [player]"));
        s.sendMessage(Msg.info("/customdisc list | status | clearcache | reload"));
    }

    private boolean deny(CommandSender s, String perm) {
        if (s.hasPermission(perm)) return false;
        s.sendMessage(Msg.err("You don't have permission for that."));
        return true;
    }

    private void create(CommandSender s, String[] a) {
        if (!(s instanceof Player p)) {
            s.sendMessage(Msg.err("Only players can create discs."));
            return;
        }
        if (deny(s, "customdisc.create")) return;
        if (a.length < 2) {
            s.sendMessage(Msg.err("Usage: /customdisc create <youtube-link>"));
            return;
        }
        Optional<String> video = YouTubeUrl.parseVideoId(a[1]);
        if (video.isEmpty()) {
            s.sendMessage(Msg.err("That doesn't look like a YouTube link (youtube.com or youtu.be)."));
            return;
        }
        boolean needBlank = plugin.settings().requireBlankDisc() && !p.hasPermission("customdisc.bypass");
        if (needBlank && !plugin.items().isBlank(p.getInventory().getItemInMainHand())) {
            s.sendMessage(Msg.err("Hold a Blank Disc in your main hand first."));
            return;
        }
        plugin.requestTrack(p, video.get(), (pl, track) -> {
            if (needBlank && !plugin.items().consumeBlank(pl)) {
                pl.sendMessage(Msg.err("You no longer have a Blank Disc, so no disc was made."));
                return;
            }
            Map<Integer, ItemStack> leftover = pl.getInventory().addItem(plugin.items().createDisc(track));
            leftover.values().forEach(i -> pl.getWorld().dropItemNaturally(pl.getLocation(), i));
            pl.sendMessage(Msg.ok("Created disc: " + track.title() + " (" + track.durationText() + ")"));
        });
    }

    private void give(CommandSender s, String[] a) {
        if (deny(s, "customdisc.give")) return;
        if (a.length < 2) {
            s.sendMessage(Msg.err("Usage: /customdisc give <mp3|blank> [player]"));
            return;
        }
        Player target;
        if (a.length >= 3) {
            target = Bukkit.getPlayerExact(a[2]);
        } else {
            target = s instanceof Player p ? p : null;
        }
        if (target == null) {
            s.sendMessage(Msg.err("Player not found."));
            return;
        }
        ItemStack item;
        switch (a[1].toLowerCase(Locale.ROOT)) {
            case "mp3" -> item = plugin.items().createMp3Player();
            case "blank" -> item = plugin.items().createBlankDisc();
            default -> {
                s.sendMessage(Msg.err("Choose mp3 or blank."));
                return;
            }
        }
        Player t = target;
        t.getInventory().addItem(item).values().forEach(i -> t.getWorld().dropItemNaturally(t.getLocation(), i));
        s.sendMessage(Msg.ok("Gave " + a[1].toLowerCase(Locale.ROOT) + " to " + t.getName() + "."));
    }

    private void list(CommandSender s) {
        if (deny(s, "customdisc.admin")) return;
        List<Track> tracks = new ArrayList<>(plugin.store().all());
        tracks.sort(Comparator.comparingLong(Track::createdAt).reversed());
        s.sendMessage(Msg.info(tracks.size() + " cached track(s)" + (tracks.size() > 25 ? " (showing newest 25)" : "") + ":"));
        for (Track t : tracks.stream().limit(25).toList()) {
            s.sendMessage(Msg.info(" - " + t.title() + " [" + t.durationText() + "] " + t.id()));
        }
    }

    private void status(CommandSender s) {
        if (deny(s, "customdisc.admin")) return;
        s.sendMessage(Msg.info("Checking tools..."));
        plugin.audio().describeToolsAsync().thenAccept(lines -> plugin.sync(() -> {
            for (String l : lines) s.sendMessage(Msg.info(l));
        }));
    }

    private void clearCache(CommandSender s) {
        if (deny(s, "customdisc.admin")) return;
        try {
            plugin.store().clear();
            s.sendMessage(Msg.ok("Cache cleared. Existing discs will re-download when used."));
        } catch (Exception e) {
            s.sendMessage(Msg.err("Could not clear the cache: " + e.getMessage()));
        }
    }

    private void reload(CommandSender s) {
        if (deny(s, "customdisc.admin")) return;
        plugin.reloadAll();
        s.sendMessage(Msg.ok("Configuration reloaded."));
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String alias, String[] a) {
        List<String> out = new ArrayList<>();
        if (a.length == 1) {
            for (String o : List.of("create", "give", "list", "status", "clearcache", "reload")) {
                if (o.startsWith(a[0].toLowerCase(Locale.ROOT))) out.add(o);
            }
        } else if (a.length == 2 && a[0].equalsIgnoreCase("give")) {
            for (String o : List.of("mp3", "blank")) if (o.startsWith(a[1].toLowerCase(Locale.ROOT))) out.add(o);
        } else if (a.length == 3 && a[0].equalsIgnoreCase("give")) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(a[2].toLowerCase(Locale.ROOT))) out.add(p.getName());
            }
        }
        return out;
    }
}
