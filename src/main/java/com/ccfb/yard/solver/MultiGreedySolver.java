package com.ccfb.yard.solver;

import com.ccfb.yard.model.Cost;
import com.ccfb.yard.model.Solution;
import com.ccfb.yard.model.YardProblem;

/**
 * 多策略贪心：依次运行三种落箱评分策略，返回经校验后字典序代价最小的可行计划。
 * 单次耗时为三次线性贪心之和，是所有其他求解器的暖启动/兜底。
 */
public final class MultiGreedySolver implements Solver {

    @Override
    public String name() {
        return "multi-greedy";
    }

    @Override
    public Solution solve(YardProblem problem, SolveBudget budget) {
        long t0 = System.nanoTime();
        Solution best = null;
        for (GreedySolver.DestinationPolicy policy : GreedySolver.DestinationPolicy.values()) {
            Solution s = new GreedySolver(policy).solve(problem, budget);
            if (s.planValid() && (best == null || s.cost().compareTo(best.cost()) < 0)) {
                best = s;
            }
        }
        long ms = (System.nanoTime() - t0) / 1_000_000;
        if (best == null) {
            return Solution.failure(name(), "三种贪心策略均未得到可行计划", ms);
        }
        // 重新包装计时与名称，保留最优计划
        return Solution.of(problem, name() + "(3策略)", best.status(), best.moves(), ms,
                best.provenLowerBoundFlips(),
                "三种贪心落箱策略中字典序最优：" + best.cost().metricText());
    }

    /** 供其他求解器复用：返回最优贪心计划（无可行计划时返回 null）。 */
    public static Solution bestGreedy(YardProblem problem) {
        return new MultiGreedySolver().solve(problem, SolveBudget.defaults());
    }

    /** 在多个 Solution 中挑合法且代价最小者；都不合法返回 null。 */
    public static Solution pickBestValid(Solution... candidates) {
        Solution best = null;
        for (Solution s : candidates) {
            if (s == null || !s.planValid()) {
                continue;
            }
            if (best == null || s.cost().compareTo(best.cost()) < 0) {
                best = s;
            }
        }
        return best;
    }

    /** 代价比较小工具。 */
    public static boolean cheaper(Cost a, Cost b) {
        return a.compareTo(b) < 0;
    }
}
