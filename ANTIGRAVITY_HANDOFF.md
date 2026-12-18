# Mechanician Combat 工作记录与交接文档（供反重力桌面端接管）

> **交接日期**：2026-12-17  
> **适用对象**：反重力桌面端（Antigravity Desktop）  
> **主仓库路径**：`D:\codex\mod\rebuild`（Git 分支 `main`，最近远端基准提交 `5412f54`，含大量未提交迭代）  
> **当前维护端**：Minecraft `1.21.1` · **NeoForge**（`neoforge-port/`）  
> **当前最新已部署版本**：`r1589-2026-12-17`（状态：`waiting_verify`，等待测试端实机验收）

---

## 1. 环境与关键路径总览

| 项 | 路径 / 值 | 说明 |
| :--- | :--- | :--- |
| 模组主源码（唯一维护端） | `D:\codex\mod\rebuild\neoforge-port\` | 当前所有改码与资源更新均落在此目录 |
| 冻结端（禁止改动） | `D:\codex\mod\rebuild\mod\` | Fabric 端已冻结在 `r1506`，未经用户明确恢复不得修改 |
| 测试端部署路径 | `D:\Game\mc\测试端\.minecraft\versions\1.21.1-neoforge\mods\MechanicianCombat-1.21.1-neoforge-r1589.jar` | 当前最新 JAR SHA-256：`5EF3CD041584D6893C13977ACAEC65C25DF1D2ACE776E8F6EE7E0607ACA0BC2A` |
| 测试端备份目录 | `D:\Game\mc\测试端\.minecraft\versions\1.21.1-neoforge\mods\.mod-backups\` | 每次部署前备份上一版 JAR（如 `pre-r1589/`） |
| 外部原始素材目录 | `D:\Download\USER\work\AModel\机械师装备\` | 存放用户提供的 `.bbmodel` / `.ase` / `.png` / `.ogg` 源素材 |
| 像素画独立试产区 | `D:\codex\mod\pixel_art_workspace\` | 内含 Saint11 / Pixel Logic 教程、`mc-pixel-art-skills` 与试产输出 `outputs/`，不直接进构建 |
| 活跃任务接力棒 | `handoff/ACTIVE_HANDOFF.md` | 记录最近一轮交付状态与验收项 |
| 历史归档目录 | `handoff/2026-12-*.md` | 2026-12-14 至 2026-12-17 共 50 份分任务归档 |
| 历史基线文档 | `AGENTS.md`、`AGENT_HANDOFF.md`、`ACCEPTANCE_MATRIX.md`、`TRIAGE_CARD.md`、`OPENCHAMBER_PROJECT1_HANDOFF.md` | 协作规则、全貌索引、`r1388-r1505` 历史、发布回归矩阵与故障排查卡 |

---

## 2. 接手必守红线

1. **只改 NeoForge**：仅编辑 `neoforge-port/`，**禁止改动** `mod/`（Fabric 冻结在 `r1506`）。
2. **保留工作区未提交改动**：**禁止**执行 `git reset --hard`、`git checkout --`、全仓清理或格式化整个文件；所有修改采用精准补丁。
3. **禁止擅自 Git 提交/推送**：未经用户明确指令，不执行 `git commit` / `git push`。
4. **交付版本必走闭环**：每次交付新测试 JAR 前，必须：
   - 递增 `neoforge-port/src/main/java/com/tk/gun/TkGun.java` 中的 `BUILD`（下一版为 `r1590-2026-12-17`）；
   - 运行构建脚本编译打包；
   - 备份上一版 JAR 至测试端 `.mod-backups\pre-rXXXX\` 并部署新 JAR；
   - 运行 `tools\verify-artifact.ps1` 与 `tools\check-runtime-health.ps1` 校验哈希与运行健康。
5. **实事求是区分状态**：源码修改完成 ≠ 已构建部署；视觉、手感、动画衔接与联机体验必须由用户实机验收，不得代标通过。
6. **Windows PowerShell 路径安全**：项目含中文与空格路径，PowerShell 中一律使用 `-LiteralPath` 或单引号。
7. **视觉设计偏好**：
   - 破垒重炮（`bowgun`）保持**纯冷调炮钢 + 胡桃木托**配色，不加黄铜；
   - 受击红闪覆层仅作用于玩家本体，不覆盖武器或外甲层；
   - 16×16 武器图标可采用无描边大轮廓 + 大色簇（9 色左右）以增大绘制空间。

---

## 3. 2026-12-14 ～ 2026-12-17 迭代里程碑汇总（`r1533` → `r1589`）

### 3.1 五大职业、盔甲着装台与底层稳定
- **五大职业体系重做**：完成守望（Warden）、空巡（Strider）、缚魂（Binder）、召令（Herald）、火控（Gunner）技能树重做、职业底衣方案与 5 件职业底衣贴图映射（`armour_position.png`），以及召令轮盘图标与动画节拍校准。
- **盔甲着装台门禁加固（`r1581`）**：`ArmorDressingStationService` 统一使用 `hasCompleteAvailableSet` 强制校验 4 件完整机械师套装（底衣 + 胸甲 + 护腿 + 靴子），彻底修复盔甲不齐时右键已激活着装台仍被放行并穿戴散件的问题。
- **死亡重生后推进器人物动作修复（`r1581`）**：`JumpBackpackPlayerAnimation` 改为按实体实例 `WeakHashMap` 绑定动画层，`clearAll()` 不再误删重生新实体的已注册层；`JumpBackpackClientState` 与 `TkGunServer` 同步在死亡/换实例时清理飞行状态。
- **多人联机通道与受击表现修复**：无条件注册网络通道（仅对编辑器动作校验 `LocalTestTools` 标记），修复联机握手断连；隔离玩家受击红闪覆层；修复子弹穿实体问题。

### 3.2 战斗背包、肩炮与推进器系统
- **自动炮台与肩炮**：实装双轴 C3 追踪、激光瞄准、360° 雷达视野优先级与后方仇恨响应；支持特种弹药（弩箭/火焰弹/TNT）与悬浮三叉戟（竖直环绕、群怪滞留与返还修复）；抑制贴近相机的密集尾迹。
- **背包音效与改装台修复**：在背包开合音效中叠层机械咔嗒与短促气动嘶声（保留 36% 潜影盒底音）；修复协议切换预览同步与改装台动画循环重播。
- **推进背包 GUI 能量槽平滑改造（`r1588`）**：
  - 将 `thruster_energy_hud.png` 的 `68px` 能量槽切分为 **34 格 × 2 像素/格**（`JUMP_BACKPACK_ENERGY_MAX_PIXELS = 68`、`STEP = 2`），按比例细化消耗/恢复节拍（消耗 `2t/格 ≈ 3.4s`、地面回复 `4t/格 ≈ 6.8s`、下落回复 `8t/格 ≈ 13.6s`、空槽锁定回复 `2t/格 ≈ 3.4s`，低燃料阈值 `17` 且每 `4px` 提醒一次）；
  - `JumpEnergyHud` 严格按 2px 格对齐渲染；`TkGunServer.tickBackpackStates` 新增能量/锁定变化即时同步，彻底消除 5 tick 节流造成的跳帧。

### 3.3 破垒重炮（`bowgun`）
- **弹药轮盘与弹匣同步**：实装长按 `F` 键 140ms 淡入/淡出的弹药轮盘选弹、腰射直接装填、退出专注自动同步弹匣，以及清理弹匣切换抖动与移除枪械瞄准实体磁吸。
- **专注 ↔ 迫击空格原地互切（`r1588`）**：
  - 基于 `Focus_hold` 与 `Mortar_hold` 完全一致的单膝跪姿底座，通过脚本 `tools/synth_bowgun_mortar_switch.ps1` 在 `bowgun_rig.animation.json` 中合成 0.35s（7 tick）的 `Focus_to_Mortar` 与 `Mortar_to_Focus` 原地变形动画（下半身锁死，上半身分两拍完成抬炮与炮管 `0°↔157.5°` 翻转锁止）；
  - 新增 `TkGun.State.FOCUS_TO_MORTAR(25)` 与 `MORTAR_TO_FOCUS(26)`；
  - 按键规则：**专注持枪/射击按空格 → 原地切迫击；迫击持枪按空格 → 原地切回专注；迫击持枪按 `Z` → 统一播 `Mortar_over` 收炮站起；站立按空格 → 保留原有 `Mortar_ready` 直接架迫击**。

### 3.4 静谧风暴（`abyssal_ancient_cannon`）完整重做（`r1582` → `r1587`）
- **4 段重置技能动画合入（`r1585`）**：从 `work/silent_storm_skill_20261217/静谧风暴_skill.bbmodel` 导出 `jump`（0.25s）、`fall`（0.25s）、`fall_attack`（0.5s）、`fall_attack_over_to_idle`（0.5s）并自动修补 5 处衔接与隐藏通道后合入 `abyssal_ancient_cannon_rig.animation.json`。
- **完整技能循环与手感机制**：
  - **起跳（`SKILL_JUMP`）**：支持 `2 tick` 土狼时间、`4 tick` 落地缓冲、本地速度预测，且允许在 **`ROLL_TO_IDLE/RUN` 及滑铲（`SLIDE` / `SLIDE_READY`）中直接起跳**；起跳瞬间触发与落地同款的冲击波（`2013` 尘柱 + 中心 1 枚 `SONIC_BOOM` + 范围伤/缓慢 II/击退，无顿帧）；
  - **推进器联动（移除悬停，保留纯增幅）**：装备空巡推进器时起跳水平距离 **×2**，起跳当帧即开启推进器喷火与音效并贯穿全程，同时增幅起跳/落地冲击波（`+25%` 伤害、`+1.5` 格半径）与触地滑行速度上限（`1.15`）；
  - **零停顿自动俯冲（`FALL_ATTACK` 空中段，播 `fall`）**：取消实体锁定，到达顶点自动零停顿转入纯准星地面落点加速俯冲（`1.4 → 2.0` 格/tick，俯角 `35°～80°`，不劫持玩家视角；上升 `>= 3 tick` 后再按空格可提前急坠）；
  - **0.38s 触地压低 + 1.0s 尾帧惯性滑行（`FALL_ATTACK` 触地段，播 `fall_attack`）**：触地动作以 `0.5/0.38 ≈ 1.316×` 加速播完后保持尾帧滑行至 `20 tick`（`1.85` 幂衰减，带脚下碎屑/摩擦音；前 `12 tick` 对半径 `1.4` 格敌方施加轻度斜向碰撞推挤）；撞墙立即转归位、滑出高台（脚下 `1.5` 格悬空）立即释放自由下落；
  - **预输入与提前取消**：
    - 俯冲及触地滑行全程**屏蔽空格**（杜绝触发普通跳）；
    - 俯冲/触地前摇支持**长按闪避键预输入**，在触地 **0.25s（第 5 tick）** 处精准闪避翻滚打断；
    - 俯冲/滑行前段支持**预输入 `Z`**，在 **0.38s（第 8 tick）** 压低到位瞬间无缝衔接 `AIM_SLIDE` 快速架枪并带余速滑停（第 8 tick 后按 `S` 亦可立即刹车回待机）。

### 3.5 驱雷怒钢（`thunder_hammer`）蓄力砸地特效同步修复（`r1589`）
- 修复蓄力 3/4 段击中实体后特效位置与锤头触地位置不同步的 4 处叠加根因：
  1. `BowgunRigRenderer` 与 `ThunderHammerFirstPersonRenderer` 将 `effects / E1 / EFFECT_1 / EFFECT_2` 的 `bone.getWorldPosition()` 采样移至 `super.renderRecursively(...)` **之后**，消除 1 帧旧矩阵滞后；
  2. `ThunderHammerParticleEvents` 新增 `STAGE34_IMPACT_REACHED` 门禁，`BowgunRig` 与 `ThunderHammerFirstPersonState` 仅在动画真正到达触地帧（`0.29167s`）之后才启用 `0.08D` 顿帧，防止半空冻结；
  3. 第一人称本地视角下触发 3/4 段触地时直接按玩家朝向 + `THUNDER_HAMMER_EX_STAGE34_FORWARD_OFFSET` 贴地结算落点（`snapToGround` 射线起点抬高至 `+1.0D` 防穿地失效）；
  4. `TkGunServer.tickThunderHammerExAttack` 在 3/4 段 `hitTick` 砸地瞬间清零 `thunderHammerCarryVx/Vz` 并刹停水平位移，防止残余冲刺惯性把锤头拖离世界固定特效。

### 3.6 像素画试产记录（独立工作区，尚未合入模组）
- **三重炮 16×16 无描边大轮廓图标（v2）**：
  - 目录：`D:\codex\mod\pixel_art_workspace\outputs\2026-12-17-three-heavy-cannons-v2\`
  - 产物：`textures/bowgun_icon.png`（纯冷调炮钢+胡桃木 9 色）、`textures/abyssal_ancient_cannon_icon.png`（分叉双颚+骨肋+幽匿青 9 色）、`textures/veritas_et_justitia_icon.png`（铂银枪刃+对称护手+猩红 9 色），以及 `preview_v2.html`、`cannons_v2_compare_sheet.png`、`generate_v2.ps1`、`palette.json`、`manifest.json`。
  - 指标：四周留白 `≥1px`、单图 9 色、孤立单像素占比压至 `15.2%～23.4%`。**尚未替换进 `neoforge-port/src/main/resources/assets/mechaniciancombat/textures/item/`**，需等用户确认后再合入。
- **其他试产**：`outputs/2026-12-15-profession-undersuits-v1/`（职业底衣）、`outputs/2026-12-14-mechanician-materials-v1/`（基础材料）。

---

## 4. 核心源码与资源快速索引

| 模块 | 关键文件 |
| :--- | :--- |
| 全局常量、版本号与状态机枚举 | `neoforge-port/src/main/java/com/tk/gun/TkGun.java` |
| 服务端权威战斗、武器、背包与状态流转 | `neoforge-port/src/main/java/com/tk/gun/TkGunServer.java` |
| 状态规则与移动/闪避/专注锁 | `neoforge-port/src/main/java/com/tk/gun/GunStateMachine.java`、`neoforge-port/src/main/java/com/tk/gun/state/PlayerStateLifecycle.java` |
| 客户端输入路由与网络发包 | `neoforge-port/src/main/java/com/tk/gun/client/TkGunClient.java` |
| 客户端状态镜像、动画名与倍速 | `neoforge-port/src/main/java/com/tk/gun/client/GunClientState.java` |
| 第三人称武器 Rig 控制器与渲染/定位器采样 | `neoforge-port/src/main/java/com/tk/gun/client/rig/BowgunRig.java`、`BowgunRigRenderer.java` |
| 驱雷怒钢第一人称与特效桥接 | `neoforge-port/src/main/java/com/tk/gun/client/ThunderHammerFirstPersonState.java`、`ThunderHammerFirstPersonRenderer.java`、`ThunderHammerParticleEvents.java`、`MeleeImpactClientState.java` |
| 推进背包 HUD 与人物动画 | `neoforge-port/src/main/java/com/tk/gun/client/JumpEnergyHud.java`、`JumpBackpackClientState.java`、`JumpBackpackPlayerAnimation.java` |
| 盔甲着装台校验服务 | `neoforge-port/src/main/java/com/tk/gun/block/ArmorDressingStationService.java` |
| 破垒炮原地互切动画合成脚本 | `tools/synth_bowgun_mortar_switch.ps1` → `neoforge-port/src/main/resources/assets/mechaniciancombat/animations/entity/bowgun_rig.animation.json` |
| 静谧风暴技能动画运行时资源 | `neoforge-port/src/main/resources/assets/mechaniciancombat/animations/entity/abyssal_ancient_cannon_rig.animation.json`（归档源：`work/silent_storm_skill_20261217/静谧风暴_skill.bbmodel`） |

---

## 5. 常用构建、部署与校验命令（PowerShell）

以下命令均以仓库根目录 `D:\codex\mod\rebuild` 为工作目录，路径含中文时统一用单引号 + `-LiteralPath`：

### 5.1 编译打包（`neoforge-port\tools\build-neoforge.ps1`）

```powershell
# 默认使用 C:\Program Files\Java\jdk-21 编译并打包
# 产物：neoforge-port\dist\MechanicianCombat-1.21.1-neoforge-1.0.0.jar（附带 .manifest.json）
& '.\neoforge-port\tools\build-neoforge.ps1'

