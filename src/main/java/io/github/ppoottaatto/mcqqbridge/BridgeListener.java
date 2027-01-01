package io.github.ppoottaatto.mcqqbridge;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.NamespacedKey;
import org.bukkit.advancement.Advancement;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerAdvancementDoneEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;

/**
 * 监听服务端事件（聊天、进服、退服、成就、死亡），格式化后写入 outbox JSON。
 */
public final class BridgeListener implements Listener {

    private static final String PREFIX = "[Minecraft]";

    private final MCQQBridgePlugin plugin;
    private final LangMap lang;
    private final OutboxWriter outbox;

    public BridgeListener(MCQQBridgePlugin plugin, LangMap lang, OutboxWriter outbox) {
        this.plugin = plugin;
        this.lang = lang;
        this.outbox = outbox;
    }

    // 聊天
    @EventHandler(priority = EventPriority.MONITOR)
    public void onChat(AsyncChatEvent event) {
        String message = PlainTextComponentSerializer.plainText().serialize(event.message());
        if (message.startsWith("/")) {
            return;
        }
        String name = event.getPlayer().getName();
        outbox.enqueue(PREFIX + name + ":" + message);
    }

    // 进服
    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        outbox.enqueue(PREFIX + event.getPlayer().getName() + " 加入了游戏");
    }

    // 退服
    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        outbox.enqueue(PREFIX + event.getPlayer().getName() + " 离开了游戏");
    }

    // 成就
    @EventHandler(priority = EventPriority.MONITOR)
    public void onAdvancement(PlayerAdvancementDoneEvent event) {
        Advancement adv = event.getAdvancement();
        if (adv == null) {
            return;
        }
        // 没有任何展示信息的成就（配方解锁等）不播报，避免刷屏
        if (adv.getDisplay() == null) {
            return;
        }
        String playerName = event.getPlayer().getName();
        String advName = "";
        NamespacedKey key = adv.getKey();
        if (key != null) {
            try {
                advName = lang.lookupAdvancementName(key.getNamespace(), key.getKey());
            } catch (Exception ignored) {
                advName = "";
            }
        }
        if (advName.isEmpty()) {
            try {
                String raw = PlainTextComponentSerializer.plainText().serialize(adv.displayName()).trim();
                if (!raw.isEmpty() && LangMap.containsCjk(raw)) {
                    advName = raw;
                }
            } catch (Exception ignored) {
                // 忽略，继续走兜底
            }
        }
        if (advName.isEmpty() || !LangMap.containsCjk(advName)) {
            try {
                String p = key == null || key.getKey() == null ? "" : key.getKey();
                int ls = p.lastIndexOf('/');
                advName = LangMap.beautifyId(ls >= 0 ? p.substring(ls + 1) : p);
            } catch (Exception ignored) {
                advName = "";
            }
        }
        if (advName.isEmpty()) {
            advName = "未知成就";
        }
        outbox.enqueue(PREFIX + playerName + " 完成了成就：" + advName);
    }

    // 玩家死亡
    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        String playerName = player.getName();
        String msgId = "";
        String attacker = "";
        String item = "";
        try {
            DamageSource source = event.getDamageSource();
            if (source != null) {
                DamageType type = source.getDamageType();
                if (type != null) {
                    // 26.3 Paper/Leaf：CraftDamageType#getTranslationKey() 直接返回原版 msgId（如 lava、player、mob）
                    String tk = type.getTranslationKey();
                    msgId = tk == null ? "" : tk;
                }
                Entity actual = source.getCausingEntity();
                if (actual != null) {
                    if (actual instanceof Player p) {
                        attacker = p.getName();
                    } else {
                        attacker = lang.resolveEntityName(actual);
                    }
                    if (actual instanceof LivingEntity living) {
                        if (living.getEquipment() != null) {
                            ItemStack hand = living.getEquipment().getItemInMainHand();
                            if (hand != null && !hand.getType().isAir()) {
                                item = lang.resolveItemName(hand);
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            plugin.getLogger().warning("解析死亡来源失败: " + e);
        }

        String deathText = "";
        try {
            deathText = lang.lookupDeathTemplate(msgId, playerName, attacker, item);
        } catch (Exception ignored) {
            deathText = "";
        }
        if (deathText.isEmpty()) {
            if (!msgId.isEmpty()) {
                String beauty = LangMap.beautifyId(msgId);
                if (!attacker.isEmpty()) {
                    deathText = playerName + "在试图逃离" + attacker + "时" + beauty;
                } else {
                    deathText = playerName + "因" + beauty + "死亡";
                }
            } else {
                deathText = playerName + "死了";
            }
        }
        outbox.enqueue(PREFIX + deathText);
    }
}
