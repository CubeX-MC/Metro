# 调度兼容层收敛记录（MR-C01，2026-10-18）

> 2026-10-20 后续：共享原生 tick API 已补齐，Railway tick 入口改为插件级 scheduler 转发；
> 下文“无 tick 访问器”为本批当时的边界。当前状态与证据见
> [`Railway/docs/scheduler-tick-api-2026-10-20.md`](../../Railway/docs/scheduler-tick-api-2026-10-20.md)。

本文件记录 Metro / Railway 的 `LegacySchedulerAdapter` 调用面收敛批次：
剩余**调度**调用点全部迁到 `cubex-scheduler` 的 `CubexScheduler` 原生 API；
不能等价迁移的辅助能力（同步传送、tick 计数）继续保留并写明理由。
两侧清单同形维护：本文件（Metro）与 `Railway/docs/scheduler-convergence-2026-10-18.md`。

## 结论

- 两侧 `src/main` 中已**没有** `SchedulerUtil.globalRun/entityRun/regionRun/asyncRun/cancelTask`
  的调度调用点。剩余 `SchedulerUtil` 调用只有两类辅助能力（见"明确保留"），不是调度器入口。
- 周期任务（`period > 0`）与一次性任务在本批一起迁移。逐项核对后，Bukkit 零延迟语义可以等价表达：
  `Bukkit.getScheduler().runTaskTimer(delay = 0, period = N)` 的首次执行在下一 tick，
  `CubexScheduler.run*Timer` 把 delay/period 夹紧到 `>= 1` 后同样是下一 tick / 每 N tick；
  Folia 侧旧适配器本来也把 delay 夹到 `>= 1`，因此不是不可等价迁移的保留项。
  旧适配器的 `period <= 0 → 一次性` 分支在 `TrainScheduler` / `TrainDisplayController`
  的 `period <= 0L` 分支里显式保留，行为不变。
- 迁移后任务句柄类型从 `Any?`／`BukkitTask` 统一为 `CubexTask`，取消统一走
  `CubexTask.cancel()`；组件 shutdown 逐项取消，插件级 `CubexScheduler` 通过
  `CubexPlugin.bind` 在关闭时 `cancelAll()`。

## 迁移清单（Metro）

> 行号为迁移前基线定位；迁移后同文件行号有 ±几行偏移。

| 文件:行 | 调用形态 | 语义域 | 迁移后 |
|---|---|---|---|
| `Metro.kt:171` | `SaveCoordinator` 回调 `asyncRun(...,0L)` | async | `taskScheduler.runAsync(command)` |
| `PlayerInteractListener.kt`（字段初始化） | 1200 tick 周期清理 pending 矿车 | global periodic | `runGlobalTimer(task,1200,1200)`，句柄 `CubexTask?`，`shutdown()` 调 `cancel()` |
| `PlayerInteractListener.kt:140` | 点击冷却后移除 `lastInteractTime`（延迟一次性） | entity delayed | `runAtEntityLater(player,task,cooldown/50)` |
| `PlayerInteractListener.kt:414` | 延迟生成矿车（区域延迟一次性） | region delayed | `runAtLocationLater(location,task,spawnDelay)` |
| `PlayerMoveListener.kt`（持续/首次显示 3 处） | actionbar / title / countdown 周期任务 | entity periodic | `runAtEntityTimer(player,task,0,interval)`；任务表改 `MutableMap<UUID,CubexTask>`；任务内自取消与 quit/shutdown 均 `cancel()` |
| `VehicleListener.kt:117` | 下车后延迟移除矿车 | region delayed | `runAtLocationLater(location,task,despawnDelay)` |
| `PortalManager.kt:249` | 传送门延迟移除源矿车 | entity delayed | `runAtEntityLater(sourceCart,task,teleportDelay)` |
| `PortalManager.kt:261` | 目的地区块延迟传送 | region delayed | `runAtLocationLater(destination,task,teleportDelay)` |
| `PortalManager.kt:281` | 客挂载完成后 2 tick 回写 | region delayed | `runAtLocationLater(destination,task,2L)` |
| `RailProtectionManager.kt:199` | Folia 分区块扫描（立即） | region immediate | `runAtLocation(location,task)` |
| `TrainDisplayController.kt:271` | 列车显示任务（一次性/周期共用 helper） | entity one-shot/timer | `period <= 0 → runAtEntityLater`；否则 `runAtEntityTimer` |
| `TrainMovementTask.kt:105` | 实体线程上移除矿车并取消会话 | entity immediate | `runAtEntity(minecart,task)` |
| `TrainScheduler.kt:15-18` | 会话任务统一入口（一次性/周期） | entity one-shot/timer | `runAtEntityLater` / `runAtEntityTimer`；`tasks` 取消改 `CubexTask.cancel()` |
| `SoundUtil.kt:61` | 按音符逐条延迟播放（区域延迟一次性） | region delayed | 方法参数收窄为 `Metro`；`runAtLocationLater(player.location,task,totalDelay)` |
| `BedrockArrivalSync.kt:52` | 停止矿车每 2 tick 归零速度（周期） | entity periodic | `runAtEntityTimer(minecart,tick,2,2)`；句柄表改 `CubexTask`；任务内自取消 `cancel()` |
| `BedrockMountSync.kt:27/53` | 下车后再传送（实体延迟一次性） | entity delayed | 参数收窄为 `Metro`；`runAtEntityLater(player,task,delay)` |
| `BedrockMountSync.kt:68` | 传送后回主 region 重新挂载 | region delayed | `runAtLocationLater(destination,task,remountDelay)` |
| `bedrock/BedrockCompatibility.kt` | 构造参数由 `Plugin` 收窄为 `Metro` | - | 以拿到插件级调度器，不新建调度器实例 |

