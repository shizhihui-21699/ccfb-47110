# 码头堆场配箱 / 翻箱优化模块（Java 17 参考实现）

> 场景：码头堆场场桥（RTG/ASC）装船作业。船方给了**装船顺序**，需要在一个堆场贝位内
> 按顺序一箱箱取出；压在目标箱上方的箱子只能**翻到同一贝的其他列**。要排出
> **翻箱次数尽量少**的取箱/落箱顺序，同时满足每列堆高上限、冷藏箱只能进带电源插座的列、
> 尽量避免重箱压轻箱；同一卸货港且同一重量级的箱子出箱时可以互相顶替。
>
> 本仓库是该配箱模块的 Java 重写参考实现：零外部依赖、纯 JDK 17、自带 154 项断言自测、
> 独立计划校验器、三种求解器与自适应门面、文本实例格式与 CLI / 演示程序。

---

## 1. 问题形式化

### 1.1 输入

- **贝位布局 `BayLayout`**：`C` 列；每列堆高上限 `cap[c]`（默认统一上限，可单列覆盖）；
  布尔数组 `reeferSocket[c]` 标记该列是否有冷藏电源插座。
- **初始堆存**：每列一个自底向上的 `Container` 序列。箱子属性：
  `id`（全局唯一）、`dischargePort`（卸货港）、`weightClass ∈ {LIGHT, MEDIUM, HEAVY}`
  （rank 1/2/3）、`reefer`（是否冷藏）。
- **装船顺序 `List<LoadRequest>`**：严格按下标 `0..n-1` 依次服务；每条请求含
  `(port, weightClass)`，可选 `reeferRequired`（船位要求冷藏）。

### 1.2 动作（搜索空间中的全部合法原子操作）

1. **出箱 `RetrieveAction(c)`**：取出第 `c` 列**列顶**且满足当前请求的箱子，请求下标推进。
2. **翻箱 `RelocateAction(from, to)`**：把 `from` 列的列顶箱移到 `to` 列（`to ≠ from`，
   同贝其他列），且落位后不超 `cap[to]`；若箱子是冷藏箱，则 `reeferSocket[to]` 必须为真。

> 动作生成器 `Actions.legalActions` 枚举上述全部动作——包括“为腾位而做的辅助翻箱”
> （移动任意列顶箱，而不只是当前目标的阻挡箱），因此精确搜索是完备的。

### 1.3 约束分层

| 类别 | 约束 | 处理方式 |
|---|---|---|
| 硬约束 | 严格按装船顺序；只能取列顶；翻箱仅限同贝其他列；列堆高上限；冷藏箱只能落插座列；顶替键 = 卸货港 + 重量级（冷藏要求为请求可选硬属性） | 动作生成时强制；`PlanValidator` 独立重放逐条裁定，违规计划一律不得作为结果 |
| 软目标 | 重箱直接压轻箱（`rank( moved ) > rank( 新列顶 )`）尽量避免 | 计入第二目标分量，贪心评分与搜索代价均显式建模 |
| 主目标 | 翻箱（倒箱/Rehandle/Relocation）次数最少 | 字典序第一分量；每次翻箱 +1 |

### 1.4 目标函数与“求不到最优时接受什么解”的判据

翻箱是码头最贵的作业之一（一次额外的场桥循环、移动与等待），而重压轻是堆存质量/安全偏好。
因此本实现采用**字典序代价**：

```
Cost = (翻箱数 F, 重压轻落箱次数 H)   按 F 优先、H 次优比较
```

即：**宁可多承受一次重压轻落箱，也不多翻一次箱**（例如 `examples/04-reefer-forced.txt`
中，直接翻冷藏阻挡箱得到 `(1 翻, 1 重压轻)`；先辅助挪走中箱再翻可得到 `(2 翻, 0 重压轻)`，
字典序下接受前者）。如果现场更看重堆存质量，只需把 `Cost.compareTo` 改为加权和
`F*W_FLIP + H*W_HL` 或调整 `GreedySolver.DestinationPolicy` 的因子顺序，框架无需改动。

