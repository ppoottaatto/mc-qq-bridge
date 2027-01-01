package io.github.ppoottaatto.mcqqbridge;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.plugin.Plugin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

/**
 * outbox JSON 写入器。
 * 文件格式：{ "messages": [ { "text": "...", "time": 1700000000000 } ] }
 * 单线程异步读-改-写，先写临时文件再原子替换，避免阻塞主线程或写出半个文件。
 */
public final class OutboxWriter {

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().setPrettyPrinting().create();

    private final Plugin plugin;
    private final Path outboxPath;
    private final Object lock = new Object();
    private final List<String> pending = new ArrayList<>();
    private final ScheduledExecutorService executor;
    private volatile boolean closed = false;

    public OutboxWriter(Plugin plugin, Path outboxPath) {
        this.plugin = plugin;
        this.outboxPath = outboxPath;
        this.executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "MCQQBridge-Outbox");
            t.setDaemon(true);
            return t;
        });
        try {
            Path parent = outboxPath.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            if (!Files.exists(outboxPath)) {
                writeAtomic(GSON.toJson(emptyDoc()));
            }
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "初始化 outbox 文件失败: " + outboxPath, e);
        }
        // 每 200ms 检查一次待写队列
        executor.scheduleWithFixedDelay(this::flush, 100, 200, TimeUnit.MILLISECONDS);
    }

    public Path getOutboxPath() {
        return outboxPath;
    }

    /** 线程安全地加入一条待写入消息。 */
    public void enqueue(String text) {
        if (text == null) {
            return;
        }
        synchronized (lock) {
            pending.add(text);
        }
    }

    private synchronized void flush() {
        List<String> batch;
        synchronized (lock) {
            if (pending.isEmpty()) {
                return;
            }
            batch = new ArrayList<>(pending);
            pending.clear();
        }
        try {
            JsonObject doc = readDocWithRetry();
            JsonArray messages;
            JsonElement existing = doc.get("messages");
            if (existing != null && existing.isJsonArray()) {
                messages = existing.getAsJsonArray();
            } else {
                messages = new JsonArray();
            }
            long now = System.currentTimeMillis();
            for (String text : batch) {
                JsonObject msg = new JsonObject();
                msg.addProperty("text", text);
                msg.addProperty("time", now);
                messages.add(msg);
            }
            doc.add("messages", messages);
            writeAtomic(GSON.toJson(doc));
        } catch (Exception e) {
            synchronized (lock) {
                pending.addAll(0, batch);
            }
            plugin.getLogger().log(Level.WARNING, "写入 outbox 失败，稍后重试: " + e.getMessage());
        }
    }

    private JsonObject readDocWithRetry() throws IOException {
        IOException last = null;
        for (int i = 0; i < 5; i++) {
            try {
                if (!Files.exists(outboxPath)) {
                    return emptyDoc();
                }
                String raw = Files.readString(outboxPath, StandardCharsets.UTF_8);
                if (raw == null || raw.isBlank()) {
                    sleep(50);
                    continue;
                }
                JsonElement el = JsonParser.parseString(raw);
                if (el != null && el.isJsonObject()) {
                    return el.getAsJsonObject();
                }
                last = new IOException("outbox JSON 根节点不是对象");
            } catch (Exception e) {
                last = (e instanceof IOException io) ? io : new IOException(e.getMessage(), e);
            }
            sleep(50);
        }
        throw last != null ? last : new IOException("无法读取 outbox JSON");
    }

    private void writeAtomic(String json) throws IOException {
        Path abs = outboxPath.toAbsolutePath();
        Path parent = abs.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path tmp = parent.resolve(abs.getFileName().toString() + ".tmp");
        Files.writeString(tmp, json, StandardCharsets.UTF_8);
        try {
            Files.move(tmp, abs, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, abs, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static JsonObject emptyDoc() {
        JsonObject o = new JsonObject();
        o.add("messages", new JsonArray());
        return o;
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** 停服时把剩余队列刷盘并关闭线程。 */
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        try {
            flush();
        } catch (Exception ignored) {
        }
        executor.shutdown();
        try {
            if (!executor.awaitTermination(2, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
