package dev.customdisc;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

/** Now-playing action-bar HUD: colours ramp in, hold, then ramp out before the bar is cleared. */
final class Hud {
    private static final int FADE_IN = 10;   // ticks
    private static final int FADE_OUT = 20;  // ticks
    private static final int DARK = 0x2E2E38;

    private final CustomDiscPlugin plugin;
    private final Map<UUID, BukkitTask> tasks = new HashMap<>();

    Hud(CustomDiscPlugin plugin) {
        this.plugin = plugin;
    }

    void show(Player p, Track t) {
        if (!plugin.settings().hudEnabled()) return;
        cancel(p.getUniqueId());
        final UUID id = p.getUniqueId();
        final int hold = plugin.settings().hudSeconds() * 20;
        BukkitTask task = new BukkitRunnable() {
            int tick = 0;

            @Override
            public void run() {
                Player pl = Bukkit.getPlayer(id);
                if (pl == null || !pl.isOnline()) {
                    finish();
                    return;
                }
                if (tick >= FADE_IN + hold + FADE_OUT) {
                    pl.sendActionBar(Component.empty());
                    finish();
                    return;
                }
                double f;
                if (tick < FADE_IN) f = (tick + 2) / (double) FADE_IN;
                else if (tick < FADE_IN + hold) f = 1.0;
                else f = 1.0 - (tick - FADE_IN - hold + 2) / (double) FADE_OUT;
                f = Math.max(0.0, Math.min(1.0, f));
                boolean holding = tick >= FADE_IN && tick < FADE_IN + hold;
                if (!holding || tick == FADE_IN || tick % 20 == 0) pl.sendActionBar(render(t, f));
                tick += 2;
            }

            private void finish() {
                cancel();
                tasks.remove(id);
            }
        }.runTaskTimer(plugin, 0L, 2L);
        tasks.put(id, task);
    }

    void clear(Player p) {
        if (cancel(p.getUniqueId())) p.sendActionBar(Component.empty());
    }

    void shutdown() {
        tasks.values().forEach(BukkitTask::cancel);
        tasks.clear();
    }

    private boolean cancel(UUID id) {
        BukkitTask old = tasks.remove(id);
        if (old == null) return false;
        old.cancel();
        return true;
    }

    private static Component render(Track t, double f) {
        TextColor note = TextColor.color(mix(DARK, 0xFF8AD8, f));
        TextColor title = TextColor.color(mix(DARK, 0xFFE08A, f));
        TextColor sub = TextColor.color(mix(DARK, 0xA8A8B8, f));
        return Component.text("♪ ", note)
                .append(Component.text(t.title(), title, TextDecoration.BOLD))
                .append(Component.text("  " + t.uploader() + " · " + t.durationText(), sub));
    }

    private static int mix(int from, int to, double f) {
        int r = (int) Math.round(((from >> 16) & 0xFF) + (((to >> 16) & 0xFF) - ((from >> 16) & 0xFF)) * f);
        int g = (int) Math.round(((from >> 8) & 0xFF) + (((to >> 8) & 0xFF) - ((from >> 8) & 0xFF)) * f);
        int b = (int) Math.round((from & 0xFF) + ((to & 0xFF) - (from & 0xFF)) * f);
        return (r << 16) | (g << 8) | b;
    }
}
