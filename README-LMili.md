# Minepacks — LMili 适配版

- 原仓：https://github.com/GeorgH93/Minepacks （克隆时 HEAD `a7f64d1`，2026-12-22，版本 2.5.9.2）
- 协议：GPL-3.0，保留原仓 `LICENSE` 与署名（author: GeorgH93）
- 适配基准：MiliMCL/LMili-Plugin-Template 的 universal 调度抽象
  （PlatformDetector / SchedulerAdapter，LMili 统一调度、禁止自建线程）
- 上游已有 Folia 适配：全部调度经 FoliaLib（PCGF PluginLib 内 shaded，
  包名 `at.pcgf.libs.com.tcoded.folialib`）的 `PlatformScheduler` 中央入口，
  本次在该入口前加 LMili 分支，Folia/Bukkit 仍走 FoliaLib 原样。

## 改动清单（改 6 个文件，新增 10 个文件，另加本文件）

新增适配层 `Minepacks/src/at/pcgamingfreaks/Minepacks/Bukkit/lmili/scheduler/`：

- `Platform` / `Cancellable` / `SchedulerAdapter` / `PlatformDetector` /
  `BukkitSchedulerAdapter` / `FoliaSchedulerAdapter` / `LMiliSchedulerAdapter` /
  `Schedulers` 自模板（经 ChestSort 版，含 `runAsyncRepeating`）复制并改包名；
  检测顺序 LMili → Folia → Paper → Bukkit，Java 8 兼容。
- 与模板的差异：`FoliaSchedulerAdapter` 改为反射实现。本插件以
  bukkit 1.15.2 provided 编译，直接引用 Folia API 类型需引入
  Paper/Folia API 依赖，会与 bukkit 的 `org.bukkit` 类重复；
  该类仅在检测到 Folia 后才加载（实际 Folia 路径仍走 FoliaLib，
  此适配器为 universal 层完整性保留）。
- 新增门面 `MinepacksScheduler`：提供上游实际用到的 FoliaLib 子集
  （`runNextTick` / `runLater` / `runTimer` / `runAsync` / `runAtEntity` /
  `runAtEntityLater` 两种重载 / `cancelTask` / `cancelAllTasks`），
  句柄类型由 `WrappedTask` 换为适配层 `Cancellable`。
  LMili 上：nextTick/later 走统一调度延迟，timer 走重复任务，
  atEntity 先延迟再跳实体所属线程，`cancelAllTasks` 取消门面跟踪的
  全部句柄；非 LMili 全部委托 FoliaLib，行为不变。
  Consumer 任务在 LMili 上收到自己的句柄（极端情况下立即执行的
  async 任务可能收到 null，现有调用点均忽略该参数）。

调度调用改走门面（调用点代码本身未改，仅类型变化）：

- `Bukkit/Minepacks.java`：`getScheduler()` 返回类型
  `PlatformScheduler` → `MinepacksScheduler`，onEnable 时构造门面
  （仍创建 FoliaLib 供非 LMili 委托）。
- `Bukkit/CancellableRunnable.java`：`task` 字段与 `getScheduler()`
  返回类型同步更换（CooldownManager / ItemsCollector 继承此）。
- `Database/UnCacheStrategies/Interval.java`、`IntervalChecked.java`：
  `task` 字段类型 `WrappedTask` → `Cancellable`。

构建与描述文件：

- `Minepacks/pom.xml`：新增 `io.github.xucy10:lmili-api:26.2-R0.3`
  （provided，Maven Central）。
- `Minepacks/resources/plugin.yml`：已有 `folia-supported: true`，
  新增 `mili-supported: true`。
- 新增 `Minepacks/resources/lmili.json`：id `georgh93.minepacks`，
  通用插件声明 `"mainClass":"at.pcgamingfreaks.Minepacks.Bukkit.Minepacks"`，
  trust `LOCAL`，dependencies `[]`，version `2.5.9.2`。
  resources 目录开启 filtering，lmili.json 无占位符，原样进 jar。

## 已知限制（未改，如实记录）

- PCGF PluginLib 本体（依赖 PCGF_PluginLib 插件提供，含 FoliaLib 与
  更新器等）可能自带线程，未审查未改；LMili 上 FoliaLib 仍会被构造
  （仅作非 LMili 委托持有），其构造是否有线程副作用未验证。
- Standalone/Release shade 变体会 relocate
  `at.pcgamingfreaks.Minepacks` 包；`PlatformDetector` 里反射实例化
  适配器的类名字符串是否被 shade 同步改写未验证，Standalone 变体
  在 LMili 上的适配器加载需构建后确认。Normal 变体不受影响。
- BadRabbit/Bootstrap-Paper 组件未动；lmili.json 的 mainClass 指向
  Normal 变体主类。

## 验证结果

- 项目构建（Maven）未完成：依赖含 PCGF PluginLib 的 SNAPSHOT
  （pcgf-repo），本机无缓存、经代理未尝试全量构建。
  构建命令（有网时）：`mvn -DskipTests package`。
- javac 验证通过（Java 8 目标，`-source 8 -target 8`）：适配层 8 个文件 +
  `MinepacksScheduler` 门面 + `CancellableRunnable`，FoliaLib 的
  `PlatformScheduler`/`WrappedTask` 用按调用点推断签名的最小 stub，
  `Minepacks` 主类用最小 stub；classpath 为 paper-api 26.3 +
  lmili-api 26.2-R0.3（本地 jar），18 个 class。
  注意：FoliaLib 真实接口签名未经 jar 核对（本地无 PluginLib jar），
  若与 stub 推断不符，构建期会在门面委托处报错，需按真实签名微调。
- 全量源码 javac 未完成（PluginLib/Lombok 等依赖未凑齐）。
- 未做 LMili 实机运行验证。
