package dev.customdisc;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Builds resource-pack zips. Uses only the JDK so it can also run at build time. */
final class PackBuilder {
    static final int DEFAULT_PACK_FORMAT = 75;
    private static final LocalDateTime FIXED_TIME = LocalDateTime.of(2026, 1, 1, 0, 0);

    private PackBuilder() {}

    static String mcmeta(String description, int packFormat) {
        return "{\"pack\":{\"description\":\"" + description + "\",\"pack_format\":" + packFormat
                + ",\"supported_formats\":{\"min_inclusive\":34,\"max_inclusive\":999}"
                + ",\"min_format\":34,\"max_format\":999}}";
    }

    /** Writes the textures/models pack and returns its SHA-1 (hex). */
    static String writeBasePack(Path target, int packFormat) throws IOException {
        return writeZip(target, zip -> {
            zip.add("pack.mcmeta", mcmeta("CustomDisc textures", packFormat));
            item(zip, "mp3_player", PixelArt.mp3Player());
            item(zip, "custom_disc", PixelArt.customDisc());
            item(zip, "blank_disc", PixelArt.blankDisc());
        });
    }

    /** Writes a tiny pack holding one sound and returns its SHA-1 (hex). */
    static String writeTrackPack(Path target, String trackId, Path ogg, int packFormat) throws IOException {
        return writeZip(target, zip -> {
            zip.add("pack.mcmeta", mcmeta("CustomDisc track " + trackId, packFormat));
            zip.add("assets/customdisc/sounds.json", "{\"track." + trackId + "\":{\"sounds\":"
                    + "[{\"name\":\"customdisc:track/" + trackId + "\",\"stream\":true}]}}");
            zip.add("assets/customdisc/sounds/track/" + trackId + ".ogg", Files.readAllBytes(ogg));
        });
    }

    private static void item(Zip zip, String name, int[] pixels) throws IOException {
        zip.add("assets/customdisc/items/" + name + ".json",
                "{\"model\":{\"type\":\"minecraft:model\",\"model\":\"customdisc:item/" + name + "\"}}");
        zip.add("assets/customdisc/models/item/" + name + ".json",
                "{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"customdisc:item/" + name + "\"}}");
        zip.add("assets/customdisc/textures/item/" + name + ".png", PngWriter.encode(16, 16, pixels));
    }

    private interface Body { void write(Zip zip) throws IOException; }

    private static String writeZip(Path target, Body body) throws IOException {
        Path parent = target.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
        try (OutputStream os = Files.newOutputStream(tmp); Zip zip = new Zip(os)) {
            body.write(zip);
        }
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        return sha1(target);
    }

    static String sha1(Path file) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            md.update(Files.readAllBytes(file));
            return HexFormat.of().formatHex(md.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final class Zip implements AutoCloseable {
        private final ZipOutputStream zos;

        Zip(OutputStream os) {
            zos = new ZipOutputStream(os);
            zos.setLevel(9);
        }

        void add(String name, String text) throws IOException {
            add(name, text.getBytes(StandardCharsets.UTF_8));
        }

        void add(String name, byte[] data) throws IOException {
            ZipEntry e = new ZipEntry(name);
            e.setTimeLocal(FIXED_TIME); // deterministic bytes -> stable hash -> clients cache the pack
            zos.putNextEntry(e);
            zos.write(data);
            zos.closeEntry();
        }

        @Override public void close() throws IOException { zos.close(); }
    }
}
