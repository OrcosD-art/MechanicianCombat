# Mechanician Combat 项目交接

> 快照日期：2026-12-14
> 适用对象：继续维护 Fabric / NeoForge 双端版本的 Codex 或人工开发者
> 工作区：`D:\codex\mod`
> Git 仓库：`D:\codex\mod\rebuild`

## 1. 接手前必读

这是长期迭代形成的战斗与动画模组，代码、资源和测试环境都包含大量未提交改动。接手后先保留现状，再定位问题。

必须遵守以下规则：

1. **不要执行 `git reset --hard`、`git checkout --`、全仓清理或覆盖式合并。**
2. Fabric 端已按要求暂停更新并停留在 `r1506`；NeoForge 端当前重构版本为 `r1533`。Git `main` 最近已推送提交为 `5412f54`。
3. Fabric 与 NeoForge 是两套源码（`D:\codex\mod\rebuild\mod` 与 `D:\codex\mod\rebuild\neoforge-port`）；当前处于临时单端维护状态，后续只修改 NeoForge，直到用户恢复 Fabric。
4. 修改源码使用补丁工具，避免格式化整个仓库。
5. 非启动崩溃、视觉、手感和游戏内功能验证由用户手动测试。Agent 只可对构建、日志、Mixin 崩溃、资源引用等可机器验证事项下结论。
6. 用户环境使用中文和 PowerShell。路径含中文或空格时要使用 `-LiteralPath` 或单引号。
7. 未经用户明确要求，不要提交或推送 GitHub。
8. 未获更长保留要求时，每个受管备份目录和 `build-r*`/根 `dist` 构建历史都只保留最近 10 个版本；使用 `tools\maintain-workspace.ps1` 维护。

OpenChamber“项目1”的完整历史优化与决策已整理到：

```text
D:\codex\mod\rebuild\OPENCHAMBER_PROJECT1_HANDOFF.md
```

该文档覆盖 `r1388-r1505` 的功能演进、Fabric 暂停/恢复边界、空降仓、迫击、重炮背负、F1 推进、战斗背包重构、电浆弹和蹲射真对齐。

2026-12-14 守望体系技能树（仅 NeoForge 端）的修复、点击热修与待校准 GUI 偏移交接记录已写入：

```text
D:\codex\mod\rebuild\handoff\2026-12-14-warden-skill-tree-fixes.md
```

该记录包含防刷旧节点拦截、图腾卸载联动战旗、非 `(0,0,0)` 着装台点击热修、技能树交互细化，以及待 Codex 现场执行的底图槽框像素探测脚本与 `build-neoforge.ps1` 构建验收清单。

当前发布验收门槛见 `ACCEPTANCE_MATRIX.md`；未通过该矩阵时不得继续扩张新玩法。

## 2. 当前版本与产物

| 项目 | 当前值 |
|---|---|
| Minecraft | 1.21.1 |
| Java | 21 |
| Mod ID | `mechaniciancombat` |
| Java 包 | `com.tk.gun` |
| 分支 | `main` |
| 远端 | `https://github.com/OrcosD-art/MechanicianCombat.git` |
| Fabric 产物 | `D:\codex\mod\rebuild\dist\MechanicianCombat-r1506.jar` |
| NeoForge 产物 | `D:\codex\mod\rebuild\neoforge-port\dist\MechanicianCombat-1.21.1-neoforge-1.0.0.jar` |

测试端已安装：

```text
Fabric:
D:\Game\mc\测试端\.minecraft\versions\1.21.1-Fabric 0.18.2\mods\MechanicianCombat-r1506.jar

NeoForge:
D:\Game\mc\测试端\.minecraft\versions\1.21.1-neoforge\mods\MechanicianCombat-1.21.1-neoforge-r1533.jar
```

旧版 `r1387` 备份位于 `D:\codex\mod\rebuild\backups\r1387-before-state-machine-refactor-20261205`（含双端源码与 jar）。各受管备份目录现已按默认策略裁剪为最近 10 个版本，不再无限累积。

注意：

- `r1506/r1507/r1508/r1509/r1510/r1511/r1512/r1513/r1514/r1515/r1516/r1517/r1518/r1519/r1520/r1521/r1522/r1523/r1524/r1525/r1526/r1527/r1528/r1529/r1530/r1531/r1532/r1533` 是本地构建/迭代标识，不等于 Git 提交或正式 release。
- Fabric 构建脚本仍把 `fabric.mod.json` 内的 `${version}` 写成 `1.0.0`。
- NeoForge 的 `neoforge.mods.toml` 版本为 `1.0.0-neoforge`。
- “测试端已安装”只表示文件已部署，不表示最新视觉、手感和多人表现已经由用户验收。

## 3. 目录结构

```text
D:\codex\mod
├─ rebuild
│  ├─ mod                       Fabric 源码与资源
│  │  ├─ src\main\java          Java 源码
│  │  └─ src\main\resources     Geo、动画、贴图、音效、语言和 Mixin 配置
│  ├─ neoforge-port             NeoForge 源码与资源
│  │  ├─ src\main\java
│  │  ├─ src\bridge\java        平台桥接源码
│  │  ├─ src\main\resources
│  │  ├─ mappings               Yarn 到 Mojang / NeoForge 的映射数据
│  │  └─ tools\build-neoforge.ps1
│  ├─ tools                     构建、资源同步、导出和修复脚本
│  ├─ dist                      Fabric 产物
│  └─ AGENT_HANDOFF.md          本文档
├─ tkgun_handoff_20261016       离线构建依赖与命名 Minecraft 工具
└─ 机械师模组详细玩法介绍.txt   面向玩家/测试者的功能说明
```

外部美术源文件通常位于：

```text
D:\Download\USER\work\AModel\机械师装备
```

该目录是资源事实来源，但不在 Git 仓库中。改动资源时先区分：

- `.bbmodel` / `.ase` / `.psd`：源文件。
- `.geo.json` / `.animation.json`：运行时导出资源。
- `.png` / `.gif` / `.ogg`：运行时贴图、序列帧或音效。

Fabric 当前规模约为 367 个 Java 文件、667 个资源文件。不要按文件数量判断功能是否同步，应以具体模块和资源路径核对。

## 4. 构建

### 4.1 Fabric

当前可用命令：

```powershell
& 'C:\Windows\System32\WindowsPowerShell\v1.0\powershell.exe' -NoProfile -ExecutionPolicy Bypass `
  -File 'D:\codex\mod\rebuild\tools\build.ps1' `
  -Root 'D:\codex\mod\rebuild' `
  -Libs 'D:\Game\mc\测试端\.minecraft\libraries' `
  -Fapi 'D:\codex\mod\tkgun_handoff_20261016\03_tools\fapi-named' `
  -Deps 'D:\codex\mod\tkgun_handoff_20261016\04_deps' `
  -BuildDir 'D:\codex\mod\rebuild\build-r1388' `
  -Out 'D:\codex\mod\rebuild\dist\MechanicianCombat-r1388.jar'
```

说明：

- 默认构建目录是 `rebuild\build`，增量构建时旧 Minecraft named jar 会复用。
- 发布前建议使用新的 `-BuildDir`，避免旧 class 残留造成“源码已改但 jar 未变”。
- `-CleanClasses` 只清理构建类目录，不是 Git 清理。
- 输出 jar 名称中的 `rXXXX` 是人为版本号，不改变 mod 元数据版本。

### 4.2 NeoForge

```powershell
& 'C:\Windows\System32\WindowsPowerShell\v1.0\powershell.exe' -NoProfile -ExecutionPolicy Bypass `
  -File 'D:\codex\mod\rebuild\neoforge-port\tools\build-neoforge.ps1'
```

