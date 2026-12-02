package com.ccfb.yard.solver;

import com.ccfb.yard.engine.Actions;
import com.ccfb.yard.engine.BayState;
import com.ccfb.yard.engine.RetrieveAction;
import com.ccfb.yard.engine.RelocateAction;
import com.ccfb.yard.model.BayLayout;
import com.ccfb.yard.model.Container;
import com.ccfb.yard.model.LoadRequest;
import com.ccfb.yard.model.PlanMove;
import com.ccfb.yard.model.Solution;
import com.ccfb.yard.model.SolveStatus;
import com.ccfb.yard.model.YardProblem;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * 目标驱动的确定性贪心求解器。
 *
 * <p>每个装船请求：
 * <ol>
 *   <li>若存在“列顶且可顶替当前请求”的箱子，按前瞻评分选一个直接出箱
 *       （优先出箱后正好露出下一请求所需箱、优先消耗冷藏箱以减少受限堆存）；</li>
 *   <li>否则选择阻挡数最少的可顶替箱作为取箱目标，把其列顶阻挡箱翻走；
 *       落列按 {@link DestinationPolicy} 的多因子评分选择
 *       （未来二次翻箱风险 → 重压轻 → 重量梯度 → 剩余堆高余量 → 列号）。</li>
 * </ol>
 * 三种策略供 {@link MultiGreedySolver} 并行取最优。贪心不保证最优，但 O(请求数×堆高×列数)，
 * 可作为大规模实例的主力与精确搜索的暖启动。
 */
public final class GreedySolver implements Solver {

    /** 落箱评分策略：不同的字典序因子优先顺序，覆盖不同现场偏好。 */
    public enum DestinationPolicy {
        /** 综合平衡：先避免“压到更早要出的箱”，再避免重压轻。 */
        BALANCED("平衡(需求优先+堆存质量)"),
        /** 翻箱次数最敏感：优先把阻挡箱放到不会再次挡箱的列。 */
        DEMAND_FIRST("需求时序优先"),
        /** 堆存质量最敏感：优先避免重箱压轻箱。 */
        STACK_QUALITY("堆存质量优先");

        private final String cn;

        DestinationPolicy(String cn) {
            this.cn = cn;
        }

        public String cn() {
            return cn;
        }
    }

    /** 落列评分元组（全部“越小越好”）。 */
    public record DestScore(int futureRehandle, int hlViolation, int hlDelta,
                            int slackAfter, int col) {

        public static DestScore score(Container moved, int toCol, BayState state,
                                      List<LoadRequest> requests, int requestIndex,
                                      BayLayout layout) {
            Container below = state.top(toCol);
            int movedDemand = Actions.nextDemandIndex(moved, requestIndex, requests);
            int belowDemand = below == null
                    ? requests.size()
                    : Actions.nextDemandIndex(below, requestIndex, requests);
            // 下方箱比被翻箱更早出箱 => 被翻箱以后会再次挡住它，几乎必然多一次翻箱
            int future = below != null && belowDemand < movedDemand ? 1 : 0;
            int hl = below != null && moved.weightClass().rank() > below.weightClass().rank() ? 1 : 0;
            int hlDelta = below == null ? 0 : Math.max(0, moved.weightClass().rank() - below.weightClass().rank());
            int slack = layout.cap(toCol) - state.height(toCol) - 1;
            return new DestScore(future, hl, hlDelta, slack, toCol);
        }

        public static Comparator<DestScore> comparator(DestinationPolicy policy) {
            Comparator<DestScore> base = Comparator
                    .comparingInt(DestScore::futureRehandle)
                    .thenComparingInt(DestScore::hlViolation)
                    .thenComparingInt(DestScore::hlDelta)
                    .thenComparing(Comparator.comparingInt(DestScore::slackAfter).reversed())
                    .thenComparingInt(DestScore::col);
            return switch (policy) {
                case BALANCED -> base;
                case DEMAND_FIRST -> Comparator
                        .comparingInt(DestScore::futureRehandle)
                        .thenComparing(Comparator.comparingInt(DestScore::slackAfter).reversed())
                        .thenComparingInt(DestScore::hlViolation)
                        .thenComparingInt(DestScore::hlDelta)
                        .thenComparingInt(DestScore::col);
                case STACK_QUALITY -> Comparator
                        .comparingInt(DestScore::hlViolation)
                        .thenComparingInt(DestScore::hlDelta)
                        .thenComparingInt(DestScore::futureRehandle)
                        .thenComparing(Comparator.comparingInt(DestScore::slackAfter).reversed())
                        .thenComparingInt(DestScore::col);
            };
        }
    }

