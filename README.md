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