# 如需指定自定义 JDK 21 路径，或直接复制原始文件名到指定目录：
& '.\neoforge-port\tools\build-neoforge.ps1' `
    -JavaHome 'C:\Program Files\Java\jdk-21' `
    -InstallDir 'D:\codex\mod\rebuild\tmp\stage-out'
```

* 参数说明：
  * `-JavaHome`（可选，默认 `C:\Program Files\Java\jdk-21`）：JDK 21 根目录。
  * `-InstallDir`（可选，默认空）：若传入，会把构建产物原名（`MechanicianCombat-1.21.1-neoforge-1.0.0.jar`）复制到该目录。部署带版本号的测试端 JAR 时建议不传 `-InstallDir`，改用下方 5.2 手动备份并重命名部署。

### 5.2 备份旧版并部署测试端（以递增至 `r1590` 为例）

```powershell
$modsDir   = 'D:\Game\mc\测试端\.minecraft\versions\1.21.1-neoforge\mods'
$backupDir = Join-Path $modsDir '.mod-backups\pre-r1590'
$srcJar    = 'neoforge-port\dist\MechanicianCombat-1.21.1-neoforge-1.0.0.jar'
$dstJar    = Join-Path $modsDir 'MechanicianCombat-1.21.1-neoforge-r1590.jar'

