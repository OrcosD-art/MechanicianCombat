# Mechanician Combat 项目交接

> 快照日期：2026-12-06
> 适用对象：继续维护 Fabric / NeoForge 双端版本的 Codex 或人工开发者
> 工作区：`D:\codex\mod`
> Git 仓库：`D:\codex\mod\rebuild`

## 1. 接手前必读

这是长期迭代形成的战斗与动画模组，代码、资源和测试环境都包含大量未提交改动。接手后先保留现状，再定位问题。

必须遵守以下规则：

1. **不要执行 `git reset --hard`、`git checkout --`、全仓清理或覆盖式合并。**
2. 当前构建与测试端版本：NeoForge 为 `r1465`（Fabric 暂停更新，保持在 `r1421`；Git `main` 同步至 `r1465`）。
3. Fabric 与 NeoForge 是两套源码。**当前 Fabric 端已暂停更新（停留在 `r1421`）**，后续迭代仅修改、构建并部署 NeoForge 端（`D:\codex\mod\rebuild\neoforge-port`），直至用户要求恢复双端同步。
4. 修改源码使用补丁工具，避免格式化整个仓库。
5. 非启动崩溃、视觉、手感和游戏内功能验证由用户手动测试。Agent 只可对构建、日志、Mixin 崩溃、资源引用等可机器验证事项下结论。
6. 用户环境使用中文和 PowerShell。路径含中文或空格时要使用 `-LiteralPath` 或单引号。
7. 未经用户明确要求，不要提交或推送 GitHub。

## 2. 当前版本与产物

| 项目 | 当前值 |
|---|---|
| Minecraft | 1.21.1 |
| Java | 21 |
| Mod ID | `mechaniciancombat` |
| Java 包 | `com.tk.gun` |
| 分支 | `main` |
| 远端 | `https://github.com/OrcosD-art/MechanicianCombat.git` |
| Fabric 产物 | `D:\codex\mod\rebuild\dist\MechanicianCombat-r1421.jar` |
| NeoForge 产物 | `D:\codex\mod\rebuild\neoforge-port\dist\MechanicianCombat-1.21.1-neoforge-1.0.0.jar` |

测试端已安装：

```text
Fabric:
D:\Game\mc\测试端\.minecraft\versions\1.21.1-Fabric 0.18.2\mods\MechanicianCombat-r1421.jar (暂停更新)

NeoForge:
D:\Game\mc\测试端\.minecraft\versions\1.21.1-neoforge\mods\MechanicianCombat-1.21.1-neoforge-r1465.jar
```

旧版 `r1387` 备份位于 `D:\codex\mod\rebuild\backups\r1387-before-state-machine-refactor-20261205`（含双端源码与 jar）；测试端旧包分别保存在 `mods\.mod-backups\pre-r1388`～`pre-r1465`。

注意：

- `r1465` 是本地构建/迭代标识，不等于 Git 提交或正式 release。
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

安装新版本前，把旧 mod 移入对应 `mods\.mod-backups\pre-rXXXX`。安装到工作区外可能需要用户授权。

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

`TkGun.State` 同时服务枪械和近战。已包含：

```text
IDLE, AIM, RUN, FIRE, OVERHEAT, INSPECT, SLIDE, ROLL,
SLIDE_READY, AIM_FAST, AIM_SLIDE, AIM_HOLD, OVER, RELOAD,
AIM_ROLL, ROLL_TO_IDLE, MELEE, SKILL_JUMP,
FORTRESS_SKILL_*, FALL_ATTACK, FALL_ATTACK_RECOVERY, ROLL_TO_RUN
```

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