    /** 贪心运行结果。 */
    public record GreedyResult(boolean success, List<PlanMove> moves, String reason) {
        static GreedyResult ok(List<PlanMove> moves) {
            return new GreedyResult(true, moves, null);
        }

        static GreedyResult fail(String reason, List<PlanMove> partial) {
            return new GreedyResult(false, partial == null ? List.of() : partial, reason);
        }
    }

    private final DestinationPolicy policy;

    public GreedySolver() {
        this(DestinationPolicy.BALANCED);
    }

    public GreedySolver(DestinationPolicy policy) {
        this.policy = policy == null ? DestinationPolicy.BALANCED : policy;
    }

    @Override
    public String name() {
        return "greedy/" + policy.name();
    }

    @Override
    public Solution solve(YardProblem problem, SolveBudget budget) {
        long t0 = System.nanoTime();
        GreedyResult result = runGreedy(BayState.initial(problem), problem.requests(),
                problem.layout(), policy);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        if (!result.success()) {
            return Solution.failure(name(), "贪心失败: " + result.reason(), ms);
        }
        return Solution.of(problem, name(), SolveStatus.FEASIBLE, result.moves(), ms,
                Actions.immediateLowerBoundFlips(BayState.initial(problem), problem.requests()),
                "确定性贪心策略(" + policy.cn() + ")，未证明最优");
    }

    /**
     * 从任意状态运行贪心（供束搜索等复用）。
     *
     * @param start    起始状态（其 nextRequest 为当前请求下标）
     * @param requests 完整请求序列
     * @param layout   布局
     * @param policy   落箱策略
     */
    public static GreedyResult runGreedy(BayState start, List<LoadRequest> requests,
                                         BayLayout layout, DestinationPolicy policy) {
        return runGreedy(start, requests, layout, policy, null);
    }

    /**
     * 带随机平局选择的贪心：{@code rnd} 非 null 时，评分并列的候选中随机选取，
     * 供 {@link RestartGreedySolver} 做确定性多起点搜索；{@code rnd} 为 null 时完全确定。
     */
    public static GreedyResult runGreedy(BayState start, List<LoadRequest> requests,
                                         BayLayout layout, DestinationPolicy policy, Random rnd) {
        BayState state = start.copy();
        List<PlanMove> path = new ArrayList<>();
        int maxCap = 1;
        for (int c = 0; c < layout.columns(); c++) {
            maxCap = Math.max(maxCap, layout.cap(c));
        }
        int stepCap = requests.size() * (maxCap + 2) + 64;
        int steps = 0;

        while (state.nextRequest() < requests.size()) {
            if (++steps > stepCap) {
                return GreedyResult.fail("超过贪心步数上限（可能出现翻箱循环）", path);
            }
            int k = state.nextRequest();
            LoadRequest req = requests.get(k);

            Integer topCol = chooseEligibleTop(state, req, requests, k, rnd);
            if (topCol != null) {
                path.add(new RetrieveAction(topCol).apply(state));
                continue;
            }

            Target target = chooseTarget(state, req, rnd);
            if (target == null) {
                return GreedyResult.fail("当前请求 " + req.describe() + " 在场内已无匹配箱子", path);
            }
            Container blocker = state.top(target.col());
            Integer dest = chooseDestination(state, blocker, k, requests, layout, policy, rnd);
            if (dest == null) {
                return GreedyResult.fail("阻挡箱 " + blocker.id()
                        + " 无合法翻落列（堆高上限或冷藏插座容量不足）", path);
            }
            path.add(new RelocateAction(target.col(), dest).apply(state));
        }
        return GreedyResult.ok(path);
    }