New-Item -ItemType Directory -Path $backupDir -Force | Out-Null
Get-ChildItem -LiteralPath $modsDir -Filter 'MechanicianCombat-*.jar' | ForEach-Object {
    Move-Item -LiteralPath $_.FullName -Destination $backupDir -Force
}
Copy-Item -LiteralPath $srcJar -Destination $dstJar -Force
```

### 5.3 产物一致性校验（`tools\verify-artifact.ps1`）

```powershell
& '.\tools\verify-artifact.ps1' `
    -SourceArtifact 'neoforge-port\dist\MechanicianCombat-1.21.1-neoforge-1.0.0.jar' `
    -DeployedArtifact 'D:\Game\mc\测试端\.minecraft\versions\1.21.1-neoforge\mods\MechanicianCombat-1.21.1-neoforge-r1590.jar'
```

* 参数说明（均为必填）：`-SourceArtifact`（源构建产物）、`-DeployedArtifact`（测试端已部署 JAR）。
* 校验内容：对比 SHA-256、JAR 条目数与 `.class` 数量；输出 JSON 且 `Matches = true` 方为通过，否则抛错终止。

### 5.4 运行健康检查（`tools\check-runtime-health.ps1`）

```powershell
# 自动定位测试端 latest.log 与 crash-reports，仅检查日志健康
& '.\tools\check-runtime-health.ps1'

