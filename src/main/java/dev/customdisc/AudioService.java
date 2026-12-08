package dev.customdisc;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.stream.Stream;

/** Asynchronous yt-dlp + FFmpeg pipeline with de-duplication of in-flight jobs. */
final class AudioService {
    private final CustomDiscPlugin plugin;
    private final ProcessRunner runner = new ProcessRunner();
    private final ExecutorService pool;
    private final Map<String, CompletableFuture<Track>> inFlight = new ConcurrentHashMap<>();

    AudioService(CustomDiscPlugin plugin) {
        this.plugin = plugin;
        this.pool = Executors.newFixedThreadPool(plugin.settings().maxConcurrentDownloads(), r -> {
            Thread t = new Thread(r, "CustomDisc-audio");
            t.setDaemon(true);
            return t;
        });
    }

    void shutdown() {
        pool.shutdownNow();
        runner.killAll();
    }

    /** Returns a cached track immediately, or downloads/converts it off the main thread. */
    CompletableFuture<Track> fetch(String videoId, Consumer<String> progress) {
        String id = TrackStore.idFor(videoId);
        TrackStore store = plugin.store();
        if (store.isComplete(id)) return CompletableFuture.completedFuture(store.get(id).orElseThrow());

        CompletableFuture<Track> mine = new CompletableFuture<>();
        CompletableFuture<Track> existing = inFlight.putIfAbsent(id, mine);
        if (existing != null) return existing;
        try {
            pool.execute(() -> {
                try {
                    mine.complete(process(videoId, id, progress));
                } catch (AudioException e) {
                    mine.completeExceptionally(e);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    mine.completeExceptionally(new AudioException("The server is shutting down."));
                } catch (Throwable t) {
                    plugin.getLogger().log(Level.WARNING, "Unexpected audio pipeline error", t);
                    mine.completeExceptionally(new AudioException("Unexpected error: " + t.getMessage(), t));
                } finally {
                    inFlight.remove(id);
                }
            });
        } catch (RuntimeException e) {
            inFlight.remove(id);
            mine.completeExceptionally(new AudioException("The audio service is not available."));
        }
        return mine;
    }

    static String messageOf(Throwable ex) {
        Throwable t = ex;
        while (t instanceof CompletionException && t.getCause() != null) t = t.getCause();
        return t instanceof AudioException ? t.getMessage() : "Unexpected error: " + t;
    }

    private Track process(String videoId, String id, Consumer<String> progress)
            throws AudioException, IOException, InterruptedException {
        Settings s = plugin.settings();
        TrackStore store = plugin.store();
        String url = YouTubeUrl.canonical(videoId);

        progress.accept("Fetching video info...");
        List<String> info = new ArrayList<>(List.of(s.ytDlpPath(), "--no-playlist", "--no-warnings",
                "--skip-download", "--dump-single-json"));
        info.addAll(s.ytDlpExtraArgs());
        info.add("--");
        info.add(url);
        ProcessRunner.Result r = exec(info, null, 90, 16 * 1024 * 1024, s.ytDlpPath());
        if (r.timedOut()) throw new AudioException("yt-dlp timed out while reading the video info.");
        if (r.exit() != 0) {
            plugin.getLogger().warning("yt-dlp info failed for " + videoId + ": " + r.err());
            throw new AudioException("yt-dlp failed: " + summarize(r.err()));
        }
        JsonObject json;
        try {
            json = JsonParser.parseString(r.out()).getAsJsonObject();
        } catch (RuntimeException e) {
            throw new AudioException("yt-dlp returned unreadable video info.", e);
        }
        if (bool(json, "is_live")) throw new AudioException("Live streams are not supported.");
        int duration = (int) Math.round(num(json, "duration"));
        if (duration <= 0) throw new AudioException("Could not determine the video length.");
        if (duration > s.maxDurationSeconds()) {
            throw new AudioException("That video is " + duration / 60 + " min long; the limit is "
                    + s.maxDurationSeconds() / 60 + " min.");
        }
        String title = clean(str(json, "title"), 80);
        if (title.isEmpty()) title = "YouTube " + videoId;
        String uploader = clean(str(json, "uploader") != null ? str(json, "uploader") : str(json, "channel"), 40);
        if (uploader.isEmpty()) uploader = "Unknown artist";

        Path work = Files.createTempDirectory(store.tmpDir(), id + "-");
        try {
            progress.accept("Downloading audio for \"" + title + "\"...");
            List<String> dl = new ArrayList<>(List.of(s.ytDlpPath(), "--no-playlist", "--no-warnings",
                    "--no-progress", "-f", "bestaudio/best", "--max-filesize", s.maxFileSizeMb() + "M",
                    "-o", work.resolve("source.%(ext)s").toString()));
            dl.addAll(s.ytDlpExtraArgs());
            dl.add("--");
            dl.add(url);
            r = exec(dl, work, s.downloadTimeoutSeconds(), 65536, s.ytDlpPath());
            if (r.timedOut()) throw new AudioException("The download timed out.");
            if (r.exit() != 0) {
                plugin.getLogger().warning("yt-dlp download failed for " + videoId + ": " + r.err());
                throw new AudioException("Download failed: " + summarize(r.err()));
            }
            Path source = findSource(work);
            if (source == null) throw new AudioException("Download finished but no audio file was produced.");

            progress.accept("Converting to Minecraft audio...");
            Path out = work.resolve("out.ogg");
            List<String> ff = List.of(s.ffmpegPath(), "-y", "-hide_banner", "-loglevel", "error", "-nostdin",
                    "-i", source.toString(), "-vn", "-map", "0:a:0", "-map_metadata", "-1",
                    "-ac", "1", "-ar", "44100", "-c:a", "libvorbis", "-q:a", String.valueOf(s.oggQuality()),
                    out.toString());
            r = exec(ff, work, s.downloadTimeoutSeconds(), 65536, s.ffmpegPath());
            if (r.timedOut()) throw new AudioException("Audio conversion timed out.");
            if (r.exit() != 0 || !Files.isRegularFile(out) || Files.size(out) == 0) {
                plugin.getLogger().warning("ffmpeg failed for " + videoId + ": " + r.err());
                throw new AudioException("FFmpeg failed: " + summarize(r.err()));
            }
            Files.move(out, store.oggPath(id), StandardCopyOption.REPLACE_EXISTING);
            String sha1 = PackBuilder.writeTrackPack(store.packPath(id), id, store.oggPath(id), s.packFormat());
            Track track = new Track(id, videoId, title, uploader, duration, sha1, System.currentTimeMillis());
            store.put(track);
            return track;
        } finally {
            try {
                TrackStore.deleteRecursive(work);
            } catch (IOException ignored) {
                // leftover temp files are cleaned on next start
            }
        }
    }