    /** 在所有满足当前请求的列顶箱中，按前瞻评分选一个出箱列；评分并列时可随机。 */
    private static Integer chooseEligibleTop(BayState state, LoadRequest req,
                                            List<LoadRequest> requests, int k, Random rnd) {
        List<Integer> candidateCols = new ArrayList<>();
        List<int[]> candidateKeys = new ArrayList<>();
        for (int c = 0; c < state.layout().columns(); c++) {
            Container top = state.top(c);
            if (top == null || !req.matches(top)) {
                continue;
            }
            // 出箱后新露出的列顶是否正好满足下一条请求
            int exposedMatchesNext = 1;
            if (k + 1 < requests.size() && state.height(c) >= 2) {
                Container exposed = state.column(c).get(state.height(c) - 2);
                if (requests.get(k + 1).matches(exposed)) {
                    exposedMatchesNext = 0;
                }
            }
            // 优先消耗冷藏箱（其落位列受限，尽早出箱降低后续约束风险）
            int reeferFirst = top.reefer() ? 0 : 1;
            candidateCols.add(c);
            candidateKeys.add(new int[]{exposedMatchesNext, reeferFirst, c});
        }
        if (candidateCols.isEmpty()) {
            return null;
        }
        int[] bestKey = candidateKeys.get(0);
        for (int[] key : candidateKeys) {
            if (Arrays.compare(key, bestKey) < 0) {
                bestKey = key;
            }
        }
        List<Integer> tied = new ArrayList<>();
        for (int i = 0; i < candidateKeys.size(); i++) {
            if (Arrays.compare(candidateKeys.get(i), bestKey) == 0) {
                tied.add(candidateCols.get(i));
            }
        }
        if (rnd != null && tied.size() > 1) {
            return tied.get(rnd.nextInt(tied.size()));
        }
        return tied.get(0);
    }

    /** 选择阻挡数最少的可顶替箱作为取箱目标；随机模式下在最少阻挡的目标间随机。 */
    private static Target chooseTarget(BayState state, LoadRequest req, Random rnd) {
        List<Target> minBlockers = new ArrayList<>();
        int bestBlockers = Integer.MAX_VALUE;
        Target deterministicBest = null;
        for (int c = 0; c < state.layout().columns(); c++) {
            List<Container> col = state.column(c);
            int h = col.size();
            for (int pos = 0; pos < h; pos++) {
                Container box = col.get(pos);
                if (!req.matches(box)) {
                    continue;
                }
                int blockers = h - 1 - pos;
                Target candidate = new Target(c, pos, blockers, box.id());
                if (blockers < bestBlockers) {
                    bestBlockers = blockers;
                    minBlockers.clear();
                    minBlockers.add(candidate);
                    deterministicBest = candidate;
                } else if (blockers == bestBlockers) {
                    minBlockers.add(candidate);
                    if (deterministicBest == null || candidate.compareTo(deterministicBest) < 0) {
                        deterministicBest = candidate;
                    }
                }
            }
        }
        if (minBlockers.isEmpty()) {
            return null;
        }
        if (rnd != null && minBlockers.size() > 1) {
            return minBlockers.get(rnd.nextInt(minBlockers.size()));
        }
        return deterministicBest;
    }

    /** 为阻挡箱选择评分最优的合法目标列；无合法列返回 null；评分并列时可随机。 */
    static Integer chooseDestination(BayState state, Container moved, int requestIndex,
                                     List<LoadRequest> requests, BayLayout layout,
                                     DestinationPolicy policy, Random rnd) {
        Comparator<DestScore> cmp = DestScore.comparator(policy);
        DestScore bestScore = null;
        List<Integer> bestCols = new ArrayList<>();
        int fromGuess = -1;
        // 找到 moved 当前所在列（它必为某列顶）
        for (int c = 0; c < layout.columns(); c++) {
            if (state.top(c) == moved) {
                fromGuess = c;
                break;
            }
        }
        for (int to = 0; to < layout.columns(); to++) {
            if (to == fromGuess) {
                continue;
            }
            if (!layout.canPlace(moved, to, state.height(to))) {
                continue;
            }
            DestScore score = DestScore.score(moved, to, state, requests, requestIndex, layout);
            if (bestScore == null || cmp.compare(score, bestScore) < 0) {
                bestScore = score;
                bestCols.clear();
                bestCols.add(to);
            } else if (cmp.compare(score, bestScore) == 0) {
                bestCols.add(to);
            }
        }
        if (bestCols.isEmpty()) {
            return null;
        }
        if (rnd != null && bestCols.size() > 1) {
            return bestCols.get(rnd.nextInt(bestCols.size()));
        }
        return bestCols.get(0);
    }

    private record Target(int col, int pos, int blockers, String id) implements Comparable<Target> {
        @Override
        public int compareTo(Target o) {
            int c = Integer.compare(blockers, o.blockers);
            if (c != 0) {
                return c;
            }
            c = Integer.compare(col, o.col);
            if (c != 0) {
                return c;
            }
            c = Integer.compare(pos, o.pos);
            if (c != 0) {
                return c;
            }
            return id.compareTo(o.id);
        }
    }
}