脚本会：

1. 查找测试端中具有 `1.21.1-NeoForge` 版本的 Minecraft 根目录。
2. 使用 `neoforge-port\build\javac.args` 和现有映射编译。
3. 将 Yarn named 类重映射到 Mojang / NeoForge。
4. 运行 `PostRemapFixer`。
5. 打包到 `neoforge-port\dist`。

不要在未检查 `javac.args`、映射表和 `PostRemapFixer` 的情况下重写构建流程。NeoForge 问题经常来自名字重映射，不是业务状态机本身。

## 5. 安装与备份

Fabric 测试端：

```text
D:\Game\mc\测试端\.minecraft\versions\1.21.1-Fabric 0.18.2\mods
```

NeoForge 测试端：

```text
D:\Game\mc\测试端\.minecraft\versions\1.21.1-neoforge\mods
```

安装新版本前，把旧 mod 移入对应 `mods\.mod-backups\pre-rXXXX`。安装到工作区外可能需要用户授权。未获更长保留要求时，运行 `tools\maintain-workspace.ps1` 将每个受管备份目录裁剪到最近 10 个版本，并清理白名单内的可再生缓存。

当前主要前置：

- Fabric：GeckoLib、PlayerAnimator、Fabric API、Accessories。
- NeoForge：GeckoLib NeoForge、PlayerAnimator Forge/NeoForge、Accessories 对应实现。
- 可选：Better Combat、Combat Roll、Shoulder Surfing。

若更换前置版本，先检查启动日志与 API 差异。不要把 Fabric 前置 jar 放入 NeoForge 测试端。

## 6. 代码入口与核心架构

### 6.1 初始化入口

| 职责 | Fabric | NeoForge |
|---|---|---|
| 主入口 | `mod\src\main\java\com\tk\gun\TkGunServer.java` | `neoforge-port\src\main\java\com\tk\gun\TkGunServer.java` |
| 客户端入口 | `mod\src\main\java\com\tk\gun\client\TkGunClient.java` | `neoforge-port\src\main\java\com\tk\gun\client\TkGunClient.java` |
| NeoForge 平台启动辅助 | 无 | `neoforge\NeoForgeClientBootstrap.java`（新增实体渲染器必须在此处 `entityRenderers()` 同步注册） |
| 通用注册与物品常量 | `TkGun.java` | 同名文件 |
| 粒子注册 | `TkGunParticles.java` | 同名文件 |

模组入口注册物品、实体、网络包、事件、属性、粒子和客户端渲染器。新增功能时先确认是否需要同时修改这些入口。

### 6.2 服务端权威状态链

```text
输入 / 网络包
  -> TkGunServer.PState
  -> GunStateMachine 规则
  -> GunStatePayload
  -> GunClientState
  -> BowgunRig 动画控制器
  -> 具体动画/第一人称渲染/粒子/HUD
```

关键文件：

- `TkGun.State`：所有玩家持枪和近战主状态的枚举，提供 `byId` O(1) 缓存表与统一状态语义谓词（`isAiming` / `isAimDeploy` / `isRolling` / `isSliding` / `isDodgeMotion` / `isFortressSkill` / `isSkillAirborne` / `isFullBodyClip` / `blocksFire` / `blocksReload` / `blocksAimInput` / `blocksDodgeUnconditionally` / `isInterruptibleByRoll`）。
- `state\MeleeSubMode.java`：`State.MELEE` 内部显式子状态枚举，按单一优先级区分驱雷、逐岚与枢德近战分支。
- `state\PlayerStateLifecycle.java`：`PState` 原子化子状态重置与活跃战斗状态判定，用于切枪、切空手、死亡、断线和停服清理。
- `TkGunServer.java`：服务端玩家状态、网络包、攻击、技能、冷却和权威行为。
- `GunStateMachine.java`：统一开火/装填/瞄准/专注/闪避门槛、移动锁、幂等属性修饰符管理与过热/冲刺规则。
- `GunClientState.java`：客户端镜像动画与状态，含定期回收离线/卸载实体条目与统一瞬态重置。
- `BowgunRig.java`：GeckoLib 玩家 rig、动画选择、上层/下层通道、弹壳控制器、锁链控制器。
- `net\*.java`：状态、开火、跳跃和技能同步（`GunStatePayload` 已将 21 个布尔字段压缩为单个 `VarInt` 位掩码，需两端同版本）。

`TkGun.State` 同时服务枪械、迫击和近战。当前包含：

```text
IDLE, AIM, RUN, FIRE, OVERHEAT, INSPECT, SLIDE, ROLL,
SLIDE_READY, AIM_FAST, AIM_SLIDE, AIM_HOLD, OVER, RELOAD,
AIM_ROLL, ROLL_TO_IDLE, MELEE, SKILL_JUMP,
MORTAR_READY, MORTAR_HOLD, MORTAR_FIRE, MORTAR_OVER,
FALL_ATTACK, FALL_ATTACK_RECOVERY, ROLL_TO_RUN
```

旧版 `FORTRESS_SKILL_*` 已在 `r1413` 删除，不要再恢复。

新增状态时必须同步检查：

1. `TkGun.State` ID。
2. 服务端状态切换与超时。
3. `GunStateMachine` 的 `canFire()`、移动锁和互斥规则。
4. 网络包序列化。
5. 客户端状态镜像。
6. `BowgunRig` / FPA renderer 的动画映射。
7. Fabric 与 NeoForge 两端。

不要在调用点堆叠互斥 `if`。新规则优先放入状态机或明确的控制器选择函数。

### 6.3 动画层

玩家第三人称主要使用 GeckoLib，位于：

```text
client\rig\BowgunRig.java
client\rig\BowgunRigRenderer.java
client\rig\BowgunGunLayer.java
client\rig\PlayerLocomotionSmoother.java
client\PlayerLocomotionAnimation.java
```

重要原则：

- 动画资源只写需要的骨骼通道；未写通道应继续使用下层 idle / walk / run / jump / fall。
- 多控制器按注册顺序覆盖同一骨骼，后注册控制器优先。
- 枪体组、角色上身、腿部移动、弹壳、锁链、战旗和近战特效使用分离控制器。
- 第一人称道具动画不能简单共用“只能存在一个”的互斥标志；锚、炮台、战旗、剑和锤存在允许叠加的组合。
- 枪械蹲射和腰射的基础 gun 组通常使用 `open` / `close`，其他枪体变形通过专用控制器覆盖。

第一人称入口：

```text
SoulAnchorFirstPersonRenderer.java
KineticSwordFirstPersonRenderer.java
ThunderHammerFirstPersonRenderer.java
WarBannerFirstPersonRenderer.java
CombatPropFirstPersonRenderer.java
```

第三人称与第一人称都依赖资源中的骨骼名、pivot、定位器和动画名。资源组名改变时，必须搜索 Java、geo 和 animation 三处。

## 7. 当前主要玩法模块

### 7.1 枪械

主要武器：

- 破垒重炮：`bowgun`
- 静谧风暴：`abyssal_ancient_cannon`
- 枢德之裁：`veritas_et_justitia`
- 推进导弹舱及背包发射器体系
- 便携炮台、固定/自动炮台和狩猎锚等战斗道具

主要能力：

- 腰射、专注蹲射、开火、换弹、过热、冷却和 focus over。
- 翻滚、滑铲、快速部署、冲刺加速。
- 枪体变形、弹壳独立控制器、枪口焰与定位器特效。
- 枢德近战 `ATK_1..6`、特殊派生、EX、cyclone 和枪体 effect。
- 第一人称 ready / throw / aim / CD 动画组合。

