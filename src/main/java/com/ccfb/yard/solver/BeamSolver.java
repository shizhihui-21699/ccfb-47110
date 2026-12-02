package com.ccfb.yard.solver;

import com.ccfb.yard.engine.Actions;
import com.ccfb.yard.engine.Action;
import com.ccfb.yard.engine.BayState;
import com.ccfb.yard.model.Cost;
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
 * 动作层束搜索（beam search）：逐层展开全部合法动作，同层按规范状态去重，
 * 每层只保留排序最好的 {@code beamWidth} 个节点。
 *
 * <p>排序键为 {@code 累计翻箱 + 当前请求强制下界}（对总翻箱数的乐观估计）、
 * 累计重压轻、请求进度（越靠前越优先）与状态键（确定性）。
 * 束搜索不保证最优，但在中大规模贝位上通常显著优于单条贪心，且与精确搜索共用同一动作图，
 * 不会产生校验器之外的非法动作。超时或束内无终局时回退到平衡贪心。
 */
public final class BeamSolver implements Solver {

    private final int beamWidth;
    private final long timeLimitMs;

    public BeamSolver() {
        this(SolveBudget.defaults());
    }

    public BeamSolver(SolveBudget budget) {
        this.beamWidth = Math.max(1, budget.beamWidth());
        this.timeLimitMs = budget.timeLimitMs();
    }

    @Override
    public String name() {
        return "beam-w" + beamWidth;
    }

    @Override
    public Solution solve(YardProblem problem, SolveBudget budget) {
        long t0 = System.nanoTime();
        try {
            List<LoadRequest> reqs = problem.requests();
            long deadline = System.nanoTime() + timeLimitMs * 1_000_000L;
            int maxCap = 1;
            for (int c = 0; c < problem.layout().columns(); c++) {
                maxCap = Math.max(maxCap, problem.layout().cap(c));
            }
            int maxActions = Math.max(64, reqs.size() * (maxCap + 2) + 64);

            List<BeamNode> beam = new ArrayList<>();
            beam.add(new BeamNode(BayState.initial(problem), Cost.ZERO, List.of()));

            BeamNode terminalBest = null;
            long expandedChildren = 0;

            for (int layer = 0; layer < maxActions && !beam.isEmpty(); layer++) {
                if ((layer & 7) == 0 && System.nanoTime() > deadline) {
                    break;
                }
                Map<String, BeamNode> dedup = new HashMap<>();
                for (BeamNode node : beam) {
                    if (node.state.finished(reqs.size())) {
                        if (terminalBest == null || node.cost.compareTo(terminalBest.cost) < 0) {
                            terminalBest = node;
                        }
                        continue;
                    }
                    List<Action> actions = Actions.legalActions(node.state, reqs);
                    for (Action action : actions) {
                        BayState ns = node.state.copy();
                        PlanMove move = action.apply(ns);
                        Cost nc = node.cost.add(move.costDelta());
                        List<PlanMove> np = new ArrayList<>(node.path);
                        np.add(move);
                        BeamNode child = new BeamNode(ns, nc, np);
                        expandedChildren++;
                        dedup.merge(ns.key(), child, (a, b) -> a.cost.compareTo(b.cost) <= 0 ? a : b);
                    }
                }

                List<BeamNode> next = new ArrayList<>();
                for (BeamNode node : dedup.values()) {
                    if (node.state.finished(reqs.size())) {
                        if (terminalBest == null || node.cost.compareTo(terminalBest.cost) < 0) {
                            terminalBest = node;
                        }
                    } else {
                        next.add(node);
                    }
                }
                next.sort(rankComparator(reqs));
                beam = next.size() > beamWidth ? new ArrayList<>(next.subList(0, beamWidth)) : next;
            }

            long ms = (System.nanoTime() - t0) / 1_000_000;
            if (terminalBest != null) {
                return Solution.of(problem, name(), SolveStatus.FEASIBLE, terminalBest.path, ms,
                        Actions.immediateLowerBoundFlips(BayState.initial(problem), reqs),
                        "束搜索 width=" + beamWidth + "，展开子节点约 " + expandedChildren
                                + "；预算内最佳，未证明最优");
            }
            // 束被截断/剪光：回退贪心，保证调用方仍拿到经校验的可行计划
            Solution fallback = new GreedySolver(GreedySolver.DestinationPolicy.BALANCED)
                    .solve(problem, budget);
            if (fallback.planValid()) {
                return Solution.of(problem, name() + "+greedy-fallback", SolveStatus.FEASIBLE,
                        fallback.moves(), ms, fallback.provenLowerBoundFlips(),
                        "束搜索未在深度上限内到达终局，回退平衡贪心；" + fallback.message());
            }
            return Solution.failure(name(), "束搜索未找到终局且贪心回退失败", ms);
        } catch (RuntimeException ex) {
            long ms = (System.nanoTime() - t0) / 1_000_000;
            return Solution.failure(name(), "束搜索内部异常: " + ex, ms);
        }
    }

    private static Comparator<BeamNode> rankComparator(List<LoadRequest> reqs) {
        return (a, b) -> {
            int la = Actions.immediateLowerBoundFlips(a.state, reqs);
            int lb = Actions.immediateLowerBoundFlips(b.state, reqs);
            int ra = a.cost.flips() + (la == Integer.MAX_VALUE ? 1_000_000 : la);
            int rb = b.cost.flips() + (lb == Integer.MAX_VALUE ? 1_000_000 : lb);
            int c = Integer.compare(ra, rb);
            if (c != 0) {
                return c;
            }
            c = Integer.compare(a.cost.heavyLightPlacements(), b.cost.heavyLightPlacements());
            if (c != 0) {
                return c;
            }
            // 同代价下优先推进请求进度
            c = Integer.compare(b.state.nextRequest(), a.state.nextRequest());
            if (c != 0) {
                return c;
            }
            return a.state.key().compareTo(b.state.key());
        };
    }

    private record BeamNode(BayState state, Cost cost, List<PlanMove> path) {
    }
}
