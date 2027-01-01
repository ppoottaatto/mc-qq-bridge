# MCQQBridge

一个 Paper/Leaf 服务端插件，把服务端里的玩家动态写入 outbox JSON 文件，供机器人框架（如 AstrBot）读取后转发到 QQ 群等聊天平台，实现 Minecraft ↔ QQ 群服互通（MC → QQ 方向）。

支持 Minecraft 26.3（Paper API `26.3.build.44-alpha`），需 Java 25。

## 转发内容

| 事件 | 转发格式 |
|---|---|
| 玩家聊天 | `[Minecraft]<玩家>:<消息>` |
| 进服 / 退服 | `[Minecraft]<玩家> 加入了游戏` / `离开了游戏` |
| 完成成就 | `[Minecraft]<玩家> 完成了成就：<中文成就名>`（无展示信息的配方解锁不播报） |
| 玩家死亡 | `[Minecraft]<中文死亡消息>`（自动代入攻击者与武器名） |

物品、实体、成就与死亡消息的中文文案来自插件内置的 **Minecraft 26.4.1 原版简体中文语言文件**（`zh_cn.json`），因此原版内容的播报都是熟悉的官方式样。

## outbox 文件

插件把消息追加写入 `plugins/MCQQBridge/qq_outbox.json`（默认路径，即服务端目录下）：

```json
{
  "messages": [
    { "text": "[Minecraft]Steve 加入了游戏", "time": 1700000000000 }
  ]
}
```

机器人侧只需定期读取该文件、取出 `messages` 后清空即可。

## 配套 AstrBot 插件

QQ 群服互通还需要机器人侧的读取器。本项目配套了一个 AstrBot 插件（`astrbot_plugin_mc_bridge`），它：

- 每 5 秒轮询 outbox 文件，把本轮所有消息**合并为一条**发送到绑定的群；
- 单条超过 3900 字符时截断并附加提示；
- 反方向（QQ → MC）通过 RCON `tellraw @a` 以 `[QQ群]<昵称>:<消息>` 的形式发到游戏内聊天。

## 配置（`plugins/MCQQBridge/config.yml`）

| 键 | 默认值 | 说明 |
|---|---|---|
| `outbox-path` | `plugins/MCQQBridge/qq_outbox.json` | outbox JSON 路径，相对路径基于服务端根目录 |
| `lang-file` | 空 | 留空使用内置 `zh_cn.json`；也可填外部语言文件路径（格式与原版语言文件相同） |
| `mod-lang-dir` | 空 | 可选，额外语言目录：`<mod-lang-dir>/<modid>/lang/zh_cn.json`，用于模组内容的中文词条 |

## 安装

1. 把 `MCQQBridge-1.0.0.jar` 放进服务端 `plugins/` 目录，重启服务端；
2. 确认日志输出 `MCQQBridge 已启用：outbox -> ...`；
3. 在机器人侧配置同一 outbox 文件路径。

## 构建

```bash
mvn -B package
# 产物：target/MCQQBridge-1.0.0.jar
```

也可以直接在 [Releases](../../releases) 下载已构建的 jar。仓库同时配置了 GitHub Actions（`.github/workflows/build.yml`），push 到 `main` 后自动用 Maven + JDK 25 打包并上传 artifact。

依赖：`io.papermc.paper:paper-api:26.3.build.44-alpha`（provided）、Gson 2.14.0（provided，服务端自带）。

## 许可证

本项目以 [LGPL-3.0-only](LICENSE) 发布，详见 [NOTICE](NOTICE)。