关键代码：

```text
GunStateMachine.java
client\rig\BowgunRig.java
client\GunClientState.java
client\GunCamera.java
client\GunReticle.java
client\AmmoInfoHud.java
net\GunStatePayload.java
net\GunFirePayload.java
net\GunJumpPayload.java
```

### 7.2 逐岚之罡与驱雷怒钢

逐岚之罡资源名：

```text
kinetic_sword_rig.geo.json
kinetic_sword_rig.animation.json
```

驱雷怒钢资源名：

```text
thunder_hammer_rig.geo.json
thunder_hammer_rig.animation.json
```

主要规则位于 `TkGun.java`、`TkGunServer.java`、`MeleeImpactService.java` 和对应第一人称类。

近战当前已知行为：

- 剑和锤归位动画期间再次点击会被忽略，不缓存也不打断归位。
- 普通枪械近战归位期间点击会缓存，归位完成后衔接下一段。
- 近战攻击判定箱不随视角俯仰倾斜，但角色朝向会以延迟方式追随镜头。
- 剑攻击不造成实体击退；锤拥有雷击概率、击飞和 GH-EX。
- 修改攻击命中帧、突进距离和判定范围时，先检查 `TkGun` 常量，再检查服务端执行点和动画资源时间轴。

### 7.3 灵魂之锚

关键文件：

```text
SoulAnchorSkillService.java
client\SoulAnchorSkillClientState.java
client\SoulAnchorRopeRenderer.java
client\SoulAnchorFirstPersonRenderer.java
client\AnchorLockParticleRenderer.java
projectile\...
```

资源：

```text
animations\entity\soul_anchor_projectile.animation.json
geo\entity\soul_anchor_projectile.geo.json
animations\entity\soul_anchor_fpa.animation.json
textures\...\soul_anchor*.png/gif
```

锚同时涉及投掷物、锁链 rope、第一人称、命中停顿、落地状态、实体拉扯、滑铲与锁定标记。修改时不要只看客户端动画，必须核对服务端 Stage、投射物生命周期和 rope 定位器。

### 7.4 战斗背包与战旗

关键文件：

```text
item\CombatBackpackItem.java
item\BackpackAmmoData.java
item\BackpackAmmoInventory.java
item\BackpackAmmoSlot.java
client\CombatBackpackHud.java
mixin\InventoryBackpackGuiMixin.java
mixin\PlayerBackpackAmmoSlotMixin.java
client\WarBannerPlayerAnimation.java
entity\WarBannerEntity.java
```

背包 GUI 资源：

```text
textures\gui\container\player_inventory_backpack.png
textures\gui\hud\backpack_info_slot.png
textures\gui\hud\war_banner_info.png
geo\entity\combat_backpack.geo.json
geo\entity\combat_backpack_rig.geo.json
geo\entity\war_banner_backpack.geo.json
geo\entity\war_banner_backpack_rig.geo.json
```

当前特殊规则：

- 使用完整 `player_inventory_backpack.png` 作为生存模式背包界面底图，尺寸为 `176×166`。
- 背包弹药槽位于 `77,44`。
- 原版副手槽位于 `77,62`，内部 `16×16` 区域需要在完整渲染阶段遮盖。
- 战旗背包不再拥有开合动画；装备战旗时直接替换为战旗背包模型。
- 战旗实体可让发起者在范围内维持旗帜，并可通过战旗图腾与复活逻辑联动。

### 7.5 机械师战甲与着装台

关键文件：

```text
item\MechanicianArmorItem.java
item\MechanicianUndersuitItem.java
item\ArmorUpgradeData.java
ArmorDamageReduction.java
ArmorAbilities.java
ArmorHelmetController.java
client\ArmorDressingClientState.java
client\ArmorDressingStationRenderer.java
client\ArmorStationCreateAnimationRuntime.java
client\ArmorDressingHeadSkinLayer.java
```

核心规则：

- 全套战甲通过着装台进入盔甲槽，非着装台路径不能把战甲放入槽位。
- 战甲没有普通耐久消耗。
- 全套装备获得类似保护附魔的连续减伤：
  - 每次有效受击增加 8%。
  - 最大 64%，即 8 层。
  - 5 秒未受击后，每秒下降 8%。
  - 绕过效果或附魔的伤害不参与叠层。
- 战甲不可通过附魔台或铁砧获得有效附魔；运行时也会清除战甲上的附魔。
- 退出着装台后，已穿战甲的头盔默认闭合。
- 着装台使用 Create 风格方块动画运行时；方块、玩家姿态、头部皮肤层和头盔 mask 必须使用同一套骨骼层级与 pivot。

### 7.6 HUD 与 GUI

关键 HUD：

```text
client\ArmorIntegratedHud.java
client\AmmoInfoHud.java
client\CombatBackpackHud.java
client\ThunderHammerInfoHud.java
client\ArmorAbilityIconHud.java
client\HelmetScreenCoverAnimation.java
client\ModGuiFadeOverlay.java
client\HudLayoutEditor.java
```

资源：

```text
textures\gui\hud\armor_integrated_hud.png
textures\gui\hud\armor_integrated_hud_creative.png
textures\gui\hud\backpack_info_slot.png
textures\gui\hud\war_banner_info.png
textures\gui\ammo_info\expand_0..3.png
textures\gui\hammer_info\expand_0..3.png
textures\gui\helmet_screen\...
```

设计基准：

- 640×360 设计画布。
- 1 个设计像素对应 1 个 GUI 像素。
- 快捷栏宽度与原版同为 182 GUI 像素。
- 生命/饱食度图标位于整合 HUD 指定黑色区域。
- 黑色生命/饱食度空槽目前只作为位置参考，不再额外绘制；完全空槽不显示，满心/半心仍绘制原版容器和描边。
- 创造模式不显示生命与饱食度。
- 肩盾图标位置当前为 `218,327`，最多三枚，步进 `10px`（`218 / 228 / 238`，对齐 `HUD位置参照.png`）。
- 饱食度图标两行起点为 `(338,319)` 与 `(346,327)`，步进 `8px`（对齐 `HUD位置参照.png` 与 `armor_integrated_hud.png` 空槽）。
- 守护图腾位置当前为 `239,320`，尺寸 `7×7`。
- 小键盘 `5` 用于 HUD 布局编辑/保存的调试入口。

`r1506` 将原来分离的盔甲改装台与背包改装台合并为统一技能树界面：

- 着装台内按 E 打开 `EquipmentModificationScreen`，再次按 E 关闭。
- 着装台内不再使用 X 打开背包改装页；背包功能键 X 在正常工作台中仍保留。
- `textures/gui/container/equipment_modification_frame.png` 来自 ASE 的 `图层 1`。
- `textures/gui/container/equipment_skill_tree.png` 来自 ASE 的 `level`，当前仅保留其中的锁图样 UV；旧节点底图不再整张绘制。
- 左侧 `(7,7)-(86,76)` 透明窗口现在显示固定“战甲 / 背包”双页，不再通过拖动寻找节点。
- 右侧 `(98,7)-(167,76)` 黑色区域固定渲染玩家和装备。
- 节点操作由 `EquipmentModificationScreenHandler` 服务端校验，网络包为 `EquipmentTreeActionPayload`。
- 足部推进器节点归属 `跳跃推进器 -> F1 足部推进器 -> 推进导弹舱` 的背包升级分支。