## 迁移清单（Railway）

| 文件:行 | 调用形态 | 语义域 | 迁移后 |
|---|---|---|---|
| `Metro.kt:216` | 自动保存回调 `asyncRun(...,0L)` | async | `taskScheduler.runAsync(command)` |
| `PlayerInteractListener.kt`（字段初始化） | 1200 tick 周期清理 pending | global periodic | `runGlobalTimer`，`CubexTask?` + `cancel()` |
| `PlayerInteractListener.kt:125` | 点击冷却记录清理 | entity delayed | `runAtEntityLater` |
| `PlayerInteractListener.kt:468` | 延迟生成矿车 | region delayed | `runAtLocationLater` |
| `PlayerMoveListener.kt`（3 处） | actionbar / title / countdown 周期 | entity periodic | `runAtEntityTimer`；任务表 `CubexTask` |
| `VehicleListener.kt:110` | 下车后延迟移除矿车 | region delayed | `runAtLocationLater` |
| `PortalManager.kt:275` | 传送门延迟移除源矿车 | entity delayed | `runAtEntityLater` |
| `PortalManager.kt:287/307` | 目的地传送/回写（延迟一次性） | region delayed | `runAtLocationLater` |
| `LineServiceManager.kt:52` | 服务心跳（每 tick 全局周期） | global periodic | `runGlobalTimer(task,1,1)`；`heartbeat: CubexTask?` + `cancel()` |
| `ServicePortalTransfer.kt:35/124` | 传送门前暂停的延迟恢复 | global delayed | `runGlobalLater(task,delay)`；`TrainInstance.portalTask: CubexTask?` |
| `EntityModelController.kt:203` | 视觉模型传送失败后延迟退役 | entity delayed | `runAtEntityLater(cart,task,1L)` |
| `LeashCoupler.kt:120/167/176/215` | 绳结 dummy 移动/失败清理/批量移除 | entity immediate/delayed | `runAtEntity` / `runAtEntityLater(...,1L)` |
| `MountAwareTeleportUtil.kt:30/56/84` | 下车/回挂的延迟传送 | entity/region delayed | 参数收窄为 `Metro`；`runAtEntityLater` / `runAtLocationLater` |
| `RailwayEntityLifecycleListener.kt:23/54` | 区块加载后延迟回收 tagged 残留 | entity delayed | `runAtEntityLater(entity,task,1L/40L)` |
| `BoardingFallback.kt:25/82` | 玩家线程重试上车/失败提示 | entity delayed | `runAtEntityLater(player,task,1L)`；保留 retired 回调作为实体退役时的失败提示 |
| `PluginChunkTickets.kt:62` | 区块 ticket 同步到所属 region | region immediate | `runAtLocation(center,action)` |
| `ServiceBoarding.kt:70` | 挂载确认延迟复核 | entity delayed | `runAtEntityLater(player,task,retired,1L)` |
| `TrainInstance.kt:622` | Folia 下按实体应用初始速度 | entity immediate | `runAtEntity(cart,task)` |
| `TrainMovementTask.kt:99` | 实体线程移除矿车并取消会话 | entity immediate | `runAtEntity(cart,task)` |
| `TrainDisplayController.kt:437` | 显示任务 helper | entity one-shot/timer | `period <= 0 → runAtEntityLater`；否则 `runAtEntityTimer` |
| `TrainScheduler.kt:15-18` | 会话任务统一入口 | entity one-shot/timer | 同 Metro |
| `SoundUtil.kt:61` | 音符序列延迟播放 | region delayed | 参数收窄为 `Metro`；`runAtLocationLater` |

## 明确保留（不是"没做完"，是语义不能等价迁移）

1. **同步传送 `SchedulerUtil.teleportEntity`**
   - 调用点：Metro `VehicleListener`、`BedrockMountSync`；Railway `EntityModelController`、`LeashCoupler`、`MountAwareTeleportUtil`。
   - 理由：Paper 旧路径是对实体**同步** `entity.teleport(...)`，且调用点都在该实体/区域的归属线程上；
     `CubexScheduler.teleportAsync` 在 Paper 走 FoliaLib 的 `teleportAsync` 语义（异步传送），
     会改变挂载/绳结/乘客树在同一 tick 的可见性。无 Folia 运行期证据前保留旧实现。
   - 后续：若迁移，需要 Folia + Paper 双端"传送后同 tick 挂载/绳结"回归。