    private ProcessRunner.Result exec(List<String> cmd, Path dir, long timeout, int cap, String exe)
            throws AudioException, InterruptedException {
        try {
            return runner.run(cmd, dir, timeout, cap);
        } catch (IOException e) {
            throw new AudioException("Could not run '" + exe + "'. Is it installed, and is the path in config.yml correct?", e);
        }
    }

    private static Path findSource(Path dir) throws IOException {
        try (Stream<Path> s = Files.list(dir)) {
            return s.filter(p -> {
                String n = p.getFileName().toString();
                return n.startsWith("source.") && !n.endsWith(".part") && !n.endsWith(".ytdl");
            }).max(Comparator.comparingLong(p -> p.toFile().length())).orElse(null);
        }
    }

    static String summarize(String err) {
        String pick = "";
        for (String line : err.split("\\R")) {
            String t = line.trim();
            if (t.isEmpty()) continue;
            if (t.startsWith("ERROR") || pick.isEmpty()) pick = t;
        }
        if (pick.length() > 220) pick = pick.substring(0, 220) + "…";
        if (err.toLowerCase(Locale.ROOT).contains("sign in to confirm")) {
            pick += " (YouTube wants a login: see yt-dlp-extra-args / cookies in config.yml)";
        }
        return pick.isEmpty() ? "unknown error (see server console)" : pick;
    }

    static String clean(String s, int max) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder();
        for (char ch : s.toCharArray()) {
            if (ch < 0x20 || ch == 0x7f || ch == '§') continue;
            sb.append(ch);
        }
        String t = sb.toString().trim().replaceAll("\\s+", " ");
        if (t.length() > max) t = t.substring(0, max - 1).trim() + "…";
        return t;
    }

    private static String str(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e == null || e.isJsonNull() ? null : e.getAsString();
    }

    private static double num(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e == null || e.isJsonNull() ? 0 : e.getAsDouble();
    }

    private static boolean bool(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e != null && !e.isJsonNull() && e.getAsBoolean();
    }

    // ---- tool diagnostics -------------------------------------------------

    CompletableFuture<List<String>> describeToolsAsync() {
        return CompletableFuture.supplyAsync(this::describeTools, pool);
    }

    void checkToolsAsync() {
        describeToolsAsync().thenAccept(lines -> {
            for (String l : lines) {
                if (l.contains("NOT FOUND") || l.contains("NO -") || l.contains("DISABLED")) plugin.getLogger().warning(l);
                else plugin.getLogger().info(l);
            }
        });
    }

    private List<String> describeTools() {
        Settings s = plugin.settings();
        List<String> out = new ArrayList<>();
        out.add("yt-dlp: " + version(s.ytDlpPath(), "--version", false));
        out.add("ffmpeg: " + version(s.ffmpegPath(), "-version", false));
        String enc = version(s.ffmpegPath(), "-encoders", true);
        out.add("libvorbis encoder: " + (enc.contains("libvorbis") ? "yes" : "NO - FFmpeg needs libvorbis"));
        out.add("Resource-pack server: "
                + (plugin.packs().enabled() ? s.packPublicUrl() : "DISABLED (set resource-pack.public-url)"));
        out.add("Cached tracks: " + plugin.store().all().size());
        return out;
    }

    private String version(String exe, String arg, boolean fullOutput) {
        try {
            ProcessRunner.Result r = runner.run(List.of(exe, arg), null, 15, 1024 * 1024);
            if (r.exit() != 0) return "exit code " + r.exit();
            String text = r.out().strip();
            if (fullOutput) return text;
            int nl = text.indexOf('\n');
            return nl > 0 ? text.substring(0, nl) : text;
        } catch (IOException e) {
            return "NOT FOUND (" + exe + ")";
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "interrupted";
        }
    }
}
