package dev.customdisc;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;
import java.util.zip.Deflater;

/** Minimal dependency-free PNG encoder (8-bit RGBA). */
final class PngWriter {
    private PngWriter() {}

    static byte[] encode(int w, int h, int[] argb) {
        try {
            ByteArrayOutputStream raw = new ByteArrayOutputStream();
            for (int y = 0; y < h; y++) {
                raw.write(0); // filter: none
                for (int x = 0; x < w; x++) {
                    int p = argb[y * w + x];
                    raw.write((p >> 16) & 0xFF);
                    raw.write((p >> 8) & 0xFF);
                    raw.write(p & 0xFF);
                    raw.write((p >>> 24) & 0xFF);
                }
            }
            Deflater deflater = new Deflater(9);
            deflater.setInput(raw.toByteArray());
            deflater.finish();
            ByteArrayOutputStream z = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            while (!deflater.finished()) {
                int n = deflater.deflate(buf);
                z.write(buf, 0, n);
            }
            deflater.end();

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            DataOutputStream d = new DataOutputStream(out);
            d.write(new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A});
            ByteArrayOutputStream ihdr = new ByteArrayOutputStream();
            DataOutputStream hd = new DataOutputStream(ihdr);
            hd.writeInt(w);
            hd.writeInt(h);
            hd.write(new byte[] {8, 6, 0, 0, 0});
            chunk(d, "IHDR", ihdr.toByteArray());
            chunk(d, "IDAT", z.toByteArray());
            chunk(d, "IEND", new byte[0]);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void chunk(DataOutputStream out, String type, byte[] data) throws IOException {
        byte[] t = type.getBytes(StandardCharsets.US_ASCII);
        out.writeInt(data.length);
        out.write(t);
        out.write(data);
        CRC32 crc = new CRC32();
        crc.update(t);
        crc.update(data);
        out.writeInt((int) crc.getValue());
    }
}