由于该问题是经典 **Block/Container Relocation Problem（CRP）** 的带约束扩展，状态空间随
箱数指数增长，生产贝位（常见 30–60 箱）无法保证秒级证明最优。本模块采用**分级验收策略**
（这是题目委托的工程判断）：

1. **所有返回计划必须合法**：由 `PlanValidator` 在初始布局上独立重放全部作业，
   校验顺序/顶替/列顶/同贝/堆高/插座/代价标记；`Solution.of` 会把任何校验失败的结果
   降级为 `FAILED`，调用方永远拿不到“求解器自称可行但实际违规”的计划。
2. **小贝位（≤ 26 箱且 ≤ 8 列）走精确求解**：`ExactDfsSolver` 在动作图上做
   DFS + 分支限界 + 规范状态记忆化支配 + 可采纳下界剪枝，默认预算 5 s / 30 万节点；
   预算内穷尽则返回 `OPTIMAL`（给出已证明的字典序最优值），预算截断则返回当前最好可行解
   并标注 `FEASIBLE`（精确搜索以三策略贪心计划为暖启动 incumbent，结果不会比贪心差）。
3. **大贝位走高质量启发式对拍**：`MultiGreedySolver`（三种落箱评分策略）、
   `RestartGreedySolver`（24/48 次固定种子随机平局重启，毫秒级）、`BeamSolver`
   （动作层束搜索，束宽可调）三者结果经同一校验器筛选，`AdaptiveSolver` 取字典序最优。
   返回 `FEASIBLE` 并附带根状态翻箱下界与耗时，供调度员判断是否人工介入。
4. **不可行要明确报告**：精确搜索穷尽动作图仍无终局时返回 `INFEASIBLE`（CLI 退出码 2），
   典型成因是全场无空闲堆位的容量死锁、或冷藏阻挡箱无第二个插座列可翻——可据此反馈
   船方/堆场调整配载或插座分配。

实测中，手工构造的 6 个基准场景精确值全部命中（1 / 0 / 2 / (1,1) / 1 / 不可行）；
12 个确定性随机小例中 11 个被精确求解并证明最优，另 1 个（种子 1003）被精确穷尽确认为
真正的死锁；4 个 26–38 箱随机大例上重启贪心均在毫秒级给出合法计划。

---

## 2. 算法要点

### 2.1 状态与代价

- `BayState`：每列 `ArrayList<Container>`（末元素为列顶），外加 `nextRequest`。
  `copy()` 深拷贝列结构（箱子不可变，共享引用安全）；`key()` 生成
  `请求下标@列0箱id(底>顶)|列1...` 的规范键用于记忆化/去重。
- `Cost(flips, heavyLightPlacements)`：不可变值对象，实现字典序 `Comparable`。
  翻箱动作的增量在 `RelocateAction.apply` 中按**落位后实际邻接**重算重压轻标记，
  与校验器口径一致。

### 2.2 贪心（`GreedySolver`）

每条请求：

1. 若存在**列顶且可顶替当前请求**的箱子，按前瞻评分选一个直接出箱：
   优先“出箱后新露出的列顶正好满足下一条请求”，其次优先消耗冷藏箱（其落位列受限），
   再按列号确定性兜底；随机模式下评分并列者随机。
2. 否则在所有可顶替箱中选**上方阻挡数最少**的目标，把其列顶阻挡箱翻走。
3. 落列评分元组 `DestScore`（均越小越好），三种策略仅调整因子字典序：
   - `futureRehandle`：目标列顶箱的最早需求下标早于被翻箱 → 被翻箱以后会再次挡箱，
     几乎必然多一次翻箱（最强信号）；
   - `hlViolation / hlDelta`：是否形成重压轻及重量级差；
   - `slackAfter`：落位后剩余堆高余量（优先保留灵活性）；
   - `col`：列号，保证完全确定。

