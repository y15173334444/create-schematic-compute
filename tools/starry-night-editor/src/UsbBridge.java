package io.github.y15173334444.create_schematic_compute.client.editor;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static io.github.y15173334444.create_schematic_compute.client.editor.CameraFeed.State.*;

/** 只在后台使用，一个实例管理一条 USB 映射。
 *  Background use only. Each instance owns one USB reverse mapping. */
final class UsbBridge implements AutoCloseable {
    static final int PHONE_PORT = 17351;
    private static final String PHONE = "tcp:" + PHONE_PORT;

    static final class Failure extends IOException {
        final CameraFeed.State state;
        Failure(CameraFeed.State state) {
            super(state.name());
            this.state = state;
        }
    }

    @FunctionalInterface
    interface Adb {
        String run(String... args) throws Failure;
    }

    private final Adb adb;
    private final String transport, host;
    private boolean closed;

    private UsbBridge(Adb adb, String transport, String host) {
        this.adb = adb;
        this.transport = transport;
        this.host = host;
    }

    static UsbBridge open(int hostPort) throws Failure {
        Path tool = executable();
        return open(hostPort,args -> run(tool,args));
    }

    static UsbBridge open(int hostPort, Adb adb) throws Failure {
        if (hostPort < 1 || hostPort > 65535) throw new Failure(USB_FAILED);
        var bridge = new UsbBridge(adb,transportId(adb),"tcp:" + hostPort);
        // 已有映射即使端口对完全相同，也不归本次会话所有。
        // Even an identical pre-existing pair belongs to another session.
        adb.run("-d","reverse","--no-rebind",PHONE,bridge.host);
        return bridge;
    }

    // 每条命令都限定 USB。-s 和 -t 会覆盖 -d，且服务重启后编号可复用。
    // Keep every command USB-only. -s and -t override -d and IDs can be reused on server restart.
    private static String transportId(Adb adb) throws Failure {
        String output = adb.run("-d","transport-id").strip();
        // 首次启动时 ADB 可能先输出守护进程提示。 / The daemon may print startup notices first.
        String id = output.substring(output.lastIndexOf('\n')+1).strip();
        if (!id.matches("[1-9][0-9]{0,19}")) throw new Failure(USB_FAILED);
        return id;
    }

    synchronized boolean connected() {
        if (closed) return false;
        try {
            if (transport.equals(transportId(adb)) && ownsMapping()) return true;
            closed = true;
        } catch (Failure ignored) {
            // 临时错误时让 close 再核对一次。 / Let close retry verification after a transient error.
        }
        return false;
    }

    private boolean ownsMapping() throws Failure {
        boolean found = false;
        for (String line : adb.run("-d","reverse","--list").split("\\R")) {
            // AOSP 通常在端口对前写 (reverse) 或传输名。 / AOSP usually prefixes the pair with (reverse) or a transport name.
            String[] fields = line.strip().split("\\s+");
            int n = fields.length;
            if ((n == 2 || n == 3) && PHONE.equals(fields[n-2])) {
                if (found || !host.equals(fields[n-1])) return false;
                found = true;
            }
        }
        return found;
    }

    @Override public synchronized void close() {
        if (closed) return;
        try {
            if (connected()) adb.run("-d","reverse","--remove",PHONE);
        } catch (Failure ignored) {
            // 不清空其它映射，也不停止共享服务。 / Never clear other mappings or stop the shared server.
        } finally {
            closed = true;
        }
    }

    private static Path executable() throws Failure {
        try {
            String tool = System.getProperty("starrynight.adb",System.getenv("ADB"));
            if (tool != null && !tool.isBlank()) {
                Path path = Path.of(tool);
                if (usable(path)) return path;
                throw new Failure(USB_TOOLS);
            }
            var paths = new ArrayList<Path>();
            for (String key : List.of("ANDROID_HOME","ANDROID_SDK_ROOT")) {
                String sdk = System.getenv(key);
                if (sdk != null) paths.add(Path.of(sdk,"platform-tools/adb"));
            }
            paths.add(Path.of(System.getProperty("user.home"),"Library/Android/sdk/platform-tools/adb"));
            paths.add(Path.of("/opt/homebrew/bin/adb"));
            paths.add(Path.of("/usr/local/bin/adb"));
            paths.add(Path.of(System.getProperty("starrynight.project","."),"build/starry-night-editor/platform-tools/adb")
                    .toAbsolutePath().normalize());
            for (String dir : System.getenv().getOrDefault("PATH","").split(File.pathSeparator))
                paths.add(Path.of(dir,"adb"));
            for (Path path : paths) if (usable(path)) return path;
        } catch (InvalidPathException | SecurityException ignored) {
            // 不暴露本机路径。 / Do not expose local paths.
        }
        throw new Failure(USB_TOOLS);
    }

    private static boolean usable(Path path) {
        return path.isAbsolute() && Files.isRegularFile(path) && Files.isExecutable(path);
    }

    private static String run(Path tool, String... args) throws Failure {
        var command = new ArrayList<String>();
        command.add(tool.toString());
        command.addAll(List.of(args));
        Process process;
        try {
            var builder = new ProcessBuilder(command).redirectErrorStream(true);
            // 不继承远程 ADB 服务或详细跟踪设置。 / Ignore remote ADB server and trace settings.
            var env = builder.environment();
            for (String key : List.of("ADB_SERVER_SOCKET","ANDROID_ADB_SERVER_ADDRESS","ANDROID_ADB_SERVER_PORT",
                    "ANDROID_SERIAL","ADB_TRACE")) env.remove(key);
            process = builder.start();
        } catch (IOException | SecurityException ignored) {
            throw new Failure(USB_TOOLS);
        }
        try {
            // 同时限制管道读取和进程等待。 / Bound both pipe reads and process lifetime.
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(4);
            var output = new FutureTask<>(() -> {
                try (var stream = process.getInputStream()) {
                    return stream.readNBytes(65537);
                }
            });
            Thread.startVirtualThread(output);
            if (!process.waitFor(deadline - System.nanoTime(),TimeUnit.NANOSECONDS))
                throw new Failure(USB_FAILED);
            byte[] bytes = output.get(deadline - System.nanoTime(),TimeUnit.NANOSECONDS);
            if (bytes.length > 65536) throw new Failure(USB_FAILED);
            String result = new String(bytes,StandardCharsets.UTF_8);
            if (process.exitValue() != 0) throw error(result);
            return result;
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
            throw new Failure(USB_FAILED);
        } catch (ExecutionException | TimeoutException ignored) {
            throw new Failure(USB_FAILED);
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
    }

    static Failure error(String output) {
        String text = output.toLowerCase(Locale.ROOT);
        if (text.contains("unauthorized") || text.contains("authorizing") || text.contains("no permissions"))
            return new Failure(USB_PERMISSION);
        if (text.contains("more than one") || text.contains("cannot rebind") || text.contains("address already in use"))
            return new Failure(USB_BUSY);
        if (text.contains("no device") || text.contains("offline") || text.contains("still connecting"))
            return new Failure(USB_MISSING);
        if (text.contains("unknown command") && text.contains("transport-id")) return new Failure(USB_TOOLS);
        return new Failure(USB_FAILED);
    }
}
