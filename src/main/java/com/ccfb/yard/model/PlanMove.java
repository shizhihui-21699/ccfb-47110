package com.ccfb.yard.model;

/**
 * 计划中的一个原子作业。
 *
 * <p>两种类型：
 * <ul>
 *   <li>{@link Type#RETRIEVE}：从某列顶部取出满足当前装船请求的箱子（出箱/装船）；</li>
 *   <li>{@link Type#RELOCATE}：把某列顶部的阻挡箱翻到同一贝另一列（翻箱）。</li>
 * </ul>
 * 列号均为 0-based；{@code heavyOnLight} 仅对 RELOCATE 有意义，
 * 表示落箱后该箱是否直接压在更轻的箱上。
 */
public final class PlanMove {

    public enum Type {
        RETRIEVE, RELOCATE
    }

    private final Type type;
    private final int requestIndex;
    private final String containerId;
    private final int fromColumn;
    private final int toColumn;
    private final boolean heavyOnLight;

    private PlanMove(Type type, int requestIndex, String containerId,
                     int fromColumn, int toColumn, boolean heavyOnLight) {
        this.type = type;
        this.requestIndex = requestIndex;
        this.containerId = containerId;
        this.fromColumn = fromColumn;
        this.toColumn = toColumn;
        this.heavyOnLight = heavyOnLight;
    }

    public static PlanMove retrieve(int requestIndex, String containerId, int column) {
        return new PlanMove(Type.RETRIEVE, requestIndex, containerId, column, -1, false);
    }

    public static PlanMove relocate(String containerId, int fromColumn, int toColumn, boolean heavyOnLight) {
        return new PlanMove(Type.RELOCATE, -1, containerId, fromColumn, toColumn, heavyOnLight);
    }

    public Type type() {
        return type;
    }

    public int requestIndex() {
        return requestIndex;
    }

    public String containerId() {
        return containerId;
    }

    /** RETRIEVE 时为取箱列；RELOCATE 时为源列。 */
    public int fromColumn() {
        return fromColumn;
    }

    /** RELOCATE 时为目标列；RETRIEVE 时为 -1。 */
    public int toColumn() {
        return toColumn;
    }

    public boolean heavyOnLight() {
        return heavyOnLight;
    }

    /** 该作业对字典序代价的增量。 */
    public Cost costDelta() {
        return type == Type.RELOCATE ? new Cost(1, heavyOnLight ? 1 : 0) : Cost.ZERO;
    }

    /** 生成中文作业描述（列号转 1-based）。 */
    public String describe(YardProblem problem) {
        Container c = problem.containerById(containerId);
        String box = c == null ? containerId : c.display();
        if (type == Type.RETRIEVE) {
            LoadRequest req = requestIndex >= 0 && requestIndex < problem.requests().size()
                    ? problem.requests().get(requestIndex) : null;
            String reqText = req == null ? ("请求#" + requestIndex) : req.describe();
            return "出箱 " + box + " ← 列" + (fromColumn + 1)
                    + "，满足装船顺序第 " + (requestIndex + 1) + " 项（" + reqText + "）";
        }
        String hl = heavyOnLight ? "  ⚠重压轻" : "";
        String reefer = c != null && c.reefer() ? "（冷藏→插座列）" : "";
        return "翻箱 " + box + "：列" + (fromColumn + 1) + " → 列" + (toColumn + 1)
                + reefer + hl;
    }

    @Override
    public String toString() {
        return type + " " + containerId + " " + fromColumn + "->" + toColumn;
    }
}