`RestartGreedySolver` 用固定种子（`47110 + r*1000003`）轮换三种策略并在并列候选中随机，
多次重启取最优——结果可复现，且能跳出确定性平局的次优选择。

### 2.3 精确分支限界（`ExactDfsSolver`）

- 完备动作图上的深度优先搜索；每个子节点使用状态副本 + 不可变路径列表，无撤销副作用。
- 剪枝：
  - **incumbent 字典序剪枝**：累计代价已不优于当前最好计划即返回（代价沿路径单调不减）；
  - **可采纳下界** `Actions.immediateLowerBoundFlips`：当前请求的任一可顶替箱上方
    最少压着多少箱，就是服务该请求前至少要翻走的数量；
  - **记忆化支配**：同一规范状态若已以不更大的累计代价到达过，后到路径被支配；
  - 死状态（当前请求已无匹配箱）立即返回；
  - 时间（默认 5 s）、节点（默认 30 万）、深度三重预算，触发后标注 `FEASIBLE`。
- 动作排序：取箱优先（尽快推进请求、收紧 incumbent），翻箱按平衡评分升序，
  使暖启动之后的第一次深入就容易得到高质量 incumbent。

### 2.4 束搜索（`BeamSolver`）

按动作层展开，同层用状态键去重（保留累计代价最小者），排序键为
`累计翻箱 + 当前请求强制下界`、累计重压轻、请求进度、状态键；每层保留束宽 `W`
（默认 120）。超时或深度上限内未到终局时回退平衡贪心，保证总有合法输出。
束搜索在部分小例上能追平精确最优（如随机小例 #4/#10），在大例上因单层启发式较弱
可能不如重启贪心——`AdaptiveSolver` 会自动比较并取最优，这也是保留多求解器对拍的原因。

### 2.5 独立校验（`PlanValidator`）

不从求解器信任任何结论：从 `YardProblem` 初始状态重放 `PlanMove` 列表，逐步检查
请求序号、列顶箱号、顶替匹配、列号范围、源≠目标、堆高上限、冷藏插座，并重新统计
翻箱数与重压轻次数、核对作业记录里的 `heavyOnLight` 标记。自测中专门用 5 类篡改计划
验证它能全部检出。

---

## 3. 目录结构

```
workspace/
├── README.md                     # 本文档
├── build.gradle / settings.gradle# Gradle 构建（零依赖，release 17）
├── compile.sh / build.sh         # javac 编译 / 编译+运行自测
├── demo.sh / cli.sh              # 运行演示 / 命令行求解
├── examples/                     # 7 个文本实例（5 个手工基准 + 1 个现场样例 + 1 个死锁）
└── src/
    ├── main/java/com/ccfb/yard/
    │   ├── model/                # WeightClass, SubKey, Container, LoadRequest,
    │   │                         # BayLayout, YardProblem, Cost, PlanMove, Solution...
    │   ├── engine/               # BayState, Action/Retrieve/Relocate, Actions,
    │   │                         # PlanValidator, ValidationReport
    │   ├── solver/               # Solver, SolveBudget, GreedySolver, MultiGreedySolver,
    │   │                         # RestartGreedySolver, BeamSolver, ExactDfsSolver,
    │   │                         # AdaptiveSolver
    │   ├── io/BayFileParser.java # 文本实例解析
    │   └── app/                  # YardCli, Demo, ExampleScenarios, ReportPrinter
    └── test/java/com/ccfb/yard/test/SolverSelfTest.java  # 154 项断言自测（自带 main）
```

---

## 4. 构建与运行

需要 JDK 17+（本机验证用 Homebrew OpenJDK 17.0.21；脚本会自动探测
`JAVA_HOME`、`/opt/homebrew/opt/openjdk@17` 或 PATH 上的 `javac`）。

