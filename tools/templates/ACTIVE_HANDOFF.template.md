---
task_id: YYYY-MM-DD-short-topic
updated_at: YYYY-MM-DD
last_owner: codex        # codex | gemini | user_test
next_owner: gemini       # codex | gemini | user_test
status: queued           # queued | in_progress | waiting_verify | done | blocked
build: rXXXX-YYYY-MM-DD
deployed: false
artifact_sha256: ""
---

# 当前任务接力棒（ACTIVE_HANDOFF）

## 原始用户指令

> 完整保留用户本轮原始指令，不改写其意图。

## 本棒目标

- 用一句话说明最终交付结果。
- 明确本棒负责的阶段：方案 / 源码修改 / 审查 / 构建 / 部署 / 用户测试。

## 范围与文件

- 允许修改：`neoforge-port/...`
- 禁止修改：Frozen `mod/`（Fabric `r1506`）
- 关联源码/资源：

## 外部资源指针（仅 Codex 读取）

- 源目录 / 文件：
- 目标运行时路径：

## 导出回执（涉及外部资产时由 Codex 回填）

- 贴图/模型/音效的尺寸、坐标、时长、骨骼、定位器等客观读数。

## 上一棒已完成

- 列出已完成修改与已执行验证。
- 未实际执行的构建、部署、人工测试不得标记为完成。

## 下一棒动作

- [ ] 按 `next_owner` 明确列出下一步。
- [ ] 列出需要保持的边界与不得覆盖的现有改动。
- [ ] 列出必须回写的记录与验收结果。

## 关联文件与归档

- 规则总则：`AGENTS.md`
- 详细归档：`handoff/YYYY-MM-DD-<topic>.md`
- 涉及源码：

## 接棒回执（每次接棒后追加）

- 验证者：
- 验证日期：
- 已核对元数据：
- 已核对路径/产物：
- 状态保持或切换：
