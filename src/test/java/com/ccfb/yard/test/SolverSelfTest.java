package com.ccfb.yard.test;

import com.ccfb.yard.app.ExampleScenarios;
import com.ccfb.yard.io.BayFileParser;
import com.ccfb.yard.model.PlanMove;
import com.ccfb.yard.model.Solution;
import com.ccfb.yard.model.SolveStatus;
import com.ccfb.yard.model.WeightClass;
import com.ccfb.yard.model.YardProblem;
import com.ccfb.yard.engine.PlanValidator;
import com.ccfb.yard.solver.AdaptiveSolver;
import com.ccfb.yard.solver.BeamSolver;
import com.ccfb.yard.solver.ExactDfsSolver;
import com.ccfb.yard.solver.GreedySolver;
import com.ccfb.yard.solver.MultiGreedySolver;
import com.ccfb.yard.solver.RestartGreedySolver;
import com.ccfb.yard.solver.SolveBudget;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * 零依赖自测：手工基准的最优值断言、校验器篡改检测、examples/ 解析与端到端求解、
 * 随机实例“任何返回计划必须合法”的性质测试。
 * 直接运行 main；全部通过退出码 0，否则 1。
 */
public final class SolverSelfTest {

    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) throws Exception {
        testWeightParsing();
        testHandCraftedOptima();
        testValidatorTampering();
        testExampleFiles();
        testRandomProperties();

        System.out.println();
        System.out.println("==================================================");
        System.out.println(" 自测结果: " + passed + " 通过, " + failed + " 失败");
        System.out.println("==================================================");
        System.exit(failed == 0 ? 0 : 1);
    }

    private static void testWeightParsing() {
        section("重量级解析");
        check(WeightClass.parse("HEAVY") == WeightClass.HEAVY, "HEAVY");
        check(WeightClass.parse("重") == WeightClass.HEAVY, "中文 重");
        check(WeightClass.parse("2") == WeightClass.MEDIUM, "数字 2=MEDIUM");
        check(WeightClass.parse("l") == WeightClass.LIGHT, "小写 l=LIGHT");
        boolean threw = false;
        try {
            WeightClass.parse("EXTRA");
        } catch (IllegalArgumentException e) {
            threw = true;
        }
        check(threw, "非法重量级抛异常");
    }

    private static void testHandCraftedOptima() {
        section("手工基准场景的已知最优值");
        SolveBudget budget = new SolveBudget(3_000, 100_000, 80);

        assertExact(ExampleScenarios.classicChoice(), budget, 1, 0, "经典落列选择");
        assertGreedyCost(ExampleScenarios.classicChoice(), 1, 0, "经典场景贪心");

        assertExact(ExampleScenarios.substitutionZero(), budget, 0, 0, "顶替零翻箱");
        assertExact(ExampleScenarios.substitutionBuried(), budget, 2, 0, "顶替双被压");
        assertGreedyCost(ExampleScenarios.substitutionBuried(), 2, 0, "顶替双被压贪心");

        Solution reefer = assertExact(ExampleScenarios.reeferForced(), budget, 1, 1, "冷藏硬约束取舍");
        check(reefer.validation().issues().isEmpty(), "冷藏场景计划无校验问题");
        // 计划中每一次冷藏箱翻箱的目标列都必须带插座（校验器已兜底，这里再显式查一遍）
        YardProblem rp = ExampleScenarios.reeferForced();
        for (PlanMove m : reefer.moves()) {
            if (m.type() == PlanMove.Type.RELOCATE && rp.containerById(m.containerId()).reefer()) {
                check(rp.layout().hasReeferSocket(m.toColumn()),
                        "冷藏箱 " + m.containerId() + " 翻到插座列 " + (m.toColumn() + 1));
            }
        }

        assertExact(ExampleScenarios.heavyLightChoice(), budget, 1, 0, "重压轻规避");
        assertGreedyCost(ExampleScenarios.heavyLightChoice(), 1, 0, "重压轻场景多策略贪心");

        Solution dead = new ExactDfsSolver(budget).solve(ExampleScenarios.capacityDeadlock(), budget);
        check(dead.status() == SolveStatus.INFEASIBLE,
                "容量死锁判定 INFEASIBLE（实际=" + dead.status() + "）");
    }

    private static void testValidatorTampering() {
        section("校验器对篡改/违规计划的检测");
        SolveBudget budget = new SolveBudget(3_000, 100_000, 80);

        // 1) 把冷藏箱的翻落目标从插座列改成无插座列
        YardProblem reefer = ExampleScenarios.reeferForced();
        Solution good = new ExactDfsSolver(budget).solve(reefer, budget);
        int dryCol = -1;
        for (int c = 0; c < reefer.layout().columns(); c++) {
            if (!reefer.layout().hasReeferSocket(c)) {
                dryCol = c;
                break;
            }
        }
        check(dryCol >= 0, "冷藏篡改用例存在无插座列");
        List<PlanMove> tampered = new ArrayList<>();
        for (PlanMove m : good.moves()) {
            if (m.type() == PlanMove.Type.RELOCATE && "RB".equals(m.containerId())) {
                tampered.add(PlanMove.relocate("RB", m.fromColumn(), dryCol, false));
            } else {
                tampered.add(m);
            }
        }
        var report = PlanValidator.validate(reefer, tampered);
        check(!report.valid() && report.issues().stream().anyMatch(i -> i.contains("插座")),
                "冷藏箱落到无插座列被检出: " + report.issues());

        // 2) 首步强取列顶但不满足当前请求的箱子
        YardProblem classic = ExampleScenarios.classicChoice();
        List<PlanMove> badOrder = List.of(PlanMove.retrieve(0, "B2", 0));
        var r2 = PlanValidator.validate(classic, badOrder);
        check(!r2.valid() && r2.issues().stream().anyMatch(i -> i.contains("不满足当前请求")),
                "违反装船顺序/顶替规则被检出: " + r2.issues());

        // 3) 箱号与列顶不符
        List<PlanMove> badTop = List.of(PlanMove.retrieve(0, "NO_SUCH_BOX", 0));
        var r3 = PlanValidator.validate(classic, badTop);
        check(!r3.valid() && r3.issues().stream().anyMatch(i -> i.contains("顶部无箱") || i.contains("顶部实际为")),
                "列顶箱号不符被检出: " + r3.issues());

        // 4) 源列目标列相同
        List<PlanMove> sameCol = List.of(PlanMove.relocate("B2", 0, 0, false));
        var r4 = PlanValidator.validate(classic, sameCol);
        check(!r4.valid() && r4.issues().stream().anyMatch(i -> i.contains("其他列")),
                "同列翻箱被检出: " + r4.issues());

        // 5) 合法计划必须通过
        check(PlanValidator.validate(classic,
                new MultiGreedySolver().solve(classic, budget).moves()).valid(),
                "贪心合法计划通过校验");
    }

    private static void testExampleFiles() throws Exception {
        section("examples/ 样例文件解析与端到端求解");
        Path dir = Paths.get(System.getProperty("examples.dir", "examples"));
        if (!Files.isDirectory(dir)) {
            dir = Paths.get("../examples");
        }
        if (!Files.isDirectory(dir)) {
            System.out.println("  SKIP 未找到 examples 目录（工作目录=" + Paths.get("").toAbsolutePath() + "）");
            return;
        }
        SolveBudget budget = new SolveBudget(5_000, 150_000, 100);
        try (var stream = Files.list(dir)) {
            List<Path> files = stream.filter(p -> p.getFileName().toString().endsWith(".txt")).sorted().toList();
            check(!files.isEmpty(), "examples 下存在 .txt 样例 (" + files.size() + " 个)");
            for (Path f : files) {
                String name = f.getFileName().toString();
                YardProblem p = BayFileParser.parseFile(f);
                Solution greedy = new MultiGreedySolver().solve(p, budget);
                Solution adaptive = new AdaptiveSolver(budget).solve(p, budget);

                if (name.toLowerCase().contains("deadlock")) {
                    check(adaptive.status() == SolveStatus.INFEASIBLE,
                            name + " 死锁样例自适应判定 INFEASIBLE（实际 " + adaptive.statusText() + "）");
                    Solution exact = new ExactDfsSolver(budget).solve(p, budget);
                    check(exact.status() == SolveStatus.INFEASIBLE,
                            name + " 死锁样例精确搜索穷尽确认 INFEASIBLE");
                    continue;
                }

                check(greedy.planValid(), name + " 贪心计划合法 (" + greedy.cost().metricText() + ")");
                check(adaptive.planValid(), name + " 自适应计划合法 (" + adaptive.cost().metricText()
                        + ", " + adaptive.statusText() + ")");

                Integer expected = expectedFlipsForExample(name);
                if (expected != null && p.containerCount() <= 26) {
                    Solution exact = new ExactDfsSolver(budget).solve(p, budget);
                    check(exact.status() == SolveStatus.OPTIMAL && exact.cost().flips() == expected,
                            name + " 精确最优翻箱=" + expected + "（实际 " + exact.cost().flips()
                                    + ", " + exact.statusText() + "）");
                    check(exact.cost().compareTo(greedy.cost()) <= 0,
                            name + " 精确代价不劣于贪心");
                }
            }
        }
    }

    private static Integer expectedFlipsForExample(String fileName) {
        String n = fileName.toLowerCase();
        if (n.contains("classic")) {
            return 1;
        }
        if (n.contains("substitution-zero")) {
            return 0;
        }
        if (n.contains("substitution-buried")) {
            return 2;
        }
        if (n.contains("reefer-forced")) {
            return 1;
        }
        if (n.contains("heavy-light")) {
            return 1;
        }
        return null;
    }

    private static void testRandomProperties() {
        section("随机实例性质测试（合法性 + 求解器稳定性 + 不可行识别）");
        SolveBudget smallBudget = new SolveBudget(3_000, 100_000, 60);
        int solved = 0;
        int infeasible = 0;
        for (int i = 1; i <= 12; i++) {
            YardProblem p = ExampleScenarios.randomScale(1000L + i, 3 + (i % 3), 3 + (i % 2),
                    8 + (i % 5), 6 + (i % 4));
            Solution greedy = new MultiGreedySolver().solve(p, smallBudget);
            Solution restart = new RestartGreedySolver(16, 47110L).solve(p, smallBudget);
            Solution beam = new BeamSolver(smallBudget).solve(p, smallBudget);
            Solution exact = new ExactDfsSolver(smallBudget).solve(p, smallBudget);
            Solution adaptive = new AdaptiveSolver(smallBudget).solve(p, smallBudget);

            // 安全不变量：任何声称 OPTIMAL/FEASIBLE 的结果都必须通过独立回放校验
            for (Solution s : List.of(greedy, restart, beam, exact, adaptive)) {
                if (s.status() == SolveStatus.OPTIMAL || s.status() == SolveStatus.FEASIBLE) {
                    check(s.planValid(),
                            "随机小例#" + i + " " + s.solverName() + " 返回计划经校验合法: "
                                    + s.cost().metricText());
                }
            }

            if (adaptive.planValid()) {
                solved++;
                check(restart.planValid(),
                        "随机小例#" + i + " 重启贪心可行: " + restart.cost().metricText());
                if (exact.planValid() && greedy.planValid()) {
                    check(exact.cost().compareTo(greedy.cost()) <= 0,
                            "随机小例#" + i + " 精确解不劣于贪心 (" + exact.cost().flips()
                                    + " vs " + greedy.cost().flips() + " 翻)");
                }
            } else if (adaptive.status() == SolveStatus.INFEASIBLE) {
                infeasible++;
                check(exact.status() == SolveStatus.INFEASIBLE,
                        "随机小例#" + i + " 自适应与精确搜索一致判定不可行");
                check(i == 3, "固定种子 1003 锁定为容量/顺序死锁实例");
            } else {
                check(false, "随机小例#" + i + " 自适应状态异常: " + adaptive.status()
                        + " / " + adaptive.message());
            }
        }
        check(solved >= 10, "12 个随机小例中至少 10 个求得合法计划（实际 " + solved + "）");
        check(infeasible >= 1, "至少 1 个随机实例被精确穷尽确认不可行（实际 " + infeasible + "）");

        SolveBudget largeBudget = new SolveBudget(6_000, 200_000, 80);
        for (int i = 0; i < 4; i++) {
            YardProblem p = ExampleScenarios.randomScale(2000L + i, 6 + (i % 3), 5,
                    26 + i * 4, 20 + i * 3);
            Solution restart = new RestartGreedySolver(24, 47110L).solve(p, largeBudget);
            Solution adaptive = new AdaptiveSolver(largeBudget).solve(p, largeBudget);
            check(restart.planValid(),
                    "随机大例#" + i + " (" + p.containerCount() + "箱/" + p.requests().size()
                            + "请求) 重启贪心合法: " + restart.cost().metricText()
                            + " " + restart.elapsedMs() + "ms");
            check(adaptive.planValid(),
                    "随机大例#" + i + " 自适应计划合法: " + adaptive.cost().metricText()
                            + " [" + adaptive.statusText() + "] " + adaptive.elapsedMs() + "ms");
        }
    }

    private static Solution assertExact(YardProblem p, SolveBudget budget,
                                       int expectedFlips, int expectedHl, String label) {
        Solution s = new ExactDfsSolver(budget).solve(p, budget);
        check(s.planValid(), label + " 精确计划通过校验");
        check(s.status() == SolveStatus.OPTIMAL,
                label + " 状态 OPTIMAL（实际 " + s.statusText() + "）");
        check(s.cost().flips() == expectedFlips,
                label + " 最优翻箱数=" + expectedFlips + "（实际 " + s.cost().flips() + "）");
        check(s.cost().heavyLightPlacements() == expectedHl,
                label + " 重压轻次数=" + expectedHl + "（实际 " + s.cost().heavyLightPlacements() + "）");
        return s;
    }

    private static void assertGreedyCost(YardProblem p, int flips, int hl, String label) {
        Solution s = new MultiGreedySolver().solve(p, SolveBudget.defaults());
        check(s.planValid(), label + " 贪心计划合法");
        check(s.cost().flips() == flips && s.cost().heavyLightPlacements() == hl,
                label + " 贪心代价=(" + flips + "," + hl + ")（实际 ("
                        + s.cost().flips() + "," + s.cost().heavyLightPlacements() + ")）");
    }

    private static void section(String title) {
        System.out.println();
        System.out.println("── " + title + " ──");
    }

    private static void check(boolean cond, String msg) {
        if (cond) {
            passed++;
            System.out.println("  PASS " + msg);
        } else {
            failed++;
            System.out.println("  FAIL " + msg);
        }
    }
}