```bash
# 方式一：脚本（推荐，零配置）
./build.sh            # 编译 main+test 并运行 154 项自测（退出码即测试结果）
./demo.sh             # 运行端到端演示（6 个手工场景 + 2 个随机规模对比，约 24s）
./cli.sh examples/06-yard-bay-sample.txt --solver multi

# 方式二：Gradle
gradle compileJava          # 编译
gradle selfTest             # 运行自测
gradle demo                 # 运行演示
gradle run --args='examples/06-yard-bay-sample.txt --solver auto --time-ms 3000'
```

CLI 用法：

```bash
java -cp build/classes com.ccfb.yard.app.YardCli <实例文件> \
    [--solver auto|greedy|multi|exact|beam] \
    [--time-ms 8000] [--nodes 300000] [--width 120] [--quiet] [--help]
# 退出码：0=得到经校验的可行/最优计划；2=确认不可行；1=用法/解析/系统错误
```

### 实测输出摘录

`examples/01-classic-choice.txt`（精确求解，7 个搜索节点证明最优）：

```
求解器: exact-dfs-bnb-optimal | 状态: 最优(已证明) | 耗时: 1 ms
代价: 1 次翻箱 / 0 次重压轻落箱 | 根状态翻箱下界: 1
校验: 校验通过：翻箱 1，重压轻落箱 0，完成请求 4
作业计划（共 5 步）:
   1. 翻箱 B2[PUSHA/重]：列1 → 列3
   2. 出箱 T0[CNSHA/轻] ← 列1，满足装船顺序第 1 项（CNSHA/轻）
   3. 出箱 T1[PUSHA/中] ← 列2，满足装船顺序第 2 项（PUSHA/中）
   4. 出箱 B2[PUSHA/重] ← 列3，满足装船顺序第 3 项（PUSHA/重）
   5. 出箱 T3[USNY/重] ← 列3，满足装船顺序第 4 项（USNY/重）
```

`examples/06-yard-bay-sample.txt`（6 列 / 16 箱 / 12 请求，含单列堆高覆盖、
两个冷藏插座列、顶替与多个被压目标）三策略贪心 7 ms 给出 19 步计划
（**7 翻、1 次重压轻，校验通过**），其中冷藏阻挡箱 `C03` 第一步即翻到插座列 5：

```
   1. 翻箱 C03[PUSHA/中/冷藏]：列3 → 列5（冷藏→插座列）
   ...
  10. 翻箱 E02[PUSHA/重/冷藏]：列5 → 列3（冷藏→插座列）  ⚠重压轻
  ...
  16. 出箱 E02[PUSHA/重/冷藏] ← 列3，满足装船顺序第 10 项（PUSHA/重/冷藏要求）
```

随机规模对比（`demo.sh` 场景 7/8，固定种子可复现）：

| 实例 | 规模 | 三策略贪心 | 重启贪心×48 | 束搜索 w=120 | 自适应选用 |
|---|---|---|---|---|---|
| 种子 47110 | 8 列×上限5，34 箱 / 28 请求 | 18 翻 / 1 HL，~0 ms | **16 翻 / 1 HL，4 ms** | 25 翻，1217 ms | 重启贪心 16 翻 |
| 种子 20261203 | 10 列×上限6，54 箱 / 44 请求 | 31 翻 / 8 HL，~0 ms | **31 翻 / 4 HL，2 ms** | 39 翻 / 4 HL，10.2 s（跑满预算） | 重启贪心 31 翻 / 4 HL |

> 说明：束搜索在小实例上常能达到精确最优，但动作层束的排序启发式在大实例上不稳定；
> 自适应门面始终对所有求解器结果做独立校验并取字典序最优，因此线上默认路径是
> “重启贪心（秒级/毫秒级）+ 小贝位精确证明 + 束搜索补充”。

---

## 5. 实例文件格式

