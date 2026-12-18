# Mechanician Combat 双端协作与交接总则（AGENTS.md）

> 适用对象：本地 **Codex** 与网页桥接端 **Gemini**（共享仓库 `D:\codex\mod\rebuild`）
> 当前维护目标：Minecraft 1.21.1 · NeoForge（`neoforge-port/`）

---

## 1. 不可违背的红线

1. **单端维护边界：** 当前仅修改 `neoforge-port/`；**禁止改动**冻结在 `r1506` 的 Fabric 端 `mod/`，直至用户明确恢复双端维护。
2. **保留工作区现状：** 仓库包含大量未提交迭代改动，**禁止**执行 `git reset --hard`、`git checkout --`、全仓清理或覆盖式合并；修改源码必须使用精准补丁。
3. **禁止擅自提交或推送：** 未经用户明确要求，不执行 `git commit` 或 `git push`。
4. **实事求是标记状态：**
   - 不可把“源码已修改”写成“已构建 / 已部署”。只有实际执行构建、部署与校验脚本后，才能标记对应状态。
   - 视觉表现、槽位对齐、点击手感与游戏内联动效果必须由用户启动测试端人工验收，Agent 不得代为标为通过。
5. **测试版交付规范：** 交付新的测试端版本前，必须递增 `neoforge-port/src/main/java/com/tk/gun/TkGun.java` 中的 `BUILD` 版本号，备份上一版测试 JAR 至测试端 `mods\.mod-backups\`，并运行 `tools\verify-artifact.ps1` 与 `tools\check-runtime-health.ps1`。
6. **路径与环境：** 用户环境为中文 Windows + PowerShell，含中文或空格的路径必须使用 `-LiteralPath` 或单引号包裹。
7. **发布门槛：** 新增玩法扩张受 `ACCEPTANCE_MATRIX.md` 约束；未通过矩阵验收前以稳定与修复为先。

---

## 2. 外部非工作区资源与双端分工

本项目的原始美术与音频源素材（`.bbmodel` / `.ase` / `.psd` / `.png` / `.ogg` 等）由用户提供并存放于**工作区外目录**（常见为 `D:\Download\USER\work\AModel\机械师装备` 或用户临时指定路径）。

| 角色 | 职责范围 | 典型动作 |
| :--- | :--- | :--- |
| **用户** | 提供原始素材、下达玩法/视觉需求、实机验收 | 放入非工作区源文件、触发“接棒”、进游戏确认视觉与手感 |
| **Codex（本机）** | 外部资产导入导出、本地工具链、构建部署与机器校验 | 读取非工作区源文件 → 导出 `.geo.json` / `.animation.json` / `.png` / `.ogg` 至 `neoforge-port/src/main/resources/assets/mechaniciancombat/` → 探测关键像素/骨骼/时长并填写导出回执 → 运行 `build-neoforge.ps1`、部署测试端、`verify-artifact.ps1`、`check-runtime-health.ps1` |
| **Gemini（桥接）** | 方案设计、代码审查、仓库内逻辑补丁、像素画试产 | 读取源码与 Codex 导出的运行时资源/回执 → 编写 Java/lang/JSON 补丁 → 在独立工作区 `D:\codex\mod\pixel_art_workspace\outputs\` 试产像素画原型 → 整理交接棒与验收清单 |

> **像素画工作区边界：** `D:\codex\mod\pixel_art_workspace\outputs\` 仅用于试产与评审；只有经用户明确认可后，才由 Codex 复核规格（16×16、0/255 Alpha、UV/色板）并导入 `neoforge-port/src/main/resources/`。

---

## 3. 标准接力流水线与单文件接力棒

目标流程固定为：

```text
用户指令 → Codex 生成接力棒 → Gemini 修改/审查
         → Codex 构建部署与机器校验 → 用户测试
