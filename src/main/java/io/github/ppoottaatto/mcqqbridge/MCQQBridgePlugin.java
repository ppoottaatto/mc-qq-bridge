package io.github.ppoottaatto.mcqqbridge;

import org.bukkit.plugin.java.JavaPlugin;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.logging.Level;

/**
 * MCQQBridge —— 把 Minecraft 服务端的聊天/进服/退服/成就/死亡消息写入 outbox JSON，
 * 供 AstrBot 的 astrbot_plugin_mc_bridge 桥接插件转发到 QQ 群。
 * 功能对应当 KubeJS 的 server_scripts/messagetoqq.js（不包含 /iteminhand 命令）。
 */
public final class MCQQBridgePlugin extends JavaPlugin {

    private OutboxWriter outbox;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        String outboxConfig = getConfig().getString("outbox-path", "plugins/MCQQBridge/qq_outbox.json");
        if (outboxConfig == null || outboxConfig.isBlank()) {
            outboxConfig = "plugins/MCQQBridge/qq_outbox.json";
        }
        Path outboxPath = resolvePath(outboxConfig);

        LangMap lang;
        try {
            String langFile = getConfig().getString("lang-file", "");
            Map<String, String> map;
            if (langFile != null && !langFile.isBlank()) {
                Path langPath = resolvePath(langFile);
                if (!Files.isRegularFile(langPath)) {
                    throw new IllegalStateException("配置的 lang-file 不存在: " + langPath);
                }
                map = LangMap.readMapFile(langPath);
                getLogger().info("已从外部文件加载中文语言表: " + langPath);
            } else {
                InputStream in = getResource("zh_cn.json");
                if (in == null) {
                    throw new IllegalStateException("插件内置 zh_cn.json 缺失");
                }
                map = LangMap.readMap(in);
            }
            String modDirConfig = getConfig().getString("mod-lang-dir", "");
            Path modDir = (modDirConfig == null || modDirConfig.isBlank()) ? null : resolvePath(modDirConfig);
            if (modDir != null && !Files.isDirectory(modDir)) {
                getLogger().warning("mod-lang-dir 不是目录，将忽略: " + modDir);
                modDir = null;
            }
            lang = new LangMap(getLogger(), map, modDir);
        } catch (Exception e) {
            getLogger().log(Level.SEVERE, "加载中文语言表失败，插件将被禁用", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        this.outbox = new OutboxWriter(this, outboxPath);
        getServer().getPluginManager().registerEvents(new BridgeListener(this, lang, outbox), this);
        getLogger().info("MCQQBridge 已启用：outbox -> " + outboxPath + "，中文词条 " + lang.size() + " 条");
    }

    @Override
    public void onDisable() {
        if (outbox != null) {
            outbox.close();
            outbox = null;
        }
    }

    /** 相对路径按服务端根目录（世界容器目录）解析。 */
    private Path resolvePath(String p) {
        Path path = Path.of(p);
        if (!path.isAbsolute()) {
            path = getServer().getWorldContainer().toPath().resolve(p);
        }
        return path.toAbsolutePath().normalize();
    }
}