```text
# 注释以 # 开头；列号一律 1-based（程序内部转 0-based）
bay BAY-07
columns 6
max-height 5
height-limit 4=3            # 可选：单列堆高上限覆盖
reefer-columns 3,5         # 可选：带冷藏电源插座的列

column 1                    # 列块内每行一个箱子，书写顺序 = 自底向上
  A01 CNSHA LIGHT
  A02 PUSHA HEAVY
  A03 CNSHA MEDIUM
column 3
  C01 PUSHA HEAVY REEFER   # 第 4 段 REEFER/RF/冷藏 标记冷藏箱
  ...

request CNSHA LIGHT         # 装船顺序，逐条严格执行
request PUSHA HEAVY REEFER  # 请求第 3 段 REEFER 表示该船位必须冷藏箱
```

重量级接受 `LIGHT/MEDIUM/HEAVY`、`L/M/H`、`1/2/3`、`轻/中/重`。
也支持不带 `request` 关键字的裸请求行 `卸货港 重量级 [REEFER]`。
`examples/` 下 7 个文件均可直接 `cli.sh` 运行；`07-capacity-deadlock.txt`
是满列死锁样例，`--solver exact` 返回 `INFEASIBLE`、退出码 2。

---

## 6. 自测覆盖（`SolverSelfTest`，154 项断言）

- 重量级解析与异常；
- 6 个手工场景的**已知最优代价**（含 `OPTIMAL` 状态与重压轻分量）、死锁 `INFEASIBLE`；
- 校验器对 5 类篡改/违规计划的检出（冷藏落无插座列、违反顺序/顶替、列顶箱号不符、
  同列翻箱、合法计划必须通过）；
- `examples/` 全部 7 个文件解析 + 端到端求解，前 5 个基准文件断言精确最优翻箱数，
  死锁文件断言不可行；
- 12 个确定性随机小例：安全不变量（任何 `OPTIMAL/FEASIBLE` 结果必须 `planValid`）、
  精确解不劣于贪心、种子 1003 锁定不可行；
- 4 个 26–38 箱随机大例：重启贪心与自适应计划全部合法。

---

## 7. 接入真实 TOS / 场桥系统的扩展点

1. **多贝分解**：当前 `YardProblem` 是单贝模型；真实系统按贝位切分装船顺序段与
   贝内箱集合，各贝独立调用 `AdaptiveSolver`（可并行），再由调度层合并场桥任务。
   跨贝翻箱在题目中明确禁止（“只能翻到同一贝的其他列”），故分解不损失题意最优。
2. **DTO 映射**：把 TOS 的箱号/港代码/重量吨/冷藏插座主数据映射到
   `Container / BayLayout / LoadRequest`；`WeightClass` 阈值可由实际重量吨规则
   （如 <8t 轻、8–20t 中、>20t 重）在映射层确定。
3. **目标加权**：若现场把重压轻视为硬规则或赋予不同权重，将 `Cost` 改为加权标量并在
   所有比较点统一；也可把场桥移动距离（同贝列间距离、是否需要大车移动）加入第三分量。
4. **执行闭环**：`PlanMove` 已是与设备指令一一对应的作业序列（取箱/翻箱 + 源列/目标列），
   可直接翻译为 TOS/ACS 指令；执行前用 `PlanValidator` 再校验一次，执行中按实际箱位
   偏差触发重算（本求解器是纯函数式、无状态，重算成本低）。
5. **性能与规模**：当前实现为教学/参考规模优化（单 JVM、毫秒~秒级、零依赖）；
   若单贝达到上百箱或需要全港多贝联合优化，可把 `ExactDfsSolver` 替换为
   A*/IDA* + 更强下界、或引入 CP-SAT/ILP（动作/状态建模相同，`PlanValidator` 与
   实例格式可原样复用），启发式层 `RestartGreedySolver` 可作为 warm start 与对照。