NeoForge `r1507` 修复了统一改装台 E 键无响应：新 ScreenHandler 必须同时加入 `NeoForgeClientBootstrap.menuScreens()` 的注册类型列表和 `createScreen()` 分派。NeoForge 不使用 `TkGunClient` 中的反射式屏幕注册分支，遗漏该平台注册会导致日志出现：

```text
Failed to create screen for menu type: mechaniciancombat:equipment_modification
```

NeoForge `r1508` 在统一界面下方加入 C/T/F 三个只读盔甲显示槽，显示当前胸甲、护腿、战靴及其中已装零件；三槽右侧为卸除整套盔甲按钮。着装台在玩家无完整盔甲时，只要已装备战斗背包，也可进入背包专用改装状态，盔甲树根节点保持禁用。

NeoForge `r1509` 按最新 `Sprite-0001.ase` 的 `图层1` 美术位置完成校准：

- C/T/F 三个只读盔甲槽分别位于界面坐标 `(98,80)`、`(116,80)`、`(134,80)`，直接与美术槽框重合，不再额外绘制临时槽框或文字。
- 卸除整套盔甲按钮位于 `(151,79)`，尺寸 `17x17`。
- 战旗节点不再依赖技能树底图中的烘焙图标，改为在节点 `(48,80)` 的 `16x16` 格内绘制实际 `war_banner` 物品图标；同时清除了底图该格原有的 66 个烘焙图标像素，避免叠影和偏心。原始技能树贴图备份位于 `D:\codex\mod\rebuild\backups\r1509-banner-node-original\equipment_skill_tree.png`。
- 无完整盔甲但已装备战斗背包的玩家仍可进入着装台；此时仅背包节点可操作。

NeoForge `r1510` 将背包改装件按底图已有槽位拆分为三行：

- 第一行：战旗 `(48,80)`、便携发射器 `(80,80)`、自动发射器 `(112,80)`。
- 第二行：召唤天线 `(48,112)`、铸造傀儡胶囊 `(80,112)`、重炮胶囊 `(112,112)`。
- 第三行：跳跃推进器 `(48,144)`、F1 足部推进器 `(80,144)`、推进导弹舱 `(112,144)`。
- 天线与推进器仍分别作为各自胶囊/推进件的前置节点，只调整展示行，不改变服务端升级规则。

NeoForge `r1511` 增加技能树装配状态显示：

- 未装备节点不再显示零件图标，改为引用 `equipment_skill_tree.png` 中 `(116,18)` 的 `8x12` 锁图样。
- 可装配节点悬停时恢复对应真实物品模型，并使用 GUI 高亮色 `#ACFF1A` 着色显示零件造型。
- 可装配判定同时检查父节点、对应装备载体以及玩家背包内是否持有该零件；仅满足视觉显示，最终安装仍由服务端重新校验。

NeoForge `r1512` 统一了已装配节点的最终渲染：

- 移除 `EquipmentTreeNode` 中已无必要的 `bakedIcon` 标记。
- 已装配节点会清除槽位内部底图，再直接绘制对应真实 `ItemStack` 模型，因此保留原物品颜色、材质、GUI 旋转和特殊样式。

NeoForge `r1513` 完成技能树显示反馈补全：

- 已装配节点移除整格半透明绿色覆盖，仅保留原物品模型与 `#ACFF1A` 单线边框。
- 可装配但未悬停的节点显示暗绿色边框；悬停时切换为荧光绿零件造型。
- 不可装配节点保持暗锁；悬停提示区分缺少前置、缺少装备载体、缺少背包零件。
- 节点右下角显示玩家背包内对应零件的持有数量，最高显示 `99+`。
- 装备分支的连接路径使用低亮度绿色，悬停已装配或可装配节点时高亮该节点到根节点的路径。
- 新增中英文可装配、缺少前置、装备载体、持有数量等界面文本。

NeoForge `r1514` 修复卸载推进器后技能树残留彩色零件：

- 根因是技能树直接读取客户端玩家装备栈，而 C/T/F 下方槽位读取 ScreenHandler 已同步的显示栈；仅修改同一装备物品组件时两者可能不同步。
- 新增 `ArmorDisplay` 快照，节点激活、前置判断、可装配状态、路径高亮和悬停提示统一使用 C/T/F 同步槽位中的胸甲、护腿、战靴。
- 卸载足部推进器后，槽位与技能树会在同一帧切换为锁状态，不再依赖滞后的客户端实体装备组件。

NeoForge `r1515` 按“测试内容可遗弃”前提完成结构重构：

- 战甲模块改为两域中央状态：C1/C2/C3/T1/F1 统一存储在底衣的 `mechaniciancombat_suit_part_stacks` 组件中；背包模块继续存储在背包物品自身。
- 胸甲、护腿、战靴仅承担装备载体、模型、属性与装备条件，不再分别保存战甲模块。
- 卸下整套战甲时，中央战甲模块先原子返回到玩家背包；背包进入物品栏失败时按原规则掉落在玩家位置。
- `hasSuitPart` 成为核心效果查询入口，护盾、图腾、肩盾、灵魂锁链、灵魂之锚、足部推进器及对应渲染均读取中央状态。
- 统一改装界面改为固定“战甲 / 背包”双页，取消拖动和 `240x176` 画布；两页节点压缩到现有 `80x70` 窗口。
- 战甲页只显示底衣、防御链和灵魂链；背包页按主发射器、召唤线、推进线三行排列。
- NeoForge 不再注册旧装甲/背包改装页；旧页面源码暂时保留但不作为运行时入口。
- 此版本不做旧测试存档迁移，旧装备件中的模块数据不会自动转入底衣中央状态。

NeoForge `r1516` 调整全套装甲非持械闪避：

- 初始翻滚后 `+50%` 移速和击退免疫持续存在，不再按固定 60 tick 自动结束。
- 再次按闪避键会关闭加速，但不会触发第二次物理翻滚。
- 停止移动和受到伤害不会打断加速。
- 攻击/使用物品、套装或背包核心失效、切换本模组武器、跳跃推进器/锚技能接管、上载具、飞行、死亡和维度切换仍会终止加速。
- 无论手动还是被动终止，统一进入 10 tick 冷却。
- 网络状态新增明确的 `armorDodgeActive` 位，客户端可在持续阶段识别第二次按键并发送关闭请求。

NeoForge `r1517` 同步重炮六类弹药发射音效：

- 熔铁弩矢使用 `bolt_fire`，来源 `箭弩弹发射.ogg`。
- 切割弹使用 `cutting_bolt_fire`，来源 `切割弹发射.ogg`。
- 幽匿弹使用 `sculk_bolt_fire`，来源 `幽匿弹发射.ogg`。
- 爆破弹使用 `explosive_bolt_fire`，来源 `爆破弹发射.ogg`。
- 玫瑰石英弹使用 `rose_quartz_bolt_fire`，来源 `玫瑰石英弹发射.ogg`。
- 电浆弹仍然对应内部路径 `armor_piercing_bolt`，使用 `armor_piercing_bolt_fire`，来源 `电浆弹发射.ogg`。
- 六条音效均已加入 `sounds.json`，由服务端在对应出伤帧播放。

NeoForge `r1518` 补齐重炮开火音效的声道和定位要求：

- 熔铁、切割、幽匿和电浆四个双声道 OGG 已做 L/R 平均下混并重编码为 Vorbis 单声道；爆破和玫瑰石英原本即为单声道。
- `fireOnce()` 现在返回本发最终枪口坐标；`playShotSound()` 接收该 `Vec3d`。
- 六类弹药开火声由 `world.playSound(null, muzzle.x, muzzle.y, muzzle.z, ...)` 在玩家附近的世界枪口位置播放，不再按玩家方块坐标播放。

