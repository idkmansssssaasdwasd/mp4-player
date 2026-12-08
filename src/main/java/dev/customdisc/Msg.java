package dev.customdisc;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;

final class Msg {
    private static final Component PREFIX = Component.text("[CustomDisc] ", NamedTextColor.LIGHT_PURPLE);

    private Msg() {}

    static Component info(String text) { return PREFIX.append(Component.text(text, NamedTextColor.GRAY)); }

    static Component ok(String text) { return PREFIX.append(Component.text(text, NamedTextColor.GREEN)); }

    static Component err(String text) { return PREFIX.append(Component.text(text, NamedTextColor.RED)); }

    static Component plain(String text, TextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }
}