# 一步完成：校验日志健康 + 联动调用 verify-artifact.ps1 校验产物一致
& '.\tools\check-runtime-health.ps1' `
    -SourceArtifact 'neoforge-port\dist\MechanicianCombat-1.21.1-neoforge-1.0.0.jar' `
    -DeployedArtifact 'D:\Game\mc\测试端\.minecraft\versions\1.21.1-neoforge\mods\MechanicianCombat-1.21.1-neoforge-r1590.jar'

# 如需显式指定日志与崩溃目录：
& '.\tools\check-runtime-health.ps1' `
    -LogPath 'D:\Game\mc\测试端\.minecraft\versions\1.21.1-neoforge\logs\latest.log' `
    -CrashDirectory 'D:\Game\mc\测试端\.minecraft\versions\1.21.1-neoforge\crash-reports'
```

* 参数说明（均可选）：`-LogPath`、`-CrashDirectory`（留空时自动扫描 `D:\Game\mc\*\.minecraft\versions\1.21.1-neoforge`）、`-SourceArtifact`、`-DeployedArtifact`（两者同时传入时自动执行产物哈希校验）。
* 判定标准：`modClassFailures == 0` 且 `serverTickFailures == 0` 时返回 `healthy: true`（`optionalMixinNoise` 为可选联动 Mod 缺失提示，不计入失败）。

---

## 6. 当前待办与建议接手顺序

1. **实机验收 `r1589-2026-12-17`**（当前 `ACTIVE_HANDOFF.md` 处于 `waiting_verify`）：
   - 驱雷怒钢第一/第三人称蓄力 3/4 段击中实体（静止 + 冲刺接蓄力）：核验锤头触地与雷电/圆环/尘柱是否完全重合、无半空顿帧与拖偏；
   - 同步复核 `r1588` 破垒炮专注 ↔ 迫击空格原地互切（`Z` 键统一收炮、站立空格保留）及推进背包 2px/格能量槽平滑度。
2. **确认是否合入三重炮 v2 无描边 16×16 图标**：若用户验收通过 `D:\codex\mod\pixel_art_workspace\outputs\2026-12-17-three-heavy-cannons-v2\preview_v2.html`，将其导入 `neoforge-port/src/main/resources/assets/mechaniciancombat/textures/item/` 并递增版本构建。
3. **发布前回归**：按 `ACCEPTANCE_MATRIX.md` 完成存档迁移、装甲装卸、背包数据、多人同步与战斗全量回归；确认稳定后再按用户指示统一整理提交 Git。