NeoForge `r1519` 再次同步更新后的重炮发射音效：

- 箭弩弹源改为新的双声道 MP3，导入后下混为 44.1 kHz 单声道 `bolt_fire.ogg`。
- 爆破弹替换为新双声道 OGG，导入后下混为 44.1 kHz 单声道 `explosive_bolt_fire.ogg`。
- 电浆弹替换为新 44.1 kHz 单声道 OGG，并同步到 `armor_piercing_bolt_fire.ogg`。
- 新增独立 `mortar_fire.ogg`，来源 `迫击技能发射.ogg`；迫击 `MORTAR_FIRE` 不再借用 `gunshot3`。
- 迫击开火音效在 `mortarPendingOrigin` 的实际炮口/发射起点播放。
- 切割、幽匿、玫瑰石英源内容未变化，保留已同步资源。

NeoForge `r1520` 移除抛壳粒子：

- 删除 `SHELL_BOOST` 粒子类型及注册。
- 删除 `fireOnce()` 中专注 ramp 达到阈值后的抛壳生成逻辑。
- 删除 NeoForge/Fabric 客户端粒子工厂注册和 `ShellBoostParticle` 渲染类。
- 删除 `particles/shell_boost.json` 与 `shell_boost_0..5.png` 六帧贴图。

NeoForge `r1521` 部署守望职业基础接口：

- 技能节点新增 `SkillRole`：`CORE`、`PREREQUISITE`、`PASSIVE`、`ACTIVE`、`RESERVED`、`MODULE`。
- 改装界面改为“守望 / 预留”双页；旧战甲/背包页不再显示。
- 守望路线：`背包（能量核心） -> 守护图腾 -> 肩盾（被动）/ 战旗（主动）`。
- 肩盾后续增加预留节点，固定锁定并提示尚未开放。
- 完整战甲 + 战斗背包会自动确保背包能量核心开启，不要求额外核心物品。
- 守望节点继续复用现有 C1、C2 和战旗状态，因此图腾复活、肩盾和战旗效果保持原联动。
- 预留页显示后续职业协议占位提示。

NeoForge `r1522` 补齐全套装备默认能量核心：

- `TkGun.ensureWardenEnergyCore()` 在服务端玩家 tick 中执行。
- 完整战甲 + 战斗背包会自动启用核心，不再依赖背包核心物品。
- 打开改装界面和点击守望核心节点时也会立即补写核心状态。

NeoForge `r1523` 同步更新的守望技能树视觉与横向滚动：

- 从最新 `Sprite-0001.ase` 重新导出 `level-watch` 和 `图层 1`。
- `level-watch` 可见区域为 `(7,7)-(240,77)`，高度与图层1透明窗口一致。
- 守望节点重新对齐到新树的亮色槽位：核心 `(16,16)`、图腾 `(48,16)`、肩盾 `(80,16)`、战旗 `(48,48)`、预留节点 `(112,16)`。
- 原“守望/预留”页签被移除，直接显示完整水平树。
- 在左侧透明区域内滚动鼠标滚轮可横向平移树图，每档 16 像素，范围 `0..176`。
- 节点命中检测同步应用横向偏移，滚动后仍可正常悬停和点击。

NeoForge `r1524` 改为套甲内建虚拟背包：

- 移除背包染色注册和创造栏展示，删除 17 套彩色背包的物品模型、实体贴图、物品贴图与配方，共 67 个资源文件。
- `CombatBackpackItem` 不再允许玩家手动装备；只有标记为 Warden 虚拟平台的背包例外。
- 完整战甲成立后，服务端自动向 Accessories `back` 栏注入隐藏虚拟背包，并自动启用能量核心。
- 未穿完整战甲时自动移除该虚拟背包，因此背包模型只在完整套装状态下显示。
- 旧存档中手工装备的实体背包会被退回玩家背包，并替换为虚拟平台。
- 最新 `Sprite-0001.ase` 的 `level-watch` 与 `图层 1` 已重新导出。
- 守望节点继续使用彩色真实物品图标；未解锁节点显示锁图标。
- 最左侧能量核心解锁后不再绘制物品模型，而是直接显示 `level-watch` 中的核心图案。

NeoForge `r1525` 清理染色背包残留：

- 删除中英文语言文件中的全部彩色战斗背包名称和旧 Tooltip 键。
- 彩色背包的物品注册、模型、贴图、配方、Accessories 标签和创造栏入口均已无残留。

NeoForge `r1526` 修复技能树实时状态并移除额外绿色覆盖：

- ScreenHandler 新增隐藏虚拟背包同步槽，技能树不再直接读取可能滞后的客户端 Accessories 数据。
- `ArmorDisplay` 增加同步背包快照；核心、图腾、肩盾和战旗状态统一由同步槽计算。
- 安装、替换、清除节点后通过 `sendContentUpdates()` 同步底衣与虚拟背包，节点状态随下一次内容同步刷新。
- 删除技能树动态绿色路径、已装配绿色边框、可装配绿色边框及绿色填充。
- 保留关卡美术自身颜色、真实物品图标、锁图标和白色悬停框。

NeoForge `r1527` 统一腰射与蹲射弹种选择：

- 删除 `lastFocusAmmo` 和 `restoreLastFocusAmmoSelection()`。
- 进入蹲射、退出蹲射、过热和翻滚离开专注时不再自动切换弹药槽。
- 腰射与蹲射统一读取枪械唯一的 `GunAmmoData.Selected` 槽。
- 两种模式继续保留各自射速、容量、伤害、换弹与连射行为。
- 弹药 HUD 增加“腰射 / 蹲射”模式标识，弹种名称跨模式保持一致。

NeoForge `r1528` 预置背包平台解耦与装配站显隐接口：

- 新增 `BackpackPlatform` 中央门面。所有发射器、炮台、推进器、弹药、技能树、HUD、战旗和饰品槽外运行逻辑统一通过 `stack()` 读取背包平台状态。
- 新增独立的模型显隐语义：`stack()` 始终保持功能运行，渲染层统一通过 `renderStack()` 决定是否绘制背包，隐藏模型不会停用背包能力。
- 虚拟背包通过 `mechaniciancombat_backpack_visible` 持久化可见性；缺省值保持显示，兼容旧存档。
- 新增 C2S `mechaniciancombat:backpack_platform_toggle` 与 S2C `mechaniciancombat:backpack_platform_state`。切换请求必须匹配当前玩家骑乘中的着装台坐标，并校验完整战甲与背包平台解锁状态。
- 新增客户端入口 `BackpackPlatformClientState.requestVisibility(stationPos, visible)`，后续装配站隐藏/显示按钮可直接调用，无需再接触 Accessories。
- 玩家原生模型、持枪/持剑 rig 和着装台预览三处背包渲染均已改用显隐后的平台栈。
- 服务端每秒广播一次权威平台状态，并在进入激活着装台、切换显隐时立即广播，兼容多人观察和迟加入客户端。
- Accessories 暂时仍作为虚拟背包存储与原生玩家渲染适配器；业务调用已收敛到 `BackpackPlatform`/`CombatBackpackItem` 适配边界，后续迁移到玩家附件或工作站数据时无需改功能模块。

NeoForge `r1529` 将背包装载数据迁入底衣：

