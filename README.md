# MCQQBridge

Paper/Leaf 服务端插件（MC 26.3 构建），把以下事件写入 outbox JSON，供 AstrBot 插件
`astrbot_plugin_mc_bridge` 转发到 QQ 群。功能复现 KubeJS 脚本 `server_scripts/messagetoqq.js`
（**不包含** `/iteminhand` 命令）：

- 玩家聊天 → `[Minecraft]<玩家>:<消息>`（以 `/` 开头的不会触发聊天事件）
- 玩家进服 / 退服 → `[Minecraft]<玩家> 加入了游戏` / `离开了游戏`
- 玩家完成成就 → `[Minecraft]<玩家> 完成了成就：<中文成就名>`（无展示的配方成就跳过）
- 玩家死亡 → `[Minecraft]<中文死亡消息>`（使用 zh_cn.json 的 `death.attack.*` 模板 + 攻击者/武器）

## 与 AstrBot 桥接

- 本插件默认把消息写入 `plugins/MCQQBridge/qq_outbox.json`（即服务端目录下），
  格式为 `{"messages":[{"text":"...","time":1700000000000}]}`。
- AstrBot 的 `astrbot_plugin_mc_bridge` 配置项 `outbox_path` 需填写同一个文件路径，例如
  `C:/Servers/ny/plugins/MCQQBridge/qq_outbox.json`。
- QQ → MC 方向由 AstrBot 通过 RCON `tellraw` 发送，本插件不处理。

## 配置（`plugins/MCQQBridge/config.yml`）

| 键 | 默认值 | 说明 |
|---|---|---|
| `outbox-path` | `plugins/MCQQBridge/qq_outbox.json` | outbox JSON 路径，相对路径基于服务端根目录 |
| `lang-file` | 空 | 留空用内置 `zh_cn.json`（与原 KubeJS 使用的 2.69MB 文件一致），也可填外部文件路径 |
| `mod-lang-dir` | 空 | 可选，`<mod-lang-dir>/<modid>/lang/zh_cn.json` 模组语言目录（对应 kubejs/assets） |

## 构建

使用 GitHub Actions 编译（`.github/workflows/build.yml`）：push 到 `main` 后自动用 Maven + JDK 25 打包，
产物为 `target/MCQQBridge-1.0.0.jar`，并作为 Actions artifact `MCQQBridge-jar` 上传。

依赖：`io.papermc.paper:paper-api:26.3.build.44-alpha`（provided）、Gson 2.14.0（provided，服务端自带）。

## 小改进说明

- 原 JS 的成就名查找只尝试 `advancements.<namespace>.<path>.title` 形式，原版成就实际键为
  `advancements.<category>.<name>.title`（不带 `minecraft.`），本插件额外尝试了真实键，
  因此原版成就能正确显示中文名。
- 死亡消息的 msgId 取自 `DamageType.getTranslationKey()`（Leaf 26.3 中返回原版 msgId，如 `lava`、`player`），
  因此 `death.attack.*` 中文模板能正确命中；攻击者为空时不使用 `.player`/`.item` 模板，与 JS 判断一致。
- 手持空手（AIR）不视为武器，避免把“空气”代入 `.item` 模板。