```

双方以仓库内的单一动态文件作为当前任务接力棒：

```text
D:\codex\mod\rebuild\handoff\ACTIVE_HANDOFF.md
```

### 3.1 每次用户发布可执行指令时的路由

1. **Codex 先读取并分类指令**，分类完成前不直接修改项目源码。
2. **源码补丁、逻辑修复、UI、审查、方案设计、像素画试产**：
   - Codex 将用户原始指令、目标、限制、相关文件、验收项写入 `ACTIVE_HANDOFF.md`；
   - 设置 `last_owner: codex`、`next_owner: gemini`、`status: queued`；
   - Gemini 接管期间，Codex 不编辑同一批文件、不构建未完成补丁。
3. **外部非工作区资产导出、日志排查、构建、部署、哈希与运行健康校验**：
   - 由 Codex 执行，在接力棒中设置 `next_owner: codex`、`status: in_progress`；
   - 如需 Gemini 先审查或改码，仍必须先走 Gemini 阶段。
4. **联合任务**：
   - 第一阶段由 Codex 生成接力棒并交给 Gemini；
   - Gemini 完成后设置 `last_owner: gemini`、`next_owner: codex`、`status: queued` 并回写源码/记录；
   - Codex 接棒后构建、部署、校验，再设置 `next_owner: user_test`、`status: waiting_verify`。
5. **纯咨询、状态查询、解释类消息**不自动建新任务；只有需要改码、审查或交付构建时才更新接力棒。

### 3.2 状态机与交接规则

| 阶段 | `last_owner` | `next_owner` | `status` | 写入内容 |
| :--- | :--- | :--- | :--- | :--- |
| Codex 派单 | `codex` | `gemini` | `queued` | 原始指令、目标、范围、文件、验收项 |
| Gemini 执行中 | `gemini` | `gemini` | `in_progress` | 已定位原因、计划修改的文件 |
| Gemini 回棒 | `gemini` | `codex` | `queued` | 修改文件、源码状态、验证情况、进一步动作 |
| Codex 构建部署 | `codex` | `codex` | `in_progress` | 构建命令、部署路径、校验进度 |
| 等待用户测试 | `codex` | `user_test` | `waiting_verify` | 版本、部署路径、哈希、人工测试清单 |
| 用户通过/关闭 | `user_test` | `user_test` | `done` | 测试结论与归档链接 |

强制规则：

1. **单一写者：** 只有 `next_owner` 指向的一方可以修改当前任务源码；另一方只读并等待回棒。
2. **禁止抢跑：** Gemini 尚未回棒时，Codex 不得把“源码已修改”写成“已构建”；构建/部署必须由 Codex 在 Gemini 阶段结束后实际执行。
3. **禁止自动提交：** 任何阶段都不得擅自 `git commit` / `git push`。
4. **每棒精简：** `ACTIVE_HANDOFF.md` 只保留当前任务，建议 50～90 行；阶段历史另存 `handoff/YYYY-MM-DD-<topic>.md`。
5. **模板：** `tools/templates/ACTIVE_HANDOFF.template.md` 为唯一标准模板。

### 3.3 收到“接棒”或 `1` 时的标准流程

1. 优先读取 `handoff/ACTIVE_HANDOFF.md` 与顶部 YAML 元数据。
2. `1` 指令还包括读取最新 Gemini 工作记录；不得把 `ACTIVE_HANDOFF.md` 或 Codex 生成的 `*-codex-bridge-status.md` 误判为 Gemini 历史工作记录。
3. 检查 `next_owner` 与 `status`：
   - `next_owner` 指向当前端（或用户附带明确新指令）时，直接按 `## 下一棒动作` 执行；
   - `next_owner: user_test` 且用户带回测试结果时，先记录结论，再生成下一棒交由 Gemini 或 Codex。
4. **`1` 默认包含 Codex 部署阶段**：当 `next_owner: codex` 且存在尚未构建部署的 Gemini 回棒/资产改动时，读取完记录后自动递增版本、运行构建、备份上一版测试 JAR、部署到测试端、执行 `verify-artifact.ps1` 与 `check-runtime-health.ps1`，再把接力棒切换为 `last_owner: codex`、`next_owner: user_test`、`status: waiting_verify`。
5. 若 `next_owner` 仍为 `gemini`、测试端正在运行、编译/归属冲突或没有可构建改动，不得强行部署；应汇报阻塞原因与下一步。
6. `1` 仅授权执行 Codex 的构建/部署/校验阶段，不授权修改 Gemini 所有权中的源码，也不授权 `git commit` / `git push`。
7. 本棒结束后，覆写更新 `ACTIVE_HANDOFF.md` 的元数据与正文，并按上表切换所有者和状态。
8. 历史归档命名：`handoff/YYYY-MM-DD-<topic>.md`；版本或架构基线变化时同步更新 `AGENT_HANDOFF.md`。

### 3.4 Codex 导出回执必填项（`## 导出回执`）
凡涉及读取非工作区源素材并导出/修改运行时资源时，Codex 必须在 `handoff/ACTIVE_HANDOFF.md` 中回填客观事实，避免桥接端盲猜：
- **GUI 贴图：** 画布尺寸、非透明有效 `bbox`、各 16×16 槽位内框左上角 `(x, y)`、按钮区域与视口范围。
- **模型 / 动画：** 运行时路径、新增或变更的骨骼名、定位器名、动画名及精确时长（秒 / tick）。
- **音效 / 物品贴图：** 声道数与采样率，或尺寸、色数、Alpha 与 `pixel_art_helper.py inspect` 读数。

---

## 4. 核心参考文档索引

- `AGENT_HANDOFF.md`：项目全貌、版本历史、目录结构、构建命令与模块索引。
- `ACCEPTANCE_MATRIX.md`：发布验收门槛与回归检查项。
- `TRIAGE_CARD.md`：CNFE、Mixin、启动崩溃与弹药守恒的首个排查卡。
- `OPENCHAMBER_PROJECT1_HANDOFF.md`：`r1388-r1505` 历史演进与重构决策。
- `handoff/ACTIVE_HANDOFF.md`：当前活跃任务接力棒（双方默认读写入口）。
