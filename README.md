# Mechanician Combat

Minecraft **1.21.1** third-person combat & mechanician equipment mod supporting both **NeoForge** and **Fabric** from a single unified codebase.

## 一键构建（NeoForge + Fabric）

### 环境要求
- **JDK 21**（`java -version` 为 21）
- 可访问 Maven Central / FabricMC / NeoForged / Modrinth / Mojang 官方源的网络环境

### 构建命令

```bash
git clone https://github.com/OrcosD-art/MechanicianCombat.git
cd MechanicianCombat

# Windows (PowerShell / CMD)
.\gradlew.bat build

# Linux / macOS
./gradlew build
```

也可单独构建某个平台：

```bash
# 仅构建 NeoForge 1.21.1
./gradlew buildNeoForge

# 仅构建 Fabric 1.21.1
./gradlew buildFabric
```

构建产物默认输出在 `build/libs/`：
- `MechanicianCombat-1.21.1-neoforge-1.0.0.jar`
- `MechanicianCombat-1.21.1-fabric-1.0.0.jar`

> 首次构建会自动拉取 Minecraft 1.21.1、官方映射表、Yarn/Intermediary、NeoForge/Fabric API 及前置依赖并缓存至 `build/`；后续增量构建通常在数十秒内完成。

## 实机开发热重载

### 1. 资源热重载（`F3 + T`，免重启刷新动画/模型/贴图/音效）
```bash
# 将仓库 assets 目录链接到游戏实例的 resourcepacks/
./gradlew setupDevResourcePack -PgameDir="<你的 Minecraft 实例目录>"
```
在游戏内启用 `MechanicianCombat-DevHotReload` 资源包并置顶后，修改 `.animation.json` / `.geo.json` / 贴图可直接按 **`F3 + T`** 实时刷新（客户端已挂载 `SynchronousResourceReloader` 自动清理模型与姿势缓存）。

### 2. Java 代码热替换（JDWP HotSwap）
启动测试端时在 JVM 参数中加入：
```text
-agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=*:5005
```
修改方法体代码后执行（增量编译 + 自动重映射 + 推送运行中 JVM）：
```bash
# NeoForge 1.21.1
./gradlew hotswapNeoForge

# Fabric 1.21.1
./gradlew hotswapFabric
```
> 标准 JDK 21 HotSwap 支持修改方法体逻辑与数值；修改 Mixin、注册表项或增删字段/方法需重启游戏（使用 JBR 21 并附加 `-XX:+AllowEnhancedClassRedefinition` 可进一步支持增删字段与方法）。

## 运行时前置依赖（Minecraft 1.21.1）

### NeoForge 1.21.1
- **NeoForge** `>= 21.1.150`
- **GeckoLib** `>= 4.8.0`（推荐 `4.9.3+`）
- **Accessories** `>= 1.1.0-beta.54+1.21.1`（含 `oωo-lib`）
- 可选增强：Better Combat、Combat Roll、Shoulder Surfing Reloaded、Cloth Config

### Fabric 1.21.1
- **Fabric Loader** `>= 0.16.0` & **Fabric API**
- **GeckoLib** `>= 4.8.0`（推荐 `4.9.3+`）
- **Accessories** `>= 1.1.0-beta.54+1.21.1`（含 `oωo-lib`）
- 可选增强：Combat Roll、Shoulder Surfing Reloaded

## License

MIT
