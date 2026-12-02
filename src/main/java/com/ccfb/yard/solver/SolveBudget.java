package com.ccfb.yard.solver;

/**
 * 求解预算。各求解器共用；精确搜索受时间与节点数双重约束，束搜索受时间与束宽约束。
 */
public record SolveBudget(long timeLimitMs, int maxNodes, int beamWidth) {

    public static SolveBudget defaults() {
        return new SolveBudget(8_000L, 300_000, 120);
    }

    public SolveBudget withTimeLimit(long ms) {
        return new SolveBudget(ms, maxNodes, beamWidth);
    }

    public SolveBudget withBeamWidth(int width) {
        return new SolveBudget(timeLimitMs, maxNodes, width);
    }

    public SolveBudget withMaxNodes(int nodes) {
        return new SolveBudget(timeLimitMs, nodes, beamWidth);
    }
}
