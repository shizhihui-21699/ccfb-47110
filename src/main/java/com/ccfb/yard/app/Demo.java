package com.ccfb.yard.app;

import com.ccfb.yard.model.Solution;
import com.ccfb.yard.model.YardProblem;
import com.ccfb.yard.solver.AdaptiveSolver;
import com.ccfb.yard.solver.BeamSolver;
import com.ccfb.yard.solver.ExactDfsSolver;
import com.ccfb.yard.solver.MultiGreedySolver;
import com.ccfb.yard.solver.RestartGreedySolver;
import com.ccfb.yard.solver.SolveBudget;

/**
 * 端到端演示：六个手工基准场景（含已知最优与不可行死锁）+ 两个确定性随机规模实例，
 * 对比多策略贪心 / 精确分支限界 / 束搜索 / 自适应门面的结果与耗时。
 *
 * <p>运行：{@code java -cp build/classes com.ccfb.yard.app.Demo}（或用 demo.sh）。
 */
public final class Demo {

    public static void main(String[] args) {
        System.out.println("==============================================================");
        System.out.println(" 码头堆场场桥配箱/翻箱求解模块 —— Java 参考实现演示");
        System.out.println(" 目标字典序: 翻箱次数最少 → 重压轻落箱最少；硬约束: 堆高/冷藏插座/同贝翻列/装船顺序");
        System.out.println("==============================================================");

        SolveBudget exactBudget = new SolveBudget(5_000, 200_000, 120);
        SolveBudget scaleBudget = new SolveBudget(10_000, 300_000, 120);

        int idx = 0;
        for (ExampleScenarios.Named named : ExampleScenarios.handScenarios()) {
            idx++;
            System.out.println();
            System.out.println("########## 场景 " + idx + "：" + named.name() + " ##########");
            System.out.println(named.description());
            YardProblem p = named.problem();
            System.out.print(ReportPrinter.layoutSummary(p));
            System.out.println("初始贝位快照（垂直方向为堆层，顶部在上；列标 R=冷藏插座）:");
            System.out.print(ReportPrinter.initialSnapshot(p));
            System.out.println();

            Solution greedy = new MultiGreedySolver().solve(p, exactBudget);
            Solution exact = new ExactDfsSolver(exactBudget).solve(p, exactBudget);

            System.out.println("[多策略贪心] " + greedy.statusText() + " | "
                    + greedy.cost().metricText() + " | " + greedy.elapsedMs() + " ms");
            System.out.println("[精确搜索 ] " + exact.statusText() + " | "
                    + exact.cost().metricText() + " | " + exact.elapsedMs() + " ms"
                    + (exact.provenLowerBoundFlips() != null
                            ? " | 根下界=" + exact.provenLowerBoundFlips() : ""));

            if (named.expectedOptimalFlips() >= 0) {
                boolean ok = exact.status() == com.ccfb.yard.model.SolveStatus.OPTIMAL
                        && exact.cost().flips() == named.expectedOptimalFlips();
                System.out.println("[基准断言] 期望最优翻箱=" + named.expectedOptimalFlips()
                        + "，实际=" + exact.cost().flips()
                        + " → " + (ok ? "符合 ✓" : "不符合 ✗"));
            } else {
                boolean ok = exact.status() == com.ccfb.yard.model.SolveStatus.INFEASIBLE;
                System.out.println("[基准断言] 期望判定不可行，实际=" + exact.statusText()
                        + " → " + (ok ? "符合 ✓" : "不符合 ✗"));
            }

            // 打印精确（或不可行）报告与完整计划
            System.out.println(ReportPrinter.solutionReport(p, exact, true));
        }

        // 随机中等规模：自适应 vs 束搜索 vs 贪心
        System.out.println();
        System.out.println("########## 场景 7：随机中等规模（种子 47110，8 列 × 上限 5） ##########");
        YardProblem mid = ExampleScenarios.randomScale(47110L, 8, 5, 34, 28);
        runScaleComparison(mid, scaleBudget, true);

        System.out.println();
        System.out.println("########## 场景 8：随机大规模压力（种子 20261203，10 列 × 上限 6） ##########");
        YardProblem big = ExampleScenarios.randomScale(20261203L, 10, 6, 54, 44);
        runScaleComparison(big, scaleBudget, false);

        System.out.println();
        System.out.println("==============================================================");
        System.out.println(" 验收策略小结：");
        System.out.println(" 1) 硬约束（堆高上限、冷藏仅插座列、同贝其他列、装船顺序、顶替规则）");
        System.out.println("    由独立回放校验器逐条重放裁定，任何返回计划必须 valid=true；");
        System.out.println(" 2) ≤26 箱且 ≤8 列的贝位走精确分支限界，预算内穷尽则返回 OPTIMAL；");
        System.out.println(" 3) 更大贝位用三策略贪心 + 束搜索对拍，取校验通过的字典序最优可行解；");
        System.out.println(" 4) 精确穷尽仍无解 → INFEASIBLE（可据此反馈船方/堆场调整配载）；");
        System.out.println(" 5) 预算截断且仅有启发式解 → FEASIBLE 并标注未证明最优，");
        System.out.println("    翻箱数与根下界/多策略结果对比，供调度员判断是否人工介入。");
        System.out.println("==============================================================");
    }

    private static void runScaleComparison(YardProblem p, SolveBudget budget, boolean printPlan) {
        System.out.print(ReportPrinter.layoutSummary(p));
        Solution greedy = new MultiGreedySolver().solve(p, budget);
        Solution restart = new RestartGreedySolver(48, 47110L).solve(p, budget);
        Solution beam = new BeamSolver(budget).solve(p, budget);
        Solution adaptive = new AdaptiveSolver(budget).solve(p, budget);

        System.out.println("[三策略贪心] " + greedy.statusText() + " | "
                + greedy.cost().metricText() + " | " + greedy.elapsedMs() + " ms | valid="
                + greedy.planValid());
        System.out.println("[重启贪心×48] " + restart.statusText() + " | "
                + restart.cost().metricText() + " | " + restart.elapsedMs() + " ms | valid="
                + restart.planValid());
        System.out.println("[束搜索    ] " + beam.statusText() + " | "
                + beam.cost().metricText() + " | " + beam.elapsedMs() + " ms | valid="
                + beam.planValid());
        System.out.println("[自适应门面] " + adaptive.solverName() + " → " + adaptive.statusText()
                + " | " + adaptive.cost().metricText() + " | " + adaptive.elapsedMs()
                + " ms | valid=" + adaptive.planValid());
        System.out.println(ReportPrinter.solutionReport(p, adaptive, printPlan));
    }
}
