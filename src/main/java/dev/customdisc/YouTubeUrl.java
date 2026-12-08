package dev.customdisc;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/** Strict YouTube link parsing. Only the 11-char video id ever reaches yt-dlp. */
final class YouTubeUrl {
    private static final Pattern ID = Pattern.compile("^[A-Za-z0-9_-]{11}$");
    private static final Set<String> HOSTS = Set.of(
            "youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com", "youtu.be", "www.youtu.be");
    private static final String[] PREFIXES = {"/shorts/", "/embed/", "/live/", "/v/"};

    private YouTubeUrl() {}

    static Optional<String> parseVideoId(String raw) {
        if (raw == null) return Optional.empty();
        String s = raw.trim();
        if (s.isEmpty() || s.length() > 300) return Optional.empty();
        if (!s.contains("://")) s = "https://" + s;
        URI uri;
        try {
            uri = new URI(s);
        } catch (URISyntaxException e) {
            return Optional.empty();
        }
        String scheme = uri.getScheme();
        if (scheme == null || !(scheme.equalsIgnoreCase("https") || scheme.equalsIgnoreCase("http"))) return Optional.empty();
        String host = uri.getHost();
        if (host == null) return Optional.empty();
        host = host.toLowerCase(Locale.ROOT);
        if (!HOSTS.contains(host)) return Optional.empty();

        String path = uri.getPath() == null ? "" : uri.getPath();
        String candidate = null;
        if (host.endsWith("youtu.be")) {
            candidate = path.startsWith("/") ? path.substring(1) : path;
            int slash = candidate.indexOf('/');
            if (slash >= 0) candidate = candidate.substring(0, slash);
        } else if (path.equals("/watch")) {
            candidate = queryParam(uri.getRawQuery(), "v");
        } else {
            for (String prefix : PREFIXES) {
                if (path.startsWith(prefix)) {
                    candidate = path.substring(prefix.length()).split("/")[0];
                    break;
                }
            }
        }
        if (candidate != null && ID.matcher(candidate).matches()) return Optional.of(candidate);
        return Optional.empty();
    }

    static String canonical(String videoId) {
        return "https://www.youtube.com/watch?v=" + videoId;
    }

    private static String queryParam(String query, String key) {
        if (query == null) return null;
        for (String part : query.split("&")) {
            int eq = part.indexOf('=');
            if (eq > 0 && part.substring(0, eq).equals(key)) return part.substring(eq + 1);
        }
        return null;
    }
}
