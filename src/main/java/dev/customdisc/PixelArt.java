package dev.customdisc;

import java.util.Map;

/** Hand-drawn / procedurally drawn 16x16 pixel art, so no binary assets live in the repo. */
final class PixelArt {
    private PixelArt() {}

    private static final Map<Character, Integer> PAL = Map.of(
            'K', 0xFF23232B, // outline
            'W', 0xFFEDEDF3, // body
            'G', 0xFFB7B9C8, // body shade
            's', 0xFF1B3A73, // screen
            'S', 0xFF7CC4FF, // screen highlight
            'C', 0xFFD3D5E0, // wheel
            'c', 0xFF9496A6, // wheel shade
            'R', 0xFFE0405A  // center button
    );

    private static final String[] MP3 = {
            "................",
            "....KKKKKKKK....",
            "...KWWWWWWWWK...",
            "...KWKKKKKKWK...",
            "...KWKssssKWK...",
            "...KWKsSSsKWK...",
            "...KWKssssKWK...",
            "...KWKKKKKKWK...",
            "...KWWWWWWWWK...",
            "...KWWccccWWK...",
            "...KWcCCCCcWK...",
            "...KWcCRRCcWK...",
            "...KWcCCCCcWK...",
            "...KWWccccWWK...",
            "...KWWWWWWWWK...",
            "....KKKKKKKK...."
    };

    static int[] mp3Player() {
        int[] px = new int[256];
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                char ch = MP3[y].charAt(x);
                if (ch == 'W' && x == 11 && y >= 2 && y <= 14) ch = 'G';
                px[y * 16 + x] = ch == '.' ? 0 : PAL.get(ch);
            }
        }
        return px;
    }

    static int[] disc(int label, int labelEdge) {
        int[] px = new int[256];
        double c = 7.5;
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                double dx = x - c, dy = y - c;
                double r = Math.sqrt(dx * dx + dy * dy);
                int color;
                if (r > 7.4) color = 0;
                else if (r > 6.5) color = 0xFF14141A;
                else if (r <= 0.9) color = 0;
                else if (r <= 1.7) color = 0xFFD9D9E3;
                else if (r <= 3.4) color = r > 2.9 ? labelEdge : label;
                else {
                    color = Math.round(r) % 2 == 0 ? 0xFF33333D : 0xFF2A2A33;
                    if (Math.abs(dx + dy) < 1.0 && r < 6.4) color = 0xFF5A5A6B;
                }
                px[y * 16 + x] = color;
            }
        }
        return px;
    }

    static int[] customDisc() { return disc(0xFFE0457B, 0xFFB02F5E); }

    static int[] blankDisc() { return disc(0xFF8A8A96, 0xFF6C6C78); }
}
