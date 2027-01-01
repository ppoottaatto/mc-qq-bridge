package io.github.ppoottaatto.mcqqbridge;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * 中文语言映射：负责物品 / 实体 / 成就 / 死亡消息的本地化名称解析。
 * 内置 zh_cn.json 为 Minecraft 26.4.1 原版简体中文语言文件。
 */
public final class LangMap {

    private static final String[] ROMAN = {"I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};

    private final Logger logger;
    private final Map<String, String> map;
    private final Path modLangDir;
    private final Map<String, Map<String, String>> modCache = new ConcurrentHashMap<>();

    public LangMap(Logger logger, Map<String, String> map, Path modLangDir) {
        this.logger = logger;
        this.map = map;
        this.modLangDir = modLangDir;
    }

    public int size() {
        return map.size();
    }

    // ---------------------------------------------------------------- loading

    public static Map<String, String> readMap(Reader reader) {
        JsonElement root = JsonParser.parseReader(reader);
        if (root == null || !root.isJsonObject()) {
            return Collections.emptyMap();
        }
        JsonObject obj = root.getAsJsonObject();
        Map<String, String> out = new HashMap<>(Math.max(16, obj.size() * 2));
        for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
            JsonElement v = e.getValue();
            if (v != null && v.isJsonPrimitive()) {
                out.put(e.getKey(), v.getAsString());
            }
        }
        return out;
    }

    public static Map<String, String> readMap(InputStream in) throws IOException {
        try (InputStream stream = in;
             Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return readMap(reader);
        }
    }