- 底衣现在是背包模块、专用弹药、胶囊绑定和显隐状态的唯一持久化根；背包功能只在完整套装成立时激活，卸甲后数据随底衣物品保留。
- `BackpackPlatform.stack()` 改为读取底衣；`BackpackUpgradeData` 与 `BackpackAmmoData` 同时识别底衣载体，发射器、炮台、推进器、HUD 和技能树无需各自迁移。
- 首次加载会把旧 Accessories 虚拟背包中以 `mechaniciancombat_backpack_` 开头的组件复制到底衣，将迁移标记写入 `mechaniciancombat_suit_backpack_migrated`，随后清空虚拟背包弹药载荷并删除虚拟背包。
- 新增 `CombatBackpackFeatureRenderer`，背包模型直接由底衣数据生成渲染视图；背包/近战 rig 仍由 `CombatBackpackRigLayer` 处理。
- 移除战斗背包 Accessories 渲染器注册。`CombatBackpackItem` 的 Accessories API 仅保留为旧存档迁移适配，不再参与新建、运行状态或渲染。
- `jumpkit` 调试指令改为直接写入底衣，不再尝试装备独立背包物品。
- 底衣数据变更后会通过授权装备事务刷新头部装备组件，确保服务端持久化和多人客户端同步。
- `r1529` 已进入测试存档验证：日志记录旧背包成功迁移、着装台卸甲成功，未出现异常或崩溃。仍需用户确认背包模型、弹药、显隐和重新穿齐后的模块树视觉状态。

NeoForge `r1530` 保留卸甲后的装甲配件安装：

- 着装台的整套卸甲流程不再调用 `clearSuitParts()`，不会自动拆下 C1/C2/C3/T1/F1。
- 装甲配件仍完整保存在底衣的 `mechaniciancombat_suit_part_stacks`，与背包模块、弹药和显隐数据共存于同一底衣物品。
- 卸甲后只移除物理盔甲和底衣；重新着装同一底衣后，已装配件直接恢复。
- 配件返还仅由技能树中手动点击已激活节点触发，沿用现有前置联动：卸载 C1 同时卸载 C2，卸载 C3 同时卸载 T1。

NeoForge `r1531` 状态同步与底衣数据版本化：

- `BackpackPlatform` 改为 dirty 状态集合：状态变化立即入队，每 tick 只广播变化玩家，不再每秒执行全体玩家 × 全体观察者的 O(n²) 同步。
- 每 10 tick 对在线玩家执行一次 O(n) 安全校准，用于捕捉第三方代码直接更换外甲造成的状态变化。
- 登录时新客户端会收到所有在线玩家的背包状态；玩家自己的状态同时广播给已有观察者。
- 头盔开合状态同步采用相同模型：变化立即广播，每秒仅做低频校准，不再对所有观察者重发全部玩家。
- 弹药装填/消耗虽然会刷新底衣组件，但公共“解锁/显隐”状态未变化时不会再产生背包状态包。
- 底衣加入 `mechaniciancombat_suit_schema_version`，当前版本为 `2`。
- schema `<2` 的存档会先迁移旧 Accessories 虚拟背包，再将旧胸甲/腿甲/靴甲中的 C1/C2/C3/T1/F1 组件合并到底衣，最后写入版本 2。
- 重复登录不会重复执行迁移；实测日志只出现一次 `suit data schema 0 -> 2`。
- 新增 `ACCEPTANCE_MATRIX.md`，固定存档迁移、装甲装卸、背包数据、多人同步、状态性能与战斗回归的发布门槛。
- 当前阶段冻结新玩法扩张；未通过验收矩阵的新系统不得进入主线发布。

NeoForge `r1532` 工程健康与交付链补强：

- 删除内存态 `BackpackAmmoData.PENDING_RETURNS` 路径，改为世界持久化的 `BackpackAmmoReturnState` 事务账本。
- 待归还弹药记录包含事务 UUID、玩家 UUID、背包 ID、完整背包模板、归还物品和创建时间；相同背包重复入队会去重。
- 玩家断线不再丢弃待归还记录；重连后的 tick 会继续查找对应背包并完成归还。存档损坏的单条账本会安全跳过，不影响世界加载。
- NeoForge 构建现在自动生成 `MechanicianCombat-1.21.1-neoforge-1.0.0.jar.manifest.json`，记录 build、UTC 时间、源码 commit、dirty 状态、SHA-256、条目数、类数和嵌套类数。
- 新增 `tools\verify-artifact.ps1`，部署前比较源产物和测试端 jar 的 SHA、条目和类数量。
- 新增 `tools\check-runtime-health.ps1`，区分模组自身类加载失败与可选前置 Mixin 噪音，并输出机器可读健康结果。
- 新增 `TRIAGE_CARD.md`，固定 CNFE、Mixin、依赖超时、启动崩溃和弹药守恒的首个排查动作。
- `r1532` 已进入测试世界：source/deployed 哈希一致，模组类加载失败 0，server tick 异常 0，schema 未重复迁移。

NeoForge `r1533` 下轮技术修复与测试工具隔离：

- 待归还背包弹药事务增加指数退避：首次失败 20 秒后重试，逐次翻倍，最高 6 小时一次；缺失背包不再每 tick 扫描背包和附近掉落物。
- 背包模型渲染栈增加按游戏 tick 缓存，同一 tick 内不再重复创建 `ItemStack` 和复制完整组件数据；每 200 tick 清理陈旧缓存。
- `MeleeImpactPayload`、`CombatBackpackStatusPayload`、`SoulChainPayload` 对网络数组数量增加硬上限。
- 服务器停止时清理头盔同步、着装台会话、声音掩码及背包 dirty 状态。
- 头盔客户端状态在同步包缺失时回退读取已同步胸甲组件，修复重启后“逻辑闭合但视觉开启、必须按 G 刷新”的初始化竞态。
- 新增 `LocalTestTools`：冷却重置物品、实体删除物品、Recipe Editor 协议/菜单/命令仅在本机测试端标记存在时注册。
- 测试端标记路径：
  `config\mechaniciancombat-local-test-tools.enabled`。
- 普通工作目录验证 `LocalTestTools.enabled()=false`，NeoForge/Fabric 测试目录验证为 `true`；同一发布 jar 在无标记环境中不会暴露这些工具。
- `r1533` 已启动进入测试世界，artifact 哈希一致，mod class failure=0，server tick failure=0。

重要：`armor_integrated_hud_missing.txt` 是资源时代留下的“缺失清单”，其中部分文字已经落后于当前实现。例如它仍描述黑色空槽显示。**实现行为以 Java 绘制逻辑和最新用户要求为准，不以该 TXT 为最终事实源。**

## 8. 资源同步与导入流程

运行时资源根：

```text
Fabric:
D:\codex\mod\rebuild\mod\src\main\resources\assets\mechaniciancombat

NeoForge:
D:\codex\mod\rebuild\neoforge-port\src\main\resources\assets\mechaniciancombat
```

标准流程：

1. 在外部 `.bbmodel` / `.ase` 中核对骨骼名、pivot、Cube 父级、UV 和动画时间轴。
2. 导出 Geo 与 animation JSON，清除旧的同名组和旧贴图引用。
3. 将运行时资源分别写入 Fabric 和 NeoForge 资源目录。
4. 更新 Java 中的纹理、模型、动画、定位器和粒子常量。
5. 更新中英文 lang、item model、particle JSON、sounds.json。
6. 必要时更新 Mixin 配置。
7. 分别构建两端。
8. 检查 jar 内条目确实包含新资源。
9. 交由用户进行游戏内视觉和手感验证。

资源导入常见问题：

