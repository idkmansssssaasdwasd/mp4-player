package dev.customdisc;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collection;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;
import java.util.stream.Stream;

/** On-disk audio cache: meta/<id>.json, audio/<id>.ogg, packs/<id>.zip. */
final class TrackStore {
    private final Logger log;
    private final Path metaDir;
    private final Path audioDir;
    private final Path packsDir;
    private final Path tmpDir;
    private final Map<String, Track> tracks = new ConcurrentHashMap<>();

    TrackStore(Path root, Logger log) throws IOException {
        this.log = log;
        this.metaDir = Files.createDirectories(root.resolve("meta"));
        this.audioDir = Files.createDirectories(root.resolve("audio"));
        this.packsDir = Files.createDirectories(root.resolve("packs"));
        this.tmpDir = Files.createDirectories(root.resolve("tmp"));
    }

    static String idFor(String videoId) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-1").digest(videoId.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(d).substring(0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    Path oggPath(String id) { return audioDir.resolve(id + ".ogg"); }

    Path packPath(String id) { return packsDir.resolve(id + ".zip"); }

    Path packsDir() { return packsDir; }

    Path tmpDir() { return tmpDir; }

    Optional<Track> get(String id) { return Optional.ofNullable(tracks.get(id)); }

    Collection<Track> all() { return tracks.values(); }

    boolean isComplete(String id) {
        return tracks.containsKey(id) && Files.isRegularFile(oggPath(id)) && Files.isRegularFile(packPath(id));
    }

    void load() throws IOException {
        tracks.clear();
        deleteChildren(tmpDir);
        List<Path> files;
        try (Stream<Path> s = Files.list(metaDir)) {
            files = s.filter(p -> p.toString().endsWith(".json")).toList();
        }
        for (Path f : files) {
            try {
                JsonObject o = JsonParser.parseString(Files.readString(f)).getAsJsonObject();
                Track t = new Track(o.get("id").getAsString(), o.get("videoId").getAsString(),
                        o.get("title").getAsString(), o.get("uploader").getAsString(),
                        o.get("duration").getAsInt(), o.get("packSha1").getAsString(),
                        o.get("createdAt").getAsLong());
                tracks.put(t.id(), t);
            } catch (Exception e) {
                log.warning("Skipping unreadable track metadata " + f.getFileName() + ": " + e.getMessage());
            }
        }
    }

    void put(Track t) throws IOException {
        JsonObject o = new JsonObject();
        o.addProperty("id", t.id());
        o.addProperty("videoId", t.videoId());
        o.addProperty("title", t.title());
        o.addProperty("uploader", t.uploader());
        o.addProperty("duration", t.durationSeconds());
        o.addProperty("packSha1", t.packSha1());
        o.addProperty("createdAt", t.createdAt());
        Files.writeString(metaDir.resolve(t.id() + ".json"), o.toString());
        tracks.put(t.id(), t);
    }

    void clear() throws IOException {
        tracks.clear();
        deleteChildren(metaDir);
        deleteChildren(audioDir);
        try (Stream<Path> s = Files.list(packsDir)) {
            for (Path p : s.filter(p -> !p.getFileName().toString().equals("base.zip")).toList()) Files.deleteIfExists(p);
        }
        deleteChildren(tmpDir);
    }

    static void deleteRecursive(Path dir) throws IOException {
        if (!Files.exists(dir)) return;
        try (Stream<Path> s = Files.walk(dir)) {
            for (Path p : s.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
        }
    }

    private static void deleteChildren(Path dir) throws IOException {
        try (Stream<Path> s = Files.list(dir)) {
            for (Path p : s.toList()) deleteRecursive(p);
        }
    }
}
