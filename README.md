<div align="center">

# RoundTable-AI

**Android 端「AI 圆桌剧场 · 多模型智能体群聊 · AI 桌游博弈」**

> 原名 `AIFriend` —— 保持原包名 `com.yetote.aifriend` 不变，支持旧版无缝覆盖升级。

集多厂商大模型聚合对话、多 AI 串行讨论聊天室、云端多音色朗读与纯客户端规则引擎驱动的 **AI 狼人杀** / **AI 谁是卧底** / **AI 血染钟楼** 于一体。

[![Release](https://img.shields.io/badge/Release-v0.1.0-0891B2?style=flat-square&logo=github)](https://github.com/yetote/RoundTable-AI/releases/tag/v0.1.0)
[![Android](https://img.shields.io/badge/Android-7.0%2B%20(API%2024--36)-3DDC84?style=flat-square&logo=android&logoColor=white)](app/build.gradle.kts)
[![Tech](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](app/build.gradle.kts)
[![License](https://img.shields.io/badge/License-Apache%202.0-DB2777?style=flat-square)](LICENSE)

[✨ 核心特性](#-核心特性) ·
[📸 界面预览](#-界面预览) ·
[🐺 AI 狼人杀](#-ai-狼人杀) ·
[🕵️ AI 谁是卧底](#️-ai-谁是卧底) ·
[🕰️ AI 血染钟楼](#️-ai-血染钟楼) ·
[🎭 形象与 VRM](#-live2d-与-vrm-3d-形象) ·
[🔌 模型与朗读](#-模型与朗读生态) ·
[🏗️ 架构与模块](#️-架构与模块) ·
[🚀 构建与测试](#-构建与测试) ·
[🔗 友链](#-友链)

</div>

---

> [!TIP]
> **最新版本 `v0.1.0`（`versionCode = 125`）** 已在 [GitHub Releases](https://github.com/yetote/RoundTable-AI/releases/tag/v0.1.0) 提供已签名 `app-release.apk` 直接下载安装。所有模型与语音 Key 均由用户在应用内自行配置并加密存储在本地，仓库与安装包内**不内置任何密钥**，且已移除 `RECORD_AUDIO` 权限（仅保留基础网络权限 `INTERNET`）。

---

## 📸 界面预览

| 智能体首页（Starry 主题） | 桌游聚合卡片 | 狼人杀牌桌（12 人白狼王骑士局） |
| :---: | :---: | :---: |
| <img src="docs/screenshots/home.png" width="240" alt="智能体首页" /> | <img src="docs/screenshots/games_hub.png" width="240" alt="桌游聚合卡片" /> | <img src="docs/screenshots/werewolf_table.png" width="240" alt="狼人杀牌桌" /> |

| 狼人杀战报与风向卡复盘 | 谁是卧底对局复盘 |
| :---: | :---: |
| <img src="docs/screenshots/werewolf_review.png" width="240" alt="狼人杀复盘" /> | <img src="docs/screenshots/undercover_review.png" width="240" alt="谁是卧底复盘" /> |

---

## ✨ 核心特性

<table>
  <tr>
    <td width="50%" valign="top">
      <h3>🤖 多智能体与人格工坊</h3>
      <ul>
        <li><b>10 家官方 + 3 类聚合平台</b>：DeepSeek、豆包（火山方舟）、智谱清言、Kimi、通义千问、混元、MiniMax、小米 MiMo、星火、Gemini，以及硅基流动、OpenRouter、任意 OpenAI 兼容自定义地址（如 Ollama）。</li>
        <li><b>56 个内置人格模板</b>：覆盖闲聊玩伴、AI 拟人、Galgame、专业助手、创作灵感、生活日常 6 大分类，支持搜索筛选、自由编辑及防误覆盖确认。</li>
        <li><b>批量创建与头像裁剪</b>：支持一次创建 1–12 个智能体，模型与音色只从已配置且可用的服务池中随机搭配；支持相册选图、双指缩放裁剪及持久化本地清理。</li>
      </ul>
    </td>
    <td width="50%" valign="top">
      <h3>💬 1:1 对话与多 AI 讨论聊天室</h3>
      <ul>
        <li><b>真实多 AI 串行碰撞</b>：每轮由客户端随机顺序串行调度，后开口的 AI 能读到前几位刚说出的观点，告别各自自说自话。</li>
        <li><b>定向 @ 与自由接话</b>：支持 <code>@</code> 指定成员私密轮次；开启讨论模式后可进一步启用「自由对话」（1–20 轮接话、话题锚点防跑偏、<code>【结束】</code> 自动收口）。</li>
        <li><b>长对话共享纪要 &amp; Markdown</b>：支持开关滚动增量摘要（定向 @ 绝不入纪要）、单条消息删除、引用、导出分享及流式防闪烁代码块渲染。</li>
      </ul>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>🔊 云端多音色朗读（TTS）</h3>
      <ul>
        <li><b>5 家独立语音链路</b>：支持 MiniMax、科大讯飞、火山引擎（含 2.0 大模型音色）、阿里百炼、腾讯云，凭证与对话 Key 完全独立。</li>
        <li><b>170+ 内置音色 &amp; 手填音色 ID</b>：按女声 / 男声 / 童声 / 方言（粤语 / 四川话 / 东北话等）分组检索并支持即时试听，也支持直接使用克隆 / 精品音色 ID。</li>
        <li><b>多人分声不串音</b>：桌游场景按座位自动分配互不相同的音色，配合清洗管线过滤旁白与 Markdown 标记。</li>
      </ul>
    </td>
    <td width="50%" valign="top">
      <h3>🎨 双桌面视觉主题</h3>
      <ul>
        <li><b>宣纸朱砂 · Atelier Bento</b>：暖宣纸昼间画布 / 烛影曜石夜间画布、浓墨高对比排版与朱砂暖陶主强调，配合桌游昼夜转场。</li>
        <li><b>星光科技 · Starry</b>：青–蓝–粉–紫极光渐变搭配动态星空点阵 Canvas 与磨砂浮层卡片。</li>
        <li><b>统一悬浮导航架构</b>：首页以智能体、聊天室、快捷新建、桌游卡片聚合页、设置五大模块构成。</li>
      </ul>
    </td>
  </tr>
</table>

---

## 🐺 AI 狼人杀

规则判定、状态推进与严格信息隔离全部由 `feature:werewolf` 客户端状态机掌握，AI 仅负责基于可见信息推理发言与决策；支持**人机参战**（可自选或随机身份，人类座位无超时限制）与**纯观战上帝视角**。

### 十四套经典平衡板子

| 人数 | 板子名称 | 身份构成 | 核心玩法看点 |
| :---: | :--- | :--- | :--- |
| 6 人 | **6 人快局** | 2 狼 + 预言家 / 女巫 + 2 民 | 屠边快节奏，双方各两刀容错 |
| 8 人 | **8 人标准局** | 2 狼 + 预女猎 + 3 民 | 默认经典局，节奏稳健、容错高 |
| 9 人 | **9 人标准局** | 3 狼 + 预女猎 + 3 民 | 3 狼票权 3:6，强逼拆票抗推 |
| 10 人 | **10 人守卫局** | 3 狼 + 预女猎守 + 3 民 | 守救同归博弈，压迫平民轮次 |
| 10 人 | **10 人狼王局** | 狼王 + 2 狼 + 预女猎守 + 3 民 | 狼王被票出最后一枪随时逆转屠边 |
| 10 人 | **10 人骑士局** | 3 狼 + 预女猎骑 + 3 民 | 骑士白天翻牌一次性决斗验真伪 |
| 12 人 | **12 人守卫局（警长）** | 4 狼 + 预女猎守 + 4 民 | 警徽 1.5 票权决定白天归票权 |
| 12 人 | **12 人狼王守卫局（警长）** | 狼王 + 3 狼 + 预女猎守 + 4 民 | 守卫 × 狼王 × 警长经典竞技全要素 |
| 12 人 | **12 人白痴局（警长）** | 4 狼 + 预女猎白 + 4 民 | 白痴翻牌挡一次放逐，增加试错空间 |
| 12 人 | **12 人熊局（警长）** | 4 狼 + 预女猎白熊 + 3 民 | 天亮根据熊左右邻座公开咆哮推进 |
| 12 人 | **12 人守卫骑士局（警长）** | 4 狼 + 预女骑守 + 4 民 | 守卫防刀与骑士决斗打穿狼队伪装 |
| 12 人 | **12 人白狼王骑士局（警长）** | 白狼王 + 3 狼 + 预女守骑 + 4 民 | 白狼王自爆带人吞警徽 × 骑士强对抗 |
| 12 人 | **12 人石像鬼守墓局（警长）** | 石像鬼 + 3 狼 + 预女猎墓 + 4 民 | 独狼石像鬼探底牌 × 守墓人次夜验尸 |
| 12 人 | **12 人摄梦狼美局（警长）** | 狼美人 + 3 狼 + 预女猎梦 + 4 民 | 梦游免疫连梦死 × 魅惑殉情双线连锁 |

### 夜间双波次信息隔离并发调度

```mermaid
flowchart LR
    Enter(["入夜（第 2 夜起自动记录守墓验尸，0 LLM 请求）"]) --> W1

    subgraph W1["波次 1 · NIGHT_PENDING（同快照严格隔离并发）"]
        direction TB
        G["守卫守护"]
        D["摄梦人梦游"]
        WC["主狼队夜聊 -> 定刀"]
        S["预言家查验"]
        GG["石像鬼独狼探牌（未接刀前隔离）"]
    end

    W1 -->|"狼刀 tonightVictim 落位"| W2

    subgraph W2["波次 2 · NIGHT_POST_WOLF（互相隔离并发）"]
        direction TB
        BW["狼美人魅惑"]
        WI["女巫解药 / 毒药"]
    end

    W2 --> Dawn(["DAWN_SETTLE · 统一结算守救同归 / 梦死 / 夜间殉情 / 胜负"])
```

### 三档提示词风格

| 风格 | 注入内容 | 裁剪策略 | 适用场景 |
| :--- | :--- | :--- | :--- |
| **引导式**（默认） | 规则 + 板子 + 身份打法 + 完整读人框架 + 狼队战术与风向卡 | 无裁剪 | 稳定竞技体验，新手与强推盘局首选 |
| **自由式** | 规则 + 板子 + 术语 + 私有信息 + 精简【核对事实】硬判据 | 去掉打法倾向与战术模板 | 检验大模型原生博弈性格，token 降半 |
| **搜索式**（实验） | 仅版型构成与胜负底线 + 【核对事实】 | 规则与打法交由模型自查/联网 | 支持豆包 / 千问 / 混元 / 智谱内置联网搜索 |

<details>
<summary><b>📖 展开查看：狼人杀规则细节、防剧透边界与工程设计</b></summary>

1. **新角色关键机制**：
   - **骑士**：白天讨论发言期间可执行一次性决斗；命中狼人则对方直接出局并立刻入夜，命中好人则骑士以死谢罪且白天继续。
   - **白狼王**：白天或竞选发言期间自爆可强带一名在场玩家（被带者无遗言且不可开枪）；竞选期爆带人直接吞掉/作废警徽。
   - **石像鬼**：其余狼队友全灭前不入主狼群、不知晓队友名单也不参与狼队夜聊定刀，每晚查验具体底牌；其余狼全灭后接刀入群。
   - **守墓人**：第 2 夜起入夜由状态机直接生成前一日被放逐者的阵营验尸结果，不消耗额外模型请求。
   - **摄梦人**：每夜梦游一名玩家使其夜间免疫狼刀与毒药；连续两夜梦同一人将致其梦死（`DREAM_KILL`）；摄梦人夜间出局时梦游目标连带殉情（`DREAM_LINK`）。
   - **狼美人**：不可自魅或连续两夜魅惑同一人；除主动自爆与被女巫毒死外，出局时被魅惑者一同殉情（`CHARM_LINK`）。
2. **警长与竞选细节**：
   - 第 1 天先上警竞选与投票再公布昨夜死讯；竞选发言起始位与顺/逆时针方向随机抽取。
   - 退水者在警长首轮选举无投票权，但平票 PK 轮照常拥有投票权。
   - 普通狼人竞选单爆顺延警徽、双爆吞警徽；竞选发言与 PK 发言被爆各记一次。
3. **跨天推理不幻觉（三大公共/私有事实模块）**：
   - **跨天台账（`PublicLedger`）**：从公开消息中跨天累积声称身份、报验人、口头票向与实际投票对账。
   - **每轮记录板（`RoundBoard`）**：直接对齐本轮发言顺序与「已说 / 末置位」进度，防止模型替还没发言的人总结。
   - **昨夜判断回看（`ownNightBrief`）**：只按本人 `audience` 捞回近两夜私有思考依据，解决夜里推出真相、白天又投错人的割裂。
4. **防剧透与侧信道隔离（`WerewolfLiveMapping`）**：
   - 参与局夜里顶栏恒定显示「夜间进行中」（仅本人处于行动阶段时显示阶段名），夜间超时提示隐去座位号与姓名，面板隐藏夜间按座位耗时与超时计数。
   - 所有私有信息（预言家验人本与座位徽标、石像鬼查牌本、守墓验尸、摄梦/狼美私密笔记、女巫药水本、守卫守护本）严格仅对本人视角下发，思考气泡开关仅放行「内容」而绝不放行夜间隐藏行动者高亮。
5. **思考气泡与超时保护**：
   - 夜间并发与多人并行决策共享 `thinkingOwner` 互斥锁（`claimThinking` / `clearLiveAndRelease`），杜绝单气泡在多个并发座位间跳动；支持快速（30s）/ 标准（60s）/ 宽松（120s）/ 不限四档时限、一键「催一下」带着已有思路提前收尾，以及同一座位连续两次超时自动关停思考。
6. **存档、换人与复盘演出**：
   - 快照协议已演进至 **v27**（兼容旧档解码）；支持对局暂停后**局中热换人**（即使原绑定好友已被删除），支持逐条时间线复盘演出与 `.wwg` 整局导入导出。

</details>

---

## 🕵️ AI 谁是卧底

独立桌面博弈模块（`feature:undercover` + `ui:undercover`），支持 **4–12 人** 同桌推理：

- **身份与词库**：支持「平民 + 卧底」以及可选「白板」角色；内置 **80 组词对**，覆盖日常好物、美食饮品、文娱职场、自然科技 4 大分类，并支持自定义词组。
- **完整对局流程**：开局探活锁座 → 随机顺序轮流描述（`DESCRIBE`）→ 全员放逐投票（`VOTE`）→ 平票 PK（`TIE_PK_DESCRIBE` / `TIE_PK_VOTE`）→ 触发条件满足时的白板爆词反杀（`WHITEBOARD_GUESS`）。
- **双轨 GM 裁定**：默认引导选用轻量小模型担任 GM 进行语义违规与消极描述纠偏；若未指定 GM 模型，则自动无缝降级为本地正则规则校验。
- **独立持久化**：完整对局状态保存于 `undercover.db`（`version = 1`），支持进行中续玩与局后底牌/票型/发言审计复盘。

---

## 🕰️ AI 血染钟楼

独立社交推理引擎与牌桌模块（`feature:clocktower` + `ui:clocktower`），基于纯客户端状态机推进夜醒、说书人结算、私聊与广场公投：

- **四大剧本**：内置 **暗流涌动（Trouble Brewing）**、**黯月初升（Bad Moon Rising）**、**梦陨春宵（Sects & Violets）** 以及精选混编 **群星混典（All-Stars Mix）**。
- **多样游玩视角**：支持**人类玩家参战**、**纯 AI 观战**与**玩家扮演说书人**（自主发牌/调整魔典与裁定信息），并支持实时落库与中途中断续玩、局内热换人。
- **贴近面杀的昼夜机制**：首夜/他夜信息与技能并发结算、白天自由多轮私聊（含 2 人单聊与双方同意邀约第 3 人小聚）、广场点名接麦发言、猎手开枪、顺时针处决投票与魔典复盘。

> [!NOTE]
> **《血染钟楼》版权与归属声明**：《血染钟楼》（英文原名 *Blood on the Clocktower*，中国大陆官方中文版译名《染·钟楼谜团》）由 **Steven Medway** 设计，版权及商标权归海外版权方 **The Pandemonium Institute（TPI）** 所有；中国大陆地区官方中文正版由 **集石桌游（Gstone）** 与 **The Pandemonium Institute** 联合出品发行。本项目为爱好者制作的开源、非商业 AI 对局练习与技术演示实现，与上述版权方及出版商无官方隶属或授权关系，仓库内不包含任何官方原版美术资产。

---

## 🎭 Live2D 与 VRM 3D 形象

1:1 对话页与狼人杀桌游支持统一的角色形象舞台（基于 WebView 全离线同源拦截，阻断一切外网资源请求），同时兼容 **Live2D（2D 骨骼）** 与 **VRM（3D 骨骼，VRM 0.x / 1.0）**，支持 AI 回复情绪标签驱动差分表情、说话口型同步、头身待机动作、点击注视及半身预览自动抓拍。

- **直接导入或社区下载 `.vrm`（无需 Fork / 重编译）**：在 1:1 聊天顶栏或创建/编辑智能体页打开「选择角色形象」，可直接点 **「社区下载」**（一键拉取开源示例 / 粘贴社区 `.vrm` 或 `.zip` HTTPS 直链 / 跳转 VRoid Hub 与 BOOTH）或点 **「导入 .vrm/.zip」** 从手机导入 `.vrm` 或 BOOTH 常见的 `.zip` 模型压缩包（自动解压识别其中的 `.vrm`、解析名称与作者并保存至应用私有目录，由 Three.js + `@pixiv/three-vrm` MIT 开源引擎离线驱动，**即使未配置 Live2D Cubism Core 也可直接使用**）。

> [!IMPORTANT]
> **Live2D Cubism Core 许可说明**：受 Live2D 官方专有软件许可协议约束，源码仓库**不包含** `live2dcubismcore.min.js`。直接拉取仓库编译时应用仍可正常构建与运行：Live2D 皮套会自动隐藏，而 VRM 3D 渲染与本地 `.vrm` 导入功能开箱即用；如需同时启用 Live2D 渲染，请按 [core/live2d/src/main/assets/live2d/core/README.md](core/live2d/src/main/assets/live2d/core/README.md) 从官网下载 Cubism SDK for Web 后接入本机路径。

<details>
<summary><b>🧩 Fork 开发者指南：内置自定义 Live2D 模型 & VRM 表情映射说明</b></summary>

1. **导出要求**：使用 **Live2D Cubism 3 / 4 / 5** 导出的模型包（含 `.model3.json`、`.moc3` 与贴图文件夹；不支持老版 Cubism 2 `.moc`）。仅支持编译期随 APK 打包内置，**不提供运行期 App 内本地导入 Live2D 模型的入口**（遵循 Live2D 专有许可边界）。
2. **路径与命名支持**：支持中文、日文、空格及常规字符的文件夹名与文件名（仅禁止 `..`、前导 `/`、`\`、`://`、`?`、`#` 等不安全路径片段）。
3. **放入模型目录（二选一，直接打包即可生效）**：
   - **方式 A（推荐，直接放到仓库根目录的 `art/live2d/`）**：将导出的完整模型文件夹直接放入 `art/live2d/`（例如 `art/live2d/椿/`、`art/live2d/March 7th/`）。Gradle 构建任务 `syncArtLive2dModels` 会自动识别同时包含 `*.model3.json` 与 `*.moc3` 的目录（支持最多 5 层嵌套目录），仅提取运行期文件（`.model3.json`、`.moc3`、贴图、`.physics3.json`、`.cdi3.json`、`.exp3.json`、`.motion3.json`、`skin.json`），自动过滤 `.cmo3`、`.psd`、`Thumbs.db`、`.vtube.json` 等无关或工程源文件，并**自动将超过 2048px（4K/8K）的 PNG/JPG 贴图等比降至 2K（≤ 2048px）**，大幅降低手机 WebGL 显存占用与 APK 体积。
   - **方式 B（放入模块内置资产目录）**：将模型文件夹复制到 `core/live2d/src/main/assets/live2d/` 下（深度 1–5 层，避开 `core/` 与 `lib/`），例如：
   ```text
   art/live2d/mychar/   # 或 core/live2d/src/main/assets/live2d/model_mychar/
   ├── mychar.model3.json
   ├── mychar.moc3
   ├── mychar.2048/
   │   └── texture_00.png
   ├── preview.png          # 可选：缺失时选皮套面板会自动抓拍半身透明预览图
   └── skin.json            # 可选：不写也会自动扫描识别，用于自定义名称、分类、副标题与标签
   ```
   可选 `skin.json`（或统一登记在 [core/live2d/src/main/assets/live2d/skins.json](core/live2d/src/main/assets/live2d/skins.json)）格式示例：
   ```json
   {
     "id": "mychar",
     "name": "我的自定义角色",
     "modelPath": "mychar/mychar.model3.json",
     "category": "自定义",
     "subtitle": "一句话介绍",
     "tags": ["标签1", "标签2"],
     "default": false
   }
   ```
4. **表情与参数驱动（`F01`–`F12`）**：
   - 若模型自带 `.exp3.json` 表情文件并命名为 `F01`–`F12`，引擎会直接触发对应表情文件；若无 `.exp3.json`，[player.html](core/live2d/src/main/assets/live2d/player.html) 会自动通过标准 Cubism 参数（`ParamAngleX/Y/Z`、`ParamBodyAngleX/Y/Z`、`ParamBreath`、`ParamMouthOpenY`、`ParamMouthForm`、`ParamEyeLOpen/ROpen`、`ParamEyeLSmile/RSmile`、`ParamBrowLY/RY/LAngle/RAngle`、`ParamEyeBallX/Y`）进行程序化差分驱动。

   | 表情码 | 对应语义情绪 | 表情码 | 对应语义情绪 |
   | :---: | :--- | :---: | :--- |
   | `F01` | 平静 (`NEUTRAL`) | `F07` | 害羞 (`SHY`) |
   | `F02` | 惊讶 (`SURPRISED`) | `F08` | 为难 (`TROUBLED`) |
   | `F03` | 生气 (`ANGRY`) | `F09` | 专注 (`FOCUSED`) |
   | `F04` | 难过 (`SAD`) | `F10` | 好奇 (`CURIOUS`) |
   | `F05` | 开心 (`HAPPY`) | `F11` | 犯困 (`SLEEPY`) |
   | `F06` | 疑惑 (`CONFUSED`) | `F12` | 得意 (`PROUD`) |

</details>

<details>
<summary><b>🤖 AI Agent / Harness 一键导入自定义 Live2D 皮套提示词（可复制）</b></summary>

将下方提示词与你的 Live2D 模型目录路径一起发给任意 Coding Agent（如 Antigravity、Claude Code、Cursor、Codex、Gemini CLI 等），即可按仓库当前模块化结构安全完成检验、配置与构建验证：

````markdown
请帮我把自定义 Live2D 模型皮套正确导入当前 Android 仓库（RoundTable AI / AIFriend）。我的模型目录位于：<填写你的 Live2D 模型目录绝对路径，例如 D:\Models\mychar>。

请严格按以下规范执行，不要破坏现有架构与许可边界：

### 1. 先检查目标模块与模型格式
- Live2D 相关逻辑与资产位于独立模块中：
  - `:core:avatar`：通用模型契约与目录扫描路由（`core/avatar/src/main/java/com/core/avatar/AvatarCatalog.kt`、`AvatarModels.kt`）
  - `:core:live2d`：Live2D 引擎、播放器与内置模型（`core/live2d/src/main/assets/live2d/`、`Live2DAvatarProvider.kt`、`player.html`、`skins.json`）
- 检查模型包是否为 **Live2D Cubism 3 / 4 / 5** 导出结果（必须包含 `*.model3.json` 与 `*.moc3`）：
  - 若仅为老版 Cubism 2 `.moc`（无 `.moc3` 与 `.model3.json`），直接告知不支持并停止。

### 2. 校验、规范并放入 `art/live2d/` 或 `:core:live2d`
1. **文件引用校验**：检查 `.model3.json` 中的 `FileReferences`（`Moc`、`Textures`、`Physics`、`Pose`、`Expressions` 等相对路径）在本地均真实存在，无大小写不一致或缺失文件。
2. **安全路径检查（必检）**：`core/live2d/src/main/assets/live2d/player.html` 与 `Live2DAvatarProvider` 仅放行安全相对路径（禁止 `..`、前导 `/`、`\`、`://`、`?`、`#` 与控制字符，且必须以 `.model3.json` 结尾；支持中文、日文与空格）。
   - 将模型目录放到 `art/live2d/<model_dir>/`（构建期 `syncArtLive2dModels` 会自动提取运行期必需文件并过滤 `.cmo3`/`.psd`/`Thumbs.db`/`.vtube.json`）或 `core/live2d/src/main/assets/live2d/<model_dir>/`（深度 1–3 层，避开保留目录 `core/` 与 `lib/`）。
3. **登记元数据**：在模型目录下创建 `<model_id>/skin.json`（或确认写入 `core/live2d/src/main/assets/live2d/skins.json` 且不与已有 `id`/`modelPath` 冲突），字段结构如下：
   ```json
   {
     "id": "<唯一ASCII标识>",
     "name": "<界面展示名称>",
     "modelPath": "<model_id>/<file>.model3.json",
     "category": "自定义",
     "subtitle": "<简短介绍>",
     "tags": ["标签1", "标签2"],
     "default": false
   }
   ```
   - 若目录下自带 `preview.png`/`preview.webp`/`preview.jpg`/`icon.png`，目录扫描会自动识别；若缺失，App 运行时会自动抓取半身预览图。
   - 若模型自带表情文件，将 12 种语义情绪对应 `.exp3.json` 命名为 `F01`–`F12`（可选；无文件时 `player.html` 会自动走 Cubism 4 标准参数程序化表情）。
4. **Live2D Core 运行时检查（许可红线）**：
   - 检查 `core/live2d/src/main/assets/live2d/core/live2dcubismcore.min.js` 是否存在，或 `local.properties` / 环境变量中是否配置了 `LIVE2D_CORE_JS`。
   - **绝不提交** `live2dcubismcore.min.js` 到 Git（受 Live2D 专有协议约束，已在 `.gitignore` 中忽略）；若本地缺失，构建仍可成功，但需提醒用户从 `https://www.live2d.com/sdk/download/web/` 下载 Cubism SDK for Web 后按 `core/live2d/src/main/assets/live2d/core/README.md` 放入本地路径才能渲染 Live2D。

### 3. 修改红线与最终验证
- **禁止改动**：不要为单个皮套修改 `player.html` 里的顶点/骨骼/相机特化逻辑；不要修改数据库字段 `Friend.live2dSkinId`；不要提交 `local.properties`、密钥、`*.apk` 或 `live2dcubismcore.min.js`。
- **执行验证**：检查 `core/live2d/src/main/assets/live2d/` 下无非法字符路径与断链引用，并运行：
  `./gradlew :core:avatar:testDebugUnitTest :core:live2d:testDebugUnitTest :app:assembleDebug --console=plain`
- 输出结果中需明确列出新增/修改的文件路径、`.model3.json` 引用校验结果、是否检测到本机 `live2dcubismcore.min.js`，以及 Gradle 单测与构建命令的实际结果。
````

</details>

---

## 🔌 模型与朗读生态

<details>
<summary><b>📡 展开查看：13 家对话平台、深度思考控制与联网搜索参数对照</b></summary>

### 对话服务商兼容性（`core:ai/entity/OpenAICompatibleAI.kt`）

| 服务商 | 对话接口基址 | 模型列表与过滤策略 |
| :--- | :--- | :--- |
| DeepSeek | `api.deepseek.com` | `GET /models`，直接可用 |
| 豆包（火山方舟） | `ark.cn-beijing.volces.com/api/v3` | 过滤 `chat/completions`、非 Retiring、`doubao-` 前缀；默认 `doubao-seed-evolving` |
| 智谱清言 | `open.bigmodel.cn/api/paas/v4` | `glm-` 前缀过滤 |
| Kimi | `api.moonshot.cn/v1` | `GET /v1/models`，直接可用 |
| 通义千问 | `dashscope.aliyuncs.com/compatible-mode/v1` | 排除向量 / 重排 / 语音 / 图像 / 翻译，保留 `qwen` 对话模型 |
| 混元 | `tokenhub.tencentmaas.com/v1` | `hy` 前缀过滤 |
| MiniMax | `api.minimaxi.com/v1` | `GET /v1/models`（M3.1-Flash 恒定思考） |
| 小米 MiMo | `api.xiaomimimo.com/v1` | `mimo` 前缀过滤 |
| 星火 | `spark-api-open.xf-yun.com/x2` | 固定可用 `x1` |
| Gemini | `generativelanguage.googleapis.com/v1beta/openai` | 官方 OpenAI 兼容层，排除非对话多媒体端点模型 |
| 硅基流动（聚合） | `api.siliconflow.cn/v1` | 单 Key 多模型 + 实时价位查询 |
| OpenRouter（聚合） | `openrouter.ai/api/v1` | 自带实时 `pricing` 字段 |
| 自定义 OpenAI 兼容 | 用户自填 | 适配 Ollama 等任意本地/自建网关（本地回环放行 HTTP，其余强制 HTTPS） |

### 深度思考开关 & 联网搜索参数

- **关闭深度思考**：DeepSeek / 豆包 / Kimi / 混元 / 小米 / 智谱 GLM-4 使用 `thinking: {"type":"disabled"}`；通义千问使用 `enable_thinking: false`；智谱 GLM-5 降档为 `reasoning_effort: "low"`；MiniMax 恒定思考不支持关闭参数。
- **联网搜索开关**：仅在模型声明 `supportsWebSearch = true` 且用户选择「搜索式」策略时开启——豆包 `web_search_options: {}`、千问 `enable_search: true`、混元 `enable_web_search: true`、智谱 `tools: [{type:"web_search", ...}]`；不支持厂商绝不伪造下发。

</details>

<details>
<summary><b>🎙️ 展开查看：云端 TTS 协议、厂商额度查询与数据持久化架构</b></summary>

### 云端朗读协议（独立 `tts_*` 凭证）

| 服务 | 协议与端点 | 关键实现细节 |
| :--- | :--- | :--- |
| MiniMax | `POST {baseUrl}/t2a_v2` | 非流式 JSON，解码 hex mp3 |
| 科大讯飞 | `wss://tts-api.xfyun.cn/v2/tts` | WebSocket 流式 + HMAC-SHA256，使用 `aue=raw` 防止多帧头杂音 |
| 火山引擎 | `POST {baseUrl}/api/v3/tts/unidirectional` | HTTP Chunked JSON 帧解析，兼容新旧两套鉴权请求头自动回退 |
| 阿里百炼 | `POST {baseUrl}/api/v1/services/audio/tts/SpeechSynthesizer` | 合成返回音频 URL 后下载播放 |
| 腾讯云 | `POST tts.tencentcloudapi.com` | TC3-HMAC-SHA256 签名，Base64 音频解码 |

### 厂商余量与模型开通查询（`core:repository/balance/BalanceQuery.kt`）

- 支持 **DeepSeek**、**Kimi**、**MiniMax**、**智谱清言**、**硅基流动**、**OpenRouter** 余额/周期限额直查；
- 支持 **火山方舟** 使用 AK/SK（纯 Kotlin 手写 SHA-256 / HMAC，保障纯 JVM 单测可运行）查询控制台模型开通状态；
- 明确区分「厂商未开放余额接口」与「凭证异常/查询失败」。

### 数据存储与上下文裁剪

- **上下文裁剪（`ContextBudget`）**：1:1、聊天室、狼人杀统一按默认 6000 估算 token（CJK ≈ 1 token/字，其它 ≈ 0.25 token/字）从最新消息截断，至少保留最近 6 条。
- **本地 SQLite（Room + KSP `2.3.6`）**：
  - `aifriend.db`（`version = 11`）：`friends` / `friend_messages` / `rooms` / `room_members` / `room_messages` / `profile`（支持全量 `v1 -> v11` 迁移）。
  - `werewolf.db`（`version = 2`）：整局 JSON 快照（`WerewolfSnapshot v27`）。
  - `undercover.db`（`version = 1`）：谁是卧底对局快照与历史记录。
  - **DataStore**：仅保存加密后的厂商 Key、TTS 凭证、狼人杀节奏偏好与自定义提示词。

</details>

---

## 🏗️ 架构与模块

项目共 **22 个 Gradle 模块**，整体按 **`app` → `feature` → `ui` → `core`** 四层组织（依赖关系严格按各模块真实 `build.gradle.kts` 绘制）：

```mermaid
flowchart TB
    subgraph LAYER_APP["1. App 层 · 宿主入口与全局装配"]
        APP["app · 单 Activity 宿主 / 清单 / 签名打包"]
    end

    subgraph LAYER_FEATURE["2. Feature 层 · 业务状态机与规则引擎"]
        direction TB
        FH["feature:home · 首页聚合 & 全局路由中心"]
        subgraph FEAT_CHAT["社交对话线"]
            FA["feature:agent · 1:1 智能体 / 探活"]
            FR["feature:room · 多 AI 聊天室 / 纪要"]
        end
        subgraph FEAT_GAME["AI 桌游引擎线"]
            FW["feature:werewolf · 狼人杀引擎"]
            FU["feature:undercover · 谁是卧底引擎"]
            FC["feature:clocktower · 血染钟楼引擎"]
        end
        FH --> FA & FR & FW & FU & FC
    end

    subgraph LAYER_UI["3. UI 层 · Compose 界面与共享组件"]
        direction TB
        subgraph UI_PAGES["业务界面"]
            UH["ui:home"]
            UA["ui:agent · 形象舞台 / 裁剪"]
            UR["ui:room"]
            UW["ui:werewolf"]
            UU["ui:undercover"]
            UT["ui:clocktower"]
        end
        UC["ui:common · Atelier / Starry 主题 / 头像 / Markdown / 桌游共用 UI"]
        UH --> UA & UR
        UH & UA & UR & UW & UU & UT --> UC
    end

    subgraph LAYER_CORE["4. Core 层 · 领域底座、基础设施与运行时"]
        direction TB
        subgraph CORE_DOMAIN["能力与运行时模块"]
            CTAB["core:table · 桌游并发窗口 / 节拍底座"]
            CAI["core:ai · 统一 IAI / 预算 / 价位"]
            CTTS["core:tts · 多引擎语音队列"]
            CPER["core:persona · 56 人格库"]
            CL2D["core:live2d · Live2D Web 运行时"]
            CVRM["core:vrm · VRM 3D 引擎"]
        end
        subgraph CORE_BASE["存储 / 形象契约 / 公共 / 网络叶子"]
            CREPO["core:repository · Room / DataStore"]
            CCOM["core:common · 基类 / 事件 / 网络诊断"]
            CAVA["core:avatar · 形象目录 & SPI"]
            CNET["core:network · Ktor / 日志脱敏"]
        end
        CTAB --> CAI & CCOM
        CL2D -. ServiceLoader .-> CAVA
        CVRM -. ServiceLoader .-> CAVA
        CAI --> CREPO & CCOM & CNET
        CTTS --> CREPO & CNET
        CREPO --> CNET
        CCOM --> CNET
    end

    %% App 层跨层组装依赖
    APP --> FH
    APP --> CCOM & CREPO & CAVA & CL2D & CVRM

    %% Feature -> UI 层（含 feature:home 路由引用）
    FH --> UH & UA & UR & UC
    FA --> UA & UC
    FR --> UR & UC
    FW --> UW
    FU --> UU
    FC --> UT

    %% Feature -> Core 层能力依赖
    FH --> CAI & CCOM & CREPO & CTTS
    FA --> CAI & CCOM & CREPO & CTTS & CNET & CPER & CAVA
    FR --> CAI & CCOM & CREPO
    FW --> CTAB & CAI & CCOM & CREPO & CTTS & CAVA
    FU --> CTAB & CAI & CREPO & CTTS
    FC --> CTAB & CAI & CREPO & CTTS & CAVA

    %% UI -> Core 层（仅 ui:common 依赖形象接口；ui:agent 存在跨层直连）
    UC --> CAVA
    UA --> CAI & CCOM & CPER & CAVA
```

### 四层职责与依赖清单

| 层级 | 模块 | 核心内容 | 直接依赖模块 |
| :--- | :--- | :--- | :--- |
| **App 层** | `app` | 单 Activity 宿主、`AndroidManifest`、主题承载与签名打包 | `feature:home`、`core:{common, repository, avatar, live2d, vrm}` |
| **Feature 层** | `feature:home` | 首页列表聚合、搜索/置顶/删除、应用全局路由入口 | `feature:{agent, room, werewolf, undercover, clocktower}`、`ui:{home, agent, room, common}`、`core:{ai, common, repository, tts}` |
| | `feature:agent` | 1:1 对话流、智能体创建/编辑、批量生成与模型探活 | `ui:{agent, common}`、`core:{ai, avatar, common, network, persona, repository, tts}` |
| | `feature:room` | 多 AI 随机串行讨论、`@` 定向、滚动共享纪要 | `ui:{room, common}`、`core:{ai, common, repository}` |
| | `feature:werewolf` | 狼人杀状态机、14 套板子、防剧透、`.wwg` 导入导出 | `ui:werewolf`、`core:{table, ai, avatar, common, repository, tts}` |
| | `feature:undercover` | 谁是卧底状态机、80 组词库、双轨 GM 裁判与复盘 | `ui:undercover`、`core:{table, ai, repository, tts}` |
| | `feature:clocktower` | 血染钟楼四大剧本、说书人模式、并发私聊/夜醒与实时落库 | `ui:clocktower`、`core:{table, ai, avatar, repository, tts}` |
| **UI 层** | `ui:common` | Atelier / Starry 双主题、`UIAvatar`、Markdown、桌游共用弹窗与滚动组件 | `core:avatar` |
| | `ui:home` | 首页卡片页、桌游聚合入口、全局设置与模型配置页 | `ui:{common, agent, room}` |
| | `ui:agent` | 1:1 聊天页、头像手势裁剪、形象选择、API 探活面板 | `ui:common`、`core:{ai, avatar, common, persona}` |
| | `ui:room` / `werewolf` / `undercover` / `clocktower` | 对应业务线 Compose 界面、牌桌渲染、思考气泡与复盘时间线 | 仅依赖 `ui:common` |
| **Core 层** | `core:table` | 桌游共用的并发滑窗（`windowedAsync`）、防超时与「催一下」节拍底座 | `core:{ai, common}` |
| | `core:ai` | 多厂商统一 `IAI` 协议、思考预算与价位目录 | `core:{repository, common, network}` |
| | `core:tts` | 5 家云端多音色语音队列与文本清洗 | `core:{repository, network}` |
| | `core:repository` / `common` | Room 数据库与 DataStore 存储；状态基类、网络诊断 | `core:network` |
| | `core:live2d` / `vrm` | Live2D WebView 运行时与内置模型；VRM 3D 引擎与 ZIP 导入 | `core:avatar`（`ServiceLoader` 实现） |
| | `core:avatar` / `persona` / `network` | 形象 SPI 契约、56 人格纯 Kotlin 库、Ktor 客户端与脱敏日志（纯叶子） | 无内部模块依赖 |

> [!NOTE]
> **架构合理性观察（基于真实 Gradle 依赖）**：
> 1. **桌游线分层最纯粹**：`feature:{werewolf, undercover, clocktower}` 统一通过 `core:table` 复用并发与节拍能力，而对应的 `ui:{werewolf, undercover, clocktower}`（及 `ui:room`）全部严格只依赖 `ui:common`，展示层零业务/网络耦合。
> 2. **`feature:home` 承担了过重的总路由职责**：`app` 当前未直连其他业务模块，而是通过 `feature:home` 横向拉起其余 5 个 `feature:*` 与 3 个 `ui:*`；后续如拆分为独立导航层，可进一步解除同层 `feature` 间耦合。
> 3. **局部跨层依赖待收敛**：`ui:agent` 目前直连了 `core:{ai, persona, common}`，`feature:{agent, room, home}` 也直接引入了 `ui:common` 或 `core:network`，后续可通过在 `feature` 暴露纯 UI 状态模型将其收敛回单向依赖。

---

## 🚀 构建与测试

- **工具链**：Gradle toolchain 目标为 **JDK 21**（配置见 `gradle/gradle-daemon-jvm.properties`），`minSdk = 24`，`targetSdk = 36`，Android SDK 路径由本地 `local.properties` 提供。
- **Live2D 运行时（可选）**：如需打包启用 Live2D 的 APK，需先按 [core/live2d/src/main/assets/live2d/core/README.md](core/live2d/src/main/assets/live2d/core/README.md) 放置 `live2dcubismcore.min.js`，或在 `local.properties` 中设置 `LIVE2D_CORE_JS=...`。不配置亦可正常编译并通过全部测试，且 **VRM 3D 本地模型导入不依赖 Cubism Core，可直接运行**。
- **签名打包**：在已 `.gitignore` 忽略的 `local.properties` 中填入 `RELEASE_STORE_FILE`、`RELEASE_KEY_ALIAS`、`RELEASE_STORE_PASSWORD`、`RELEASE_KEY_PASSWORD`，即可执行 `./gradlew :app:assembleRelease` 生成已签名 Release APK。

```bash
# 构建 Debug / Release APK
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease

# 运行全量单元测试（共 168 个测试套件、1314 条用例）
./gradlew testDebugUnitTest
```

---

## 🗺️ 已知限制与待办

- **模型与对话**：编辑好友暂不支持直接更换厂商/模型；1:1 对话目前采用滑动窗口裁剪，长期摘要记忆待与聊天室共享纪要对齐；图像裁剪暂未处理相机 EXIF 旋转与自由旋转手势。
- **厂商兼容**：豆包 `/models` 含未开通模型（调用需自行在控制台开通）；Gemini 需具备对应网络环境与额度；星火仅支持 `x1`；智谱 GLM-5 最低仅支持 `low` 档思考而 MiniMax 恒定思考。
- **桌游扩展**：狼人杀支持更多复杂角色（如盗贼、丘比特等）的扩展接口；应用内 STT 因国行设备普遍缺少系统 `RecognitionService` 暂已隐藏并移除 `RECORD_AUDIO` 权限，后续计划支持「录音 + 多模态模型转写」。

---

## 🔗 友链

- [LINUX DO](https://linux.do/)

---

## 📄 开源协议与第三方声明

- 本项目主体代码基于 [Apache License 2.0](LICENSE) 协议开源。
- **《血染钟楼》（*Blood on the Clocktower* / 官方中文名《染·钟楼谜团》）**：由 **Steven Medway** 设计，海外版权方为 **The Pandemonium Institute（TPI）**，中国大陆地区官方中文正版由 **集石桌游（Gstone）** 与 **The Pandemonium Institute** 联合出品发行；本应用内置规则引擎仅用于非商业同人学习与技术演示，不享有官方授权亦不代表任何版权方立场。
- Live2D Cubism SDK Core、PixiJS、`pixi-live2d-display`、Three.js、`@pixiv/three-vrm` 及内置模型归属详见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)（应用内「设置 → 关于与许可 → 第三方许可与声明」亦可查看）。
