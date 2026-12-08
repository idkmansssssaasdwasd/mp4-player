package dev.customdisc;

import net.kyori.adventure.key.Key;

record Track(String id, String videoId, String title, String uploader, int durationSeconds, String packSha1, long createdAt) {
    Key soundKey() {
        return Key.key("customdisc", "track." + id);
    }

    String durationText() {
        return String.format("%d:%02d", durationSeconds / 60, durationSeconds % 60);
    }
}
