package com.ccfb.yard.solver;

import com.ccfb.yard.model.Solution;
import com.ccfb.yard.model.YardProblem;

/**
 * 自适应求解门面（生产入口）：
 * <ul>
 *   <li>始终先跑 {@link MultiGreedySolver} 得到秒级可行解与质量基线；</li>
 *   <li>小贝位（箱数 ≤ {@code exactMaxContainers} 且列数 ≤ 8）用 {@link ExactDfsSolver}
 *       在预算内求最优证明；精确搜索以贪心为暖启动，返回代价不会更差；</li>
 *   <li>大贝位用 {@link BeamSolver} 与贪心对拍，取经校验的字典序最优计划。</li>
 * </ul>
 * 无论哪条路径，返回的 {@link Solution} 都经过独立回放校验；调用方可据
 * {@link Solution#status()} 区分“已证明最优”与“预算内最佳可行解”。
 */
public final class AdaptiveSolver implements Solver {

    /** 精确搜索适用的最大箱数（经验阈值；超过则状态空间通常无法在秒级穷尽）。 */
    public static final int EXACT_MAX_CONTAINERS = 26;
    public static final int EXACT_MAX_COLUMNS = 8;

    private final SolveBudget budget;

    public AdaptiveSolver() {
        this(SolveBudget.defaults());
    }

    public AdaptiveSolver(SolveBudget budget) {
        this.budget = budget == null ? SolveBudget.defaults() : budget;
    }

    @Override
    public String name() {
        return "adaptive";
    }

    @Override
    public Solution solve(YardProblem problem, SolveBudget b) {
        SolveBudget effective = b == null ? budget : b;
        Solution greedy = new MultiGreedySolver().solve(problem, effective);
        Solution restart = new RestartGreedySolver(24, 47110L).solve(problem, effective);

        boolean small = problem.containerCount() <= EXACT_MAX_CONTAINERS
                && problem.layout().columns() <= EXACT_MAX_COLUMNS;

        if (small) {
            Solution exact = new ExactDfsSolver(effective).solve(problem, effective);
            Solution chosen = MultiGreedySolver.pickBestValid(exact, restart, greedy);
            if (chosen == null) {
                // 精确结果为 INFEASIBLE 时其本身是权威结论
                return exact != null ? exact : (restart != null ? restart : greedy);
            }
            return chosen;
        }

        Solution beam = new BeamSolver(effective).solve(problem, effective);
        Solution chosen = MultiGreedySolver.pickBestValid(restart, beam, greedy);
        if (chosen == null) {
            return beam != null ? beam : (restart != null ? restart : greedy);
        }
        return chosen;
    }
}
