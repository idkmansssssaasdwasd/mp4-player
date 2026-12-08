package dev.customdisc;

import java.nio.file.Path;

/** Build-time entry point: writes the base resource pack to the given path. */
public final class PackGeneratorMain {
    private PackGeneratorMain() {}

    public static void main(String[] args) throws Exception {
        Path out = Path.of(args.length > 0 ? args[0] : "CustomDisc-ResourcePack.zip");
        String sha1 = PackBuilder.writeBasePack(out, PackBuilder.DEFAULT_PACK_FORMAT);
        System.out.println("Wrote " + out.toAbsolutePath() + " (sha1 " + sha1 + ")");
    }
}
