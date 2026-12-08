package dev.customdisc;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/** Runs external tools without a shell (argument list only), with timeout and output caps. */
final class ProcessRunner {
    record Result(int exit, String out, String err, boolean timedOut) {}

    private final Set<Process> live = ConcurrentHashMap.newKeySet();

    Result run(List<String> cmd, Path workDir, long timeoutSeconds, int maxOutBytes)
            throws IOException, InterruptedException {
        ProcessBuilder pb = new ProcessBuilder(cmd);
        if (workDir != null) pb.directory(workDir.toFile());
        Process p = pb.start();
        live.add(p);
        try {
            p.getOutputStream().close();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ByteArrayOutputStream err = new ByteArrayOutputStream();
            Thread tOut = drain(p.getInputStream(), out, maxOutBytes);
            Thread tErr = drain(p.getErrorStream(), err, 65536);
            boolean done = p.waitFor(timeoutSeconds, TimeUnit.SECONDS);
            if (!done) kill(p);
            tOut.join(5000);
            tErr.join(5000);
            synchronized (out) {
                synchronized (err) {
                    return new Result(done ? p.exitValue() : -1,
                            out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8), !done);
                }
            }
        } finally {
            kill(p);
            live.remove(p);
        }
    }

    void killAll() {
        for (Process p : live) kill(p);
    }

    private static void kill(Process p) {
        p.descendants().forEach(ProcessHandle::destroyForcibly);
        p.destroyForcibly();
    }

    private static Thread drain(InputStream in, ByteArrayOutputStream sink, int cap) {
        Thread t = new Thread(() -> {
            byte[] buf = new byte[8192];
            try (in) {
                int n;
                while ((n = in.read(buf)) >= 0) {
                    synchronized (sink) {
                        int room = cap - sink.size();
                        if (room > 0) sink.write(buf, 0, Math.min(n, room));
                    }
                }
            } catch (IOException ignored) {
                // process ended
            }
        }, "CustomDisc-drain");
        t.setDaemon(true);
        t.start();
        return t;
    }
}