- Blockbench 导出可能改变父级组、pivot 或逐面 UV。
- 手动缩放父级组时，子 Cube 可能没有跟随预期缩放；应在 Geo JSON 和渲染器中同时核验。
- 旧 animation/geo/texture 未删除会与新资源叠加，表现为双重动画、zfighting、黑面或旧贴图残留。
- 序列帧 GIF 的帧数、每帧尺寸、空白区域和循环方式必须以源文件为准。
- 音效应是 Minecraft 支持的 OGG；需要单声道时必须转换，不能只改后缀。
- 粒子贴图尺寸要按实际像素大小换算，否则会显著偏大或偏小。
- `lightmap` 与实体前显示是两套问题；不要用移除 lightmap 解决所有遮挡。
- 实体前显示通常涉及 depth test / depth buffer / foreground renderer / stencil，纯粒子 JSON 不一定足够。

已有辅助脚本：

```text
tools\convert_thunder_hammer_animations.ps1
tools\sync_thunder_hammer_20261204.ps1
tools\prepare_war_banner_backpack_official.ps1
tools\rebuild_war_banner_backpack.ps1
tools\sync_kinetic_sword_animation.ps1
tools\export_thunder_hammer_raw_animation.ps1
```

脚本和手工导出都可能产生差异。使用前先阅读脚本输入路径，确认它写入的是 Fabric、NeoForge，还是两者同步。

## 9. 粒子、音效和多人隔离

粒子注册入口：

```text
TkGunParticles.java
```

主要客户端渲染：

```text
EnergyParticle.java
GolemEnergyParticle.java
ThunderParticle.java
ThunderBigParticle.java
ThunderBigChargeParticle.java
ExLaunchConvergeParticle.java
RoundAttackClientState.java
CycloneClientState.java
SkillSparkParticle.java
BackpackLockOnParticleRenderer.java
```

当前锤相关区分：

- `THUNDER_BIG_CHARGE`：GH-EX 蓄力期间锤定位器使用，引用旧版 `thunder_big_0..8`。
- `THUNDER_BIG`：EX 命中、落地与击飞结算使用，随机选择 `big_thunder1/2`。
- `EX_LAUNCH_CONVERGE`：被击飞实体飞行期间的跟随标记。
- `round_attack`：EX 地面冲击使用固定坐标，带轻微 Y 偏移防 z-fighting。
- GH-EX `stage3/4` 当前地面 `thunder_big @ effects` 时序为 `0.29167s`。

多人问题优先检查：

1. 是否只使用 `client.player` 或单例状态，导致所有玩家共享。
2. 动画选择是否使用当前渲染实体，而不是本地玩家。
3. 网络包是否包含实体 ID、动作 ID、来源玩家和目标玩家。
4. 粒子、音效是否在客户端全局播放，而不是围绕目标实体播放。
5. 状态清理是否只清理本地 UUID。

## 10. Mixin 与平台兼容

Mixin 配置：

```text
mod\src\main\resources\mechaniciancombat.mixins.json
mod\src\main\resources\mechaniciancombat.camera.mixins.json
neoforge-port\src\main\resources\mechaniciancombat.mixins.json
neoforge-port\src\main\resources\mechaniciancombat.camera.mixins.json
```

背包 GUI 使用运行时中间名，理由是不能直接写 Yarn 方法名：

```text
背景绘制 HEAD:
method_2389(Lnet/minecraft/class_332;FII)V

完整渲染 TAIL:
method_25394(Lnet/minecraft/class_332;IIF)V
```

修改 Mixin 注入点时，先核对目标环境的映射。Fabric 与 NeoForge 的编译名相同不代表运行期 descriptor 相同。

启动失败优先搜索：

```text
Mixin apply failed
InvalidInjectionException
NoSuchMethodError
NoClassDefFoundError
ClassCastException
Caused by
```

## 11. 日志与诊断

测试端可能产生多份 `latest.log`：

```text
D:\Game\mc\测试端\.minecraft\logs\latest.log
D:\Game\mc\测试端\.minecraft\versions\1.21.1-Fabric 0.18.2\logs\latest.log
D:\Game\mc\测试端\.minecraft\versions\1.21.1-neoforge\logs\latest.log
```

先按修改时间确认哪一份属于本次启动：

```powershell
Get-ChildItem 'D:\Game\mc\测试端\.minecraft' -Recurse -Filter 'latest.log' -File |
  Sort-Object LastWriteTime -Descending |
  Select-Object -First 5 FullName,LastWriteTime,Length
```

定位异常：

```powershell
$log = (Get-ChildItem 'D:\Game\mc\测试端\.minecraft' -Recurse -Filter 'latest.log' -File |
  Sort-Object LastWriteTime -Descending | Select-Object -First 1).FullName
rg -n -e 'ERROR' -e 'Exception' -e 'Mixin' -e 'Caused by' -e 'mechaniciancombat' $log
```

崩溃报告目录：

```text
D:\Game\mc\测试端\.minecraft\crash-reports
```

不要只看启动器摘要。启动器通常截断第一个真正异常；要回到对应实例的完整日志。

## 12. 双端同步检查

常见镜像源码：

```text
mod\src\main\java\...
neoforge-port\src\main\java\...
```

常用比较：

```powershell
& 'D:\GIT\cmd\git.exe' diff --no-index -- `
  'D:\codex\mod\rebuild\mod\src\main\java\com\tk\gun\GunStateMachine.java' `
  'D:\codex\mod\rebuild\neoforge-port\src\main\java\com\tk\gun\GunStateMachine.java'
```

资源比较：

```powershell
& 'D:\GIT\cmd\git.exe' diff --no-index -- `
  'D:\codex\mod\rebuild\mod\src\main\resources\assets\mechaniciancombat' `
  'D:\codex\mod\rebuild\neoforge-port\src\main\resources\assets\mechaniciancombat'
```

并非所有差异都是错误：

- Fabric 专用 API 与事件不同。
- NeoForge 使用 Mojang 映射和桥接层。
- 元数据、Mixin 配置和少量加载器资源不同。
- 构建工具与映射文件只存在于 NeoForge 子项目。

但以下内容通常必须一致：

- 玩法常量。
- 状态 ID。
- 网络包协议。
- 动画名与 Geo 骨骼名。
- 贴图路径。
- 粒子与音效 ID。
- 物品 ID 和语言键。

## 13. 新增武器/道具的推荐流程

以近战武器为例：

1. 在 `TkGun` 注册 item、资源名、伤害、动画时长、命中帧、突进和攻击范围常量。
2. 建立 Geo、animation、texture、item model 和 lang。
3. 在服务端注册攻击、技能、命中、CD 和网络同步。
4. 在 `BowgunRig` 添加第三人称动画选择；只覆盖资源实际拥有通道的骨骼。
5. 添加第一人称 state、Geo model 和 renderer。
6. 若需要特有粒子，在 `TkGunParticles` 注册，并添加客户端 particle class、JSON 和贴图。
7. 检查与枪械、锚、战旗、翻滚、跳跃和近战的互斥优先级。
8. Fabric 与 NeoForge 同步。
9. 两端构建。
10. 用户手动验证动画、判定和手感。

不要用旧武器动画“近似替代”作为最终方案。用户经常直接对照 Blockbench 时间轴和骨骼，残留旧动画会被识别。

## 14. 已知高风险区域

### 动画状态混合

一个动作“视觉不对”可能来自：

- 主 rig 与上层控制器同时写同一骨骼。
- 旧 transition 与 back-idle 同时恢复 idle。
- 第一人称与第三人称状态没有隔离。
- 父级组旋转/缩放没有被子组继承为预期结果。
- hitstop、动画速度倍率或网络延迟改变实际帧。

先确认哪个控制器最后写骨骼，再修资源。

### 视角与相机

相关文件：

```text
client\GunCamera.java
client\CameraPerspectiveTransition.java
client\FallbackShoulderCamera.java
client\ShoulderCouplingState.java
client\ShoulderSurfBridge.java
```