2. **tick 计数 `SchedulerUtil.getCurrentTick()` / `ensureTickCounter()`**（仅 Railway）
   - 理由：`cubex-scheduler` 没有 tick 访问器；旧适配器在 Paper 反射 `Bukkit.getCurrentTick`，
     在 Folia 用插件级每 tick 计数。移植计数逻辑需要新的共享 API，超出本批范围。
   - 后续：如需删除，先把 tick 计数并入 `cubex-scheduler` 并补 Folia 测试。
3. **`SchedulerUtil` 调度方法本体与 `LegacySchedulerAdapter`**
   - 生产调用点已清零；保留为兼容 shim（`SchedulerUtilTest` 仍覆盖旧 fallback 语义），
     以便外部/迟到的调用方在有 Folia 证据前仍能工作。删除是独立的清理任务，不能以
     "import 消失"作为 MR-C01 关闭依据。
4. **`VersionUtil.isFolia()`**：原本经 `SchedulerUtil.isFolia()` 间接使用，本批直接把
   `SchedulerUtil.isFolia()` 调用点改为 `VersionUtil.isFolia()`（同一静态检测，行为不变），
   不算调度迁移，只是去掉对兼容层的依赖。

## 行为等价性核对

- **延迟语义**：`run*Later(..., delay)` 在 Paper 为下一 tick/延迟 tick，在 Folia 为实体/区域归属线程调度；
  与旧适配器的 `runTaskLater` / `runAtEntityLater` / `runAtLocationLater` 分支一致。
- **周期任务**：见"结论"中的 Bukkit 零延迟推导；`period <= 0` 的一次性分支显式保留。
- **取消**：所有任务句柄现在是 `CubexTask`；`ManagedCubexTask.cancel()` 用 `AtomicBoolean` 保证幂等，
  取消会同时取消底层 native handle 并从插件任务表移除。任务内自取消（actionbar countdown、
  Bedrock 归零 tick）只调用自身 `cancel()`，不递归调度。
- **禁用**：`CubexScheduler.create/bindTo` 已把 `cancelAll()` 绑到 `CubexPlugin` 关闭链；
  各组件 `shutdown()` 先取消自身句柄（`TrainScheduler`、actionbar 表、心跳、portal 任务、
  pending 清理任务等），随后 `cancelAll()` 兜底。
- **Paper 实体退役语义**：原生 entity 任务经 FoliaLib 在 Paper 上也会在实体失效时跳过/触发 retired，
  旧适配器在 Paper 上是无条件 Bukkit 任务。这是**有意的收敛**：按 `docs/architecture.md`
  的 Scheduler Policy，实体工作不应在已退役实体上执行；调用点原有的 `isValid`/`isOnline`
  防御仍然保留。需要"实体退役后仍必须执行"的清理若再出现，应使用
  `runAtEntityLater(entity, task, retired, delay)` 的 retired 分支，而不是退回旧适配器。
- **Railway 归属边界**：`ServiceRuntime` 等 Folia 归属判断未改动；本批只把调度入口换成原生 API，
  没有改变"谁在哪个线程执行"的判定。

## 测试与验证（2026-10-18）

新增/调整：
- Metro `TrainSchedulerTest`：一次性/周期分支都断言原生 `runAtEntityLater` / `runAtEntityTimer` 与 `CubexTask.cancel()`。
- Metro `BedrockArrivalSyncTest` / `BedrockCompatibilityTest`：周期归零任务与取消、退役；传送走保留的
  `SchedulerUtil.teleportEntity`（静态 mock 保留）。
- Metro `PlayerMoveTitleTest`：周期显示任务 `runAtEntityTimer`，退出/关闭时取消；禁用时零调度。
- Metro `PlayerInteractListenerExtendedTest`、`TrainDisplayControllerTest/ExtendedTest`、
  `PortalManagerTest`、`RailProtectionManagerTest`、`VehicleListenerTest`：改用插件级调度器 mock。
- Railway `TrainSchedulerTest`、`ServicePortalTransferTest`、`MountAwareTeleportUtilTest`、
  `PluginChunkTicketsTest`、`PortalManagerTest`：同形调整。
- Metro 651 项测试、Railway 730 项测试全部通过（0 失败/错误/跳过）；两侧 `:build :jarGate` 通过。

## 未覆盖 / 后续

- 本批没有 Folia 实机回归：实体/区域 timer、retired 分支、任务内自取消的线程语义只有单测与
  Paper/Spigot 等价推导。建议在现有 Folia 26.1.2 验收矩阵中补一轮：
  周期显示任务、Bedrock 归零、传送门延迟、心跳任务取消/停服。
- 旧适配器 shim 与 `SchedulerUtilTest` 的删除、同步传送/tick 计数的替代 API 属于后续批次。
