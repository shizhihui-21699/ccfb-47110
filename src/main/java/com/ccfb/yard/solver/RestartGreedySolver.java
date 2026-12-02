package com.ccfb.yard.solver;

import com.ccfb.yard.engine.Actions;
import com.ccfb.yard.engine.BayState;
import com.ccfb.yard.model.Cost;
import com.ccfb.yard.model.PlanMove;
import com.ccfb.yard.model.Solution;
import com.ccfb.yard.model.SolveStatus;
import com.ccfb.yard.model.YardProblem;

import java.util.List;
import java.util.Random;

/**
 * 确定性多起点随机贪心：用固定种子派生若干随机流，在贪心的评分并列候选中随机抉择，
 * 并循环使用三种落箱策略，取所有重启中经校验的字典序最优计划。
 *
 * <p>每次贪心都是 O(请求数×堆高×列数)，几十次重启在 50~60 箱规模上仍为毫秒~百毫秒级，
 * 是大规模贝位上质量/耗时比最好的实用求解器之一；随机种子固定，结果可复现。
 */
public final class RestartGreedySolver implements Solver {

    private final int restarts;
    private final long seedBase;

    public RestartGreedySolver() {
        this(24, 47110L);
    }

    public RestartGreedySolver(int restarts, long seedBase) {
        this.restarts = Math.max(1, restarts);
        this.seedBase = seedBase;
    }

    @Override
    public String name() {
        return "restart-greedy×" + restarts;
    }

    @Override
    public Solution solve(YardProblem problem, SolveBudget budget) {
        long t0 = System.nanoTime();
        Solution best = null;
        Cost bestCost = null;
        List<PlanMove> bestMoves = null;
        int successes = 0;

        GreedySolver.DestinationPolicy[] policies = GreedySolver.DestinationPolicy.values();
        for (int r = 0; r < restarts; r++) {
            Random rnd = new Random(seedBase + r * 1_000_003L);
            GreedySolver.DestinationPolicy policy = policies[r % policies.length];
            GreedySolver.GreedyResult result = GreedySolver.runGreedy(
                    BayState.initial(problem), problem.requests(), problem.layout(), policy, rnd);
            if (!result.success()) {
                continue;
            }
            successes++;
            // 用校验器重算代价后比较（直接构造临时 Solution 代价略重，这里先按动作统计）
            Cost candidate = Cost.ZERO;
            for (PlanMove m : result.moves()) {
                candidate = candidate.add(m.costDelta());
            }
            if (bestCost == null || candidate.compareTo(bestCost) < 0) {
                bestCost = candidate;
                bestMoves = result.moves();
            }
        }

        long ms = (System.nanoTime() - t0) / 1_000_000;
        if (bestMoves == null) {
            return Solution.failure(name(), restarts + " 次重启贪心均未得到可行计划", ms);
        }
        return Solution.of(problem, name(), SolveStatus.FEASIBLE, bestMoves, ms,
                Actions.immediateLowerBoundFlips(BayState.initial(problem), problem.requests()),
                restarts + " 次确定性重启（3 策略轮换+并列随机）中字典序最优，成功 " + successes + " 次");
    }
}