视角问题可能来自：

- 强制第一/第三人称切换。
- 服务端传送或 setYaw。
- 相机 decouple 后玩家仍按相机方向移动。
- 第一人称 FPA 相机与手持模型位置不一致。
- 平滑过渡尚未结束就再次切换。

修复时不要用肉眼参数覆盖状态规则，先确认相机模式与玩家朝向哪个是权威。

### 伤害、冷却与状态残留

- 服务端状态必须清理：下线、切物品、死亡、维度切换、取消技能。
- 属性 modifier 必须有稳定 ID 并成对添加/移除。
- 物品 CD、技能 CD、蓄力 stage、锁定目标、投掷物 owner 不应只保存在客户端。
- 修改闪避、冲刺、滑铲、过热和加速时，要一起检查状态超时。

### Git

- 当前改动量巨大，`git add -A` 前必须按功能分组检查。
- 不要为了构建成功删除未跟踪脚本或资源。
- 构建目录、测试 jar 和临时导出文件是否入库应先征求用户意见。
- 未经明确要求不要提交或推送。

## 15. 最近需要手动验收的改动

以下改动已有源码和构建产物，但仍应由用户在测试端确认：

`r1399-r1505` 的完整交接、关键参数和回归点见 `OPENCHAMBER_PROJECT1_HANDOFF.md`。其中重点包括三门重炮副手持有/背负、通用空投胶囊、迫击模式、F1 推进战靴、战斗背包重构、电浆弹、蹲射 A+B 真对齐及常态跳跃动画。

- **r1398 背包 A/B 组旋转/位移符号修复**：`CombatBackpackPoseAnimation` 对 Blockbench 原生导出的 Bedrock 动画（`ready` / `CD` / `aim` / `Maintenance`）按 GeckoLib 规则对 X/Y 旋转与 X 位移取反（保留已预取反的跳跃推进器片段不变），修复普通/召唤天线/自动/便携背包 A/B 舱盖反转与 B 组闭合翻转 180° 问题。
- **r1397 召唤天线实时准星标记 + 战旗背包动画彻底隔离**：
  - 召唤天线从展开阶段（`PHASE_SUMMON_READY` / `PHASE_SUMMON_ARMED`）起按钩锚逻辑实时标记准星附近 20 格内实体（不依赖头盔闭合）；二次按 X 锁定目标并直接施放召唤技能。
  - 战旗背包（`war_banner_backpack`）渲染期彻底跳过 `combat_backpack.animation.json` 采样、跳过推进器火焰 pass、跳过旧背包开关音效，消除旧开合/CD 动画混入。
- **r1391 破垒重炮遣迫胶囊与空降仓**：
  - 新增物品 `fortress_dispatch_capsule`（与 `golem_dispatch_capsule` 共用召唤天线下方槽位，冷却 20 秒）与实体 `fortress_drop_pod`（`FortressDropPodEntity` + `FortressDropPodGeoModel` + `FortressDropPodEntityRenderer`）；
  - 资源：`geo/entity/fortress_drop_pod.geo.json`、`animations/entity/fortress_drop_pod.animation.json`、`textures/entity/fortress_drop_pod.png`（128×64 合并贴图）、`textures/item/fortress_dispatch_capsule.png`、`sounds/drop_pod_drilling.ogg`；
  - 新增 `FortressCapsuleBindingData` 与 `FortressCapsuleBindingState`：任意 GUI 容器内胶囊与破垒重炮互相右键绑定（附魔音效 + `<玩家ID>：A1～A10/B1～B10...` 按玩家独立递增编号 + Tooltip 辨识 + 胶囊与背包双向同步）；生存模式未绑定或背包/未取出仓内找不到已绑定炮时禁止空降；仅手持已绑定的那把破垒炮时禁用空降；取出不限归属。
  - 需游戏内验收：容器内双向右键绑定与编号递增（A1..A10->B1）、手持未绑定 B 炮召唤已绑定 A 炮、手持已绑定 A 炮禁召唤、生存模式未绑定/缺枪禁止空降、每名玩家全维度仅同时存在 1 个空降仓、免疫剑 EX 拉取、0.125s 尘柱+5 格击退、任意玩家空手右键取出后 `gun` 隐藏且 2 秒淡出、天线 20 秒冷却。
- **r1390 逐岚之罡 EX6 拉取范围修复**：确认 `GS_ATK_6_EX` 连续多次释放时，命中半径（9 格）内、内圈外的实体每次均能正常拉取。
- **r1389 战甲整合 HUD 坐标修复**：确认肩盾 `(218/228/238, 327)` 与饱食度下排 `(346, 327)` 对齐 `HUD位置参照.png`。
- **r1388 状态机深度重构回归验收**：
  - 持枪/近战/蓄力/悬停中途切空手或切换武器，确认动作立即收尾、无失重或移动锁残留；
  - 逐岚之罡 EX 与驱雷怒钢 GH-EX 连段、击飞、重复触发无异常；
  - 单机切换存档（不重启游戏）后开火、瞄准、闪避、技能冷却正常，不被旧存档时间戳锁死；
  - 翻滚↔滑铲循环、专注快速蹲射、过热/退专注翻滚打断、静谧风暴跃迁落地与下落攻击手感；
  - 换弹/腰射停步瞬间上身动画不被全身 `idle` 覆盖；
  - 客户端与服务端均升级至 `r1388`（`GunStatePayload` 协议已改为位掩码编码）。
- 战甲整合 HUD 的创造/生存模式生命与饱食度显示。
- 生存模式原版生命、饱食度、护甲值、等级是否完全隐藏。
- 生命与饱食度满/半图与原版容器描边是否对齐。
- 战甲无耐久、连续 8% 减伤、64% 上限和受击后逐秒衰减。
- 战旗背包模型、UV、弹药槽、复活图腾和界面资源。
- 锤 GH-EX 蓄力、阶段释放、击飞、闪电粒子和地面冲击粒子。
- 锤信息 HUD 的蓄力等级/冷却文字与展开尾帧。
- 近战归位动画期间输入是否按当前定义被忽略。

手动验收时记录：

1. 测试端和 mod jar 版本。
2. Fabric 或 NeoForge。
3. 单人或多人。
4. 复现步骤。
5. 预期和实际表现。
6. 对应日志片段或截图。

## 16. 新 Agent 的最短接手路径

1. 阅读本文和 `机械师模组详细玩法介绍.txt`。
2. 执行 `git status --short`，确认并保留所有现有改动。
3. 根据任务选 Fabric 或 NeoForge 源码目录。
4. 用 `TkGun.State`、`GunStateMachine`、`TkGunServer`、`GunClientState`、`BowgunRig` 定位状态链。
5. 用资源名搜索 Java、Geo、animation、particle、sound 和 lang 的完整引用。
6. 同时修改两端，除非问题明确只属于一个加载器。
7. 构建并核对 jar 内容。
8. 启动或日志错误自行修复；游戏内视觉和手感提交用户测试。
9. 更新本文的“当前版本”和“最近改动”后再交接下一 Agent。

## 17. 交接文档维护要求

完成一轮有实质影响的改动后，至少更新：

- 当前构建号和测试端安装状态。
- 新增/删除的入口类。
- 新的网络协议或状态 ID。
- 新的关键资源路径。
- 已机器验证与仍待用户验证的项目。
- 新发现的 Git 风险或构建陷阱。

若本文与源码冲突，以当前源码、资源 JSON、服务端日志和用户最新明确要求为准；同时应修正本文，避免下一位 Agent 再次踩坑。