    public static Map<String, String> readMapFile(Path file) throws IOException {
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            return readMap(reader);
        }
    }

    // ------------------------------------------------------------- map lookup

    /** 查主语言表。 */
    public String get(String key) {
        return key == null ? null : map.get(key);
    }

    /** 读取 <modLangDir>/<modid>/lang/zh_cn.json，每个 modid 只加载一次。 */
    private Map<String, String> getModLangMap(String modid) {
        if (modLangDir == null || modid == null || modid.isEmpty()) {
            return null;
        }
        return modCache.computeIfAbsent(modid, id -> {
            Path file = modLangDir.resolve(id).resolve("lang").resolve("zh_cn.json");
            if (!Files.isRegularFile(file)) {
                return Collections.emptyMap();
            }
            try {
                Map<String, String> loaded = readMapFile(file);
                logger.info("已加载模组语言文件: " + file + " (" + loaded.size() + " 条)");
                return loaded;
            } catch (Exception e) {
                logger.log(Level.WARNING, "读取模组语言文件失败: " + file, e);
                return Collections.emptyMap();
            }
        });
    }

    private String modGet(String modid, String key) {
        Map<String, String> modLang = getModLangMap(modid);
        return modLang == null ? null : modLang.get(key);
    }

    // -------------------------------------------------------- id & name utils

    /** 美化注册名：截掉命名空间，把 _ . - 换成空格，驼峰断词并首字母大写。 */
    public static String beautifyId(String id) {
        if (id == null) {
            return "";
        }
        String s = String.valueOf(id);
        String name = s.contains(":") ? s.substring(s.indexOf(':') + 1) : s;
        name = name.replace('_', ' ').replace('.', ' ').replace('-', ' ');
        StringBuilder result = new StringBuilder();
        char prev = 0;
        for (int i = 0; i < name.length(); i++) {
            char ch = name.charAt(i);
            if (i > 0 && ch >= 'A' && ch <= 'Z' && prev >= 'a' && prev <= 'z') {
                result.append(' ');
            }
            result.append(ch);
            prev = ch;
        }
        String[] words = result.toString().split(" ", -1);
        for (int j = 0; j < words.length; j++) {
            if (!words[j].isEmpty()) {
                words[j] = Character.toUpperCase(words[j].charAt(0)) + words[j].substring(1);
            }
        }
        return String.join(" ", words).trim();
    }

    public static boolean containsCjk(String s) {
        if (s == null) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '\u4e00' && c <= '\u9fa5') {
                return true;
            }
        }
        return false;
    }

    public static String toRomanLevel(int num) {
        if (num >= 1 && num <= 10) {
            return ROMAN[num - 1];
        }
        return String.valueOf(num);
    }

    /** 用注册名（如 minecraft:diamond_sword）查表中文名，找不到返回空字符串。 */
    public String lookupItemCnName(String itemId) {
        if (itemId == null || itemId.isEmpty()) {
            return "";
        }
        String s = String.valueOf(itemId);
        String modid;
        String path;
        int colon = s.indexOf(':');
        if (colon >= 0) {
            modid = s.substring(0, colon).isEmpty() ? "minecraft" : s.substring(0, colon);
            path = colon + 1 < s.length() ? s.substring(colon + 1) : s;
        } else {
            modid = "minecraft";
            path = s;
        }
        String[] keys = {
                "item." + modid + "." + path,
                "block." + modid + "." + path,
                "item.minecraft." + path,
                "block.minecraft." + path
        };
        for (String key : keys) {
            String v = map.get(key);
            if (v != null) {
                return v;
            }
        }
        String modVal = modGet(modid, "item." + modid + "." + path);
        if (modVal != null) {
            return modVal;
        }
        modVal = modGet(modid, "block." + modid + "." + path);
        return modVal != null ? modVal : "";
    }

    /** 解析物品中文名：先查表，查不到退化为美化后的注册名。 */
    public String resolveItemName(String itemId) {
        if (itemId == null || itemId.isEmpty()) {
            return "";
        }
        String fromMap = lookupItemCnName(itemId);
        if (!fromMap.isEmpty()) {
            return fromMap;
        }
        String s = String.valueOf(itemId);
        return beautifyId(s.contains(":") ? s.substring(s.indexOf(':') + 1) : s);
    }

    /** 解析物品中文名：优先查表，其次用物品展示名（含中文时）。 */
    public String resolveItemName(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            return "";
        }
        String itemId = stack.getType().getKey().toString();
        String fromMap = lookupItemCnName(itemId);
        if (!fromMap.isEmpty()) {
            return fromMap;
        }
        try {
            ItemMeta meta = stack.getItemMeta();
            if (meta != null && meta.hasDisplayName() && meta.displayName() != null) {
                String dn = PlainTextComponentSerializer.plainText().serialize(meta.displayName());
                if (!dn.isEmpty() && containsCjk(dn)) {
                    return dn;
                }
            }
        } catch (Exception ignored) {
            // 获取展示名失败时继续走 beautifyId 兜底
        }
        String path = itemId.contains(":") ? itemId.substring(itemId.indexOf(':') + 1) : itemId;
        return beautifyId(path);
    }

    /** 解析实体中文名（玩家直接用玩家名）。 */
    public String resolveEntityName(Entity entity) {
        if (entity == null) {
            return "";
        }
        if (entity instanceof Player player) {
            return player.getName();
        }
        String typeStr = String.valueOf(entity.getType().getKey());
        String ns;
        String path;
        int colon = typeStr.indexOf(':');
        if (colon >= 0) {
            ns = typeStr.substring(0, colon).isEmpty() ? "minecraft" : typeStr.substring(0, colon);
            path = colon + 1 < typeStr.length() ? typeStr.substring(colon + 1) : typeStr;
        } else {
            ns = "minecraft";
            path = typeStr;
        }
        String key = "entity." + ns + "." + path;
        String v = map.get(key);
        if (v != null) {
            return v;
        }
        v = modGet(ns, key);
        if (v != null) {
            return v;
        }
        return beautifyId(typeStr);
    }

    /** 查成就中文名：按原版语言的 advancements.<path>.title 键匹配。 */
    public String lookupAdvancementName(String ns, String path) {
        if (path == null || path.isEmpty()) {
            return "";
        }
        List<String> candidates = new ArrayList<>();
        // 原版成就在 zh_cn.json 中的真实键（如 advancements.story.mine_stone.title）
        candidates.add("advancements." + path.replace('/', '.') + ".title");
        int fs = path.indexOf('/');
        if (fs >= 0) {
            candidates.add("advancements." + ns + "." + path.substring(fs + 1) + ".title");
        }
        candidates.add("advancements." + ns + "." + path.replace('/', '.') + ".title");
        for (String c : candidates) {
            String v = map.get(c);
            if (v != null && !v.isEmpty()) {
                return v;
            }
        }
        for (String c : candidates) {
            String v = modGet(ns, c);
            if (v != null && !v.isEmpty()) {
                return v;
            }
        }
        return "";
    }

    // --------------------------------------------------------- death messages

    /** 套用死亡消息模板：%1$s=死者，%2$s=攻击者，%3$s=武器。 */
    public static String formatTemplate(String tpl, String victim, String attacker, String item) {
        String r = String.valueOf(tpl);
        r = r.replace("%1$s", victim == null ? "" : victim);
        if (attacker != null && !attacker.isEmpty()) {
            r = r.replace("%2$s", attacker);
        }
        if (item != null && !item.isEmpty()) {
            r = r.replace("%3$s", item);
        }
        r = r.replace("%2$s", (attacker != null && !attacker.isEmpty()) ? attacker : (victim == null ? "" : victim));
        r = r.replace("%3$s", (item != null && !item.isEmpty()) ? item : "");
        return r.trim();
    }

    /** 查死亡消息模板（death.attack.*，含 .player/.item 变体），查不到返回空字符串。 */
    public String lookupDeathTemplate(String msgId, String victim, String attacker, String item) {
        if (msgId == null || msgId.isEmpty()) {
            return "";
        }
        boolean hasAttacker = attacker != null && !attacker.isEmpty();
        boolean hasItem = item != null && !item.isEmpty();
        String base = "death.attack." + msgId;
        String v = map.get(base);
        if (v != null) {
            return formatTemplate(v, victim, attacker, item);
        }
        if (hasAttacker) {
            v = map.get(base + ".player");
            if (v != null) {
                return formatTemplate(v, victim, attacker, item);
            }
        }
        if (hasAttacker && hasItem) {
            v = map.get(base + ".item");
            if (v != null) {
                return formatTemplate(v, victim, attacker, item);
            }
        }
        return "";
    }
}
