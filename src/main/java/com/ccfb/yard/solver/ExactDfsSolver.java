package com.ccfb.yard.solver;

import com.ccfb.yard.engine.Actions;
import com.ccfb.yard.engine.Action;
import com.ccfb.yard.engine.BayState;
import com.ccfb.yard.engine.RelocateAction;
import com.ccfb.yard.engine.RetrieveAction;
import com.ccfb.yard.model.Cost;
import com.ccfb.yard.model.Container;
import com.ccfb.yard.model.LoadRequest;
import com.ccfb.yard.model.PlanMove;
import com.ccfb.yard.model.Solution;
import com.ccfb.yard.model.SolveStatus;
import com.ccfb.yard.model.YardProblem;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 精确求解器：在“状态 × 累计代价”的动作图上做深度优先分支限界搜索。
 *
 * <p>完备性来源：{@link Actions#legalActions} 枚举了任意合法计划的全部原子动作
 * （列顶取箱 / 列顶翻到任意合法列，含辅助性翻箱），因此预算内穷尽即可证明最优或不可行。
 *
 * <p>剪枝：
 * <ul>
 *   <li>字典序 incumbent 剪枝：累计代价已不优于当前最好计划则不再展开；</li>
 *   <li>可采纳下界剪枝：{@link Actions#immediateLowerBoundFlips}；</li>
 *   <li>记忆化支配：同一规范状态以不更大的累计代价到达过，则后到路径被支配；</li>
 *   <li>时间 / 节点 / 深度预算，超预算返回当前最好可行解并标注 FEASIBLE。</li>
 * </ul>
 * 先用 {@link MultiGreedySolver} 的计划作为暖启动 incumbent，使剪枝在第一次深入时就很强。
 * 适用于箱数较小（经验上 ≤ 26 箱、列数 ≤ 8）的贝位，或用于构造回归基准。
 */
public final class ExactDfsSolver implements Solver {

    private final long timeLimitMs;
    private final int maxNodes;

    public ExactDfsSolver() {
        this(SolveBudget.defaults());
    }

    public ExactDfsSolver(SolveBudget budget) {
        this.timeLimitMs = budget.timeLimitMs();
        this.maxNodes = budget.maxNodes();
    }

    @Override
    public String name() {
        return "exact-dfs-bnb";
    }

    @Override
    public Solution solve(YardProblem problem, SolveBudget budget) {
        long t0 = System.nanoTime();
        try {
            Solution warm = MultiGreedySolver.bestGreedy(problem);
            DfsSearch search = new DfsSearch(problem, timeLimitMs, maxNodes);
            Outcome outcome = search.run(warm);
            long ms = (System.nanoTime() - t0) / 1_000_000;

            if (outcome.bestPath == null) {
                if (outcome.aborted) {
                    return Solution.failure(name(),
                            "精确搜索超预算(" + outcome.abortReason + ")且贪心暖启动也无可行计划", ms);
                }
                return Solution.of(problem, name(), SolveStatus.INFEASIBLE, List.of(), ms,
                        outcome.rootLowerBound,
                        "状态空间已穷尽：在现有堆高/插座/顺序约束下不存在可行取箱计划");
            }

            SolveStatus status = outcome.aborted ? SolveStatus.FEASIBLE : SolveStatus.OPTIMAL;
            String msg = outcome.aborted
                    ? "精确搜索触发预算(" + outcome.abortReason + ")，返回当前最好可行计划；已探索节点 "
                      + outcome.nodes
                    : "状态空间已穷尽，计划为字典序最优（翻箱数优先，其次重压轻）；探索节点 " + outcome.nodes;
            return Solution.of(problem, name() + (outcome.aborted ? "-budgeted" : "-optimal"),
                    status, outcome.bestPath, ms, outcome.rootLowerBound, msg);
        } catch (RuntimeException ex) {
            long ms = (System.nanoTime() - t0) / 1_000_000;
            return Solution.failure(name(), "精确搜索内部异常: " + ex, ms);
        }
    }

    /** DFS 搜索器（每次 solve 新建一个）。 */
    private static final class DfsSearch {
        final YardProblem problem;
        final List<LoadRequest> requests;
        final long deadlineNanos;
        final int nodeLimit;
        final int maxDepth;
        final int rootLowerBound;

        long nodes;
        boolean aborted;
        String abortReason = "";

        Cost bestCost;
        List<PlanMove> bestPath;

        final Map<String, Cost> memo = new HashMap<>();

        DfsSearch(YardProblem problem, long timeLimitMs, int maxNodes) {
            this.problem = problem;
            this.requests = problem.requests();
            this.deadlineNanos = System.nanoTime() + timeLimitMs * 1_000_000L;
            this.nodeLimit = maxNodes;
            int maxCap = 1;
            for (int c = 0; c < problem.layout().columns(); c++) {
                maxCap = Math.max(maxCap, problem.layout().cap(c));
            }
            this.maxDepth = Math.max(300, requests.size() * (problem.layout().columns() * maxCap + 6) + 128);
            this.rootLowerBound = Actions.immediateLowerBoundFlips(BayState.initial(problem), requests);
        }

        Outcome run(Solution warm) {
            if (warm != null && warm.planValid()) {
                bestCost = warm.cost();
                bestPath = new ArrayList<>(warm.moves());
            }
            dfs(BayState.initial(problem), Cost.ZERO, new ArrayList<>(), 0);
            return new Outcome(bestPath, bestCost, aborted, abortReason, nodes, rootLowerBound);
        }

        private void dfs(BayState state, Cost acc, List<PlanMove> path, int depth) {
            if (aborted) {
                return;
            }
            nodes++;
            if (nodes > nodeLimit) {
                aborted = true;
                abortReason = "节点上限 " + nodeLimit;
                return;
            }
            if ((nodes & 2047) == 0 && System.nanoTime() > deadlineNanos) {
                aborted = true;
                abortReason = "时间上限";
                return;
            }
            if (depth > maxDepth) {
                aborted = true;
                abortReason = "深度上限";
                return;
            }

            if (state.finished(requests.size())) {
                if (bestCost == null || acc.compareTo(bestCost) < 0) {
                    bestCost = acc;
                    bestPath = new ArrayList<>(path);
                }
                return;
            }

            // incumbent 剪枝（代价单调不减）
            if (bestCost != null && acc.compareTo(bestCost) >= 0) {
                return;
            }

            int k = state.nextRequest();
            if (!Actions.hasEligibleContainer(state, requests)) {
                return; // 当前请求已无匹配箱，死分支
            }

            // 记忆化支配
            String key = state.key();
            Cost seen = memo.get(key);
            if (seen != null && seen.compareTo(acc) <= 0) {
                return;
            }
            memo.put(key, acc);

            // 可采纳下界剪枝（仅用翻箱维）
            int lb = Actions.immediateLowerBoundFlips(state, requests);
            if (lb == Integer.MAX_VALUE) {
                return;
            }
            if (bestCost != null && acc.flips() + lb > bestCost.flips()) {
                return;
            }

            List<Action> actions = Actions.legalActions(state, requests);
            orderActions(actions, state, k);

            for (Action action : actions) {
                BayState next = state.copy();
                PlanMove move = action.apply(next);
                Cost nextCost = acc.add(move.costDelta());
                List<PlanMove> nextPath = new ArrayList<>(path);
                nextPath.add(move);
                dfs(next, nextCost, nextPath, depth + 1);
                if (aborted) {
                    return;
                }
            }
        }

        /** 动作排序：取箱优先（尽快推进请求、收紧 incumbent）；翻箱按贪心平衡评分升序。 */
        private void orderActions(List<Action> actions, BayState state, int k) {
            Comparator<Action> cmp = (a, b) -> {
                if (a.kind() != b.kind()) {
                    return a.kind() == Action.Kind.RETRIEVE ? -1 : 1;
                }
                if (a instanceof RetrieveAction ra && b instanceof RetrieveAction rb) {
                    return Integer.compare(ra.column(), rb.column());
                }
                if (a instanceof RelocateAction ra && b instanceof RelocateAction rb) {
                    Container ca = state.top(ra.fromColumn());
                    Container cb = state.top(rb.fromColumn());
                    GreedySolver.DestScore sa = GreedySolver.DestScore.score(
                            ca, ra.toColumn(), state, requests, k, problem.layout());
                    GreedySolver.DestScore sb = GreedySolver.DestScore.score(
                            cb, rb.toColumn(), state, requests, k, problem.layout());
                    int c = GreedySolver.DestScore.comparator(
                            GreedySolver.DestinationPolicy.BALANCED).compare(sa, sb);
                    if (c != 0) {
                        return c;
                    }
                    c = Integer.compare(ra.fromColumn(), rb.fromColumn());
                    if (c != 0) {
                        return c;
                    }
                    return Integer.compare(ra.toColumn(), rb.toColumn());
                }
                return 0;
            };
            actions.sort(cmp);
        }
    }

    /** 搜索产出。 */
    private record Outcome(List<PlanMove> bestPath, Cost bestCost, boolean aborted,
                           String abortReason, long nodes, int rootLowerBound) {
    }
}
