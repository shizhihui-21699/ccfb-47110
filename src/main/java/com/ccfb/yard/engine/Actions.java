package com.ccfb.yard.engine;

import com.ccfb.yard.model.Container;
import com.ccfb.yard.model.LoadRequest;

import java.util.ArrayList;
import java.util.List;

/** 动作生成与状态界函数。 */
public final class Actions {

    private Actions() {
    }

    /**
     * 生成当前状态下的全部合法原子动作：
     * <ul>
     *   <li>取箱：任一列为列顶且满足当前请求的箱子（顶替在此时按 {@link LoadRequest#matches} 判定）；</li>
     *   <li>翻箱：任一列为列顶箱子 → 其他列，且目标列满足堆高上限与冷藏插座硬约束。</li>
     * </ul>
     */
    public static List<Action> legalActions(BayState state, List<LoadRequest> requests) {
        int k = state.nextRequest();
        List<Action> out = new ArrayList<>();
        if (k >= requests.size()) {
            return out;
        }
        LoadRequest req = requests.get(k);
        int cols = state.layout().columns();

        for (int c = 0; c < cols; c++) {
            Container top = state.top(c);
            if (top != null && req.matches(top)) {
                out.add(new RetrieveAction(c));
            }
        }
        for (int from = 0; from < cols; from++) {
            Container box = state.top(from);
            if (box == null) {
                continue;
            }
            for (int to = 0; to < cols; to++) {
                if (to == from) {
                    continue;
                }
                if (state.layout().canPlace(box, to, state.height(to))) {
                    out.add(new RelocateAction(from, to));
                }
            }
        }
        return out;
    }

    /** 当前请求是否还有任何匹配箱子留在场内（不管是否被压）。 */
    public static boolean hasEligibleContainer(BayState state, List<LoadRequest> requests) {
        int k = state.nextRequest();
        if (k >= requests.size()) {
            return false;
        }
        LoadRequest req = requests.get(k);
        for (int c = 0; c < state.layout().columns(); c++) {
            for (Container box : state.column(c)) {
                if (req.matches(box)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 可采纳下界：服务当前请求至少还需的翻箱数。
     * 对每个当前可顶替的箱子，它上方压着的箱子数就是取出它之前至少要翻走的数量；
     * 取所有可顶替箱中的最小值。该下界只计“当前请求”的强制翻箱，恒不超过真实最优增量。
     *
     * @return 下界；若当前请求已无匹配箱则返回 {@link Integer#MAX_VALUE}（死状态）。
     */
    public static int immediateLowerBoundFlips(BayState state, List<LoadRequest> requests) {
        int k = state.nextRequest();
        if (k >= requests.size()) {
            return 0;
        }
        LoadRequest req = requests.get(k);
        int best = Integer.MAX_VALUE;
        for (int c = 0; c < state.layout().columns(); c++) {
            List<Container> col = state.column(c);
            int h = col.size();
            for (int pos = 0; pos < h; pos++) {
                if (req.matches(col.get(pos))) {
                    best = Math.min(best, h - 1 - pos);
                }
            }
        }
        return best;
    }

    /**
     * 估算箱子 {@code box} 最早可能被某个未服务请求取走的下标（从 {@code fromIndex} 起）。
     * 用于贪心落箱的“优先级”评分：值越小表示该箱越早要出箱。
     * 若它不属于任何剩余请求的顶替组，返回 requests.size()（视为最晚）。
     */
    public static int nextDemandIndex(Container box, int fromIndex, List<LoadRequest> requests) {
        for (int i = Math.max(0, fromIndex); i < requests.size(); i++) {
            if (requests.get(i).matches(box)) {
                return i;
            }
        }
        return requests.size();
    }
}
