package dev.customdisc;

import java.util.List;
import org.bukkit.configuration.file.FileConfiguration;

record Settings(
        String ytDlpPath, String ffmpegPath, List<String> ytDlpExtraArgs,
        int maxDurationSeconds, int maxFileSizeMb, int oggQuality,
        int maxConcurrentDownloads, int downloadTimeoutSeconds, int downloadCooldownSeconds,
        boolean packEnabled, String packBindAddress, int packPort, String packPublicUrl,
        boolean forceBasePack, String packPrompt, int packFormat,
        double jukeboxRange, boolean jukeboxLoop, boolean requireBlankDisc,
        double mp3Volume, boolean hudEnabled, int hudSeconds) {

    static Settings from(FileConfiguration c) {
        String url = c.getString("resource-pack.public-url", "").trim();
        while (url.endsWith("/")) url = url.substring(0, url.length() - 1);
        return new Settings(
                c.getString("tools.yt-dlp", "yt-dlp"),
                c.getString("tools.ffmpeg", "ffmpeg"),
                List.copyOf(c.getStringList("tools.yt-dlp-extra-args")),
                Math.max(10, c.getInt("audio.max-duration-seconds", 900)),
                Math.max(1, c.getInt("audio.max-file-size-mb", 100)),
                clamp(c.getInt("audio.ogg-quality", 3), 0, 10),
                clamp(c.getInt("audio.max-concurrent-downloads", 2), 1, 8),
                Math.max(30, c.getInt("audio.download-timeout-seconds", 300)),
                Math.max(0, c.getInt("audio.download-cooldown-seconds", 30)),
                c.getBoolean("resource-pack.enabled", true),
                c.getString("resource-pack.bind-address", "0.0.0.0"),
                clamp(c.getInt("resource-pack.port", 8765), 1, 65535),
                url,
                c.getBoolean("resource-pack.force-base-pack", false),
                c.getString("resource-pack.prompt", "CustomDisc textures and music"),
                c.getInt("resource-pack.pack-format", PackBuilder.DEFAULT_PACK_FORMAT),
                Math.max(8, Math.min(128, c.getDouble("jukebox.range", 48))),
                c.getBoolean("jukebox.loop", false),
                c.getBoolean("jukebox.require-blank-disc", false),
                Math.max(0.1, Math.min(1.0, c.getDouble("mp3.volume", 1.0))),
                c.getBoolean("hud.enabled", true),
                clamp(c.getInt("hud.seconds", 6), 2, 60));
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
