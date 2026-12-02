package com.ccfb.yard.engine;

import com.ccfb.yard.model.Container;
import com.ccfb.yard.model.LoadRequest;
import com.ccfb.yard.model.PlanMove;
import com.ccfb.yard.model.YardProblem;

import java.util.ArrayList;
import java.util.List;

/**
 * 计划校验器：从问题初始状态出发，逐条重放 {@link PlanMove}，
 * 独立检查顺序、顶替、同贝跨列、堆高上限、冷藏插座，并重新统计翻箱与重压轻次数。
 * 求解器自身不得宣称计划合法 —— 以本校验器结果为准。
 */
public final class PlanValidator {

    private PlanValidator() {
    }

    public static ValidationReport validate(YardProblem problem, List<PlanMove> moves) {
        BayState state = BayState.initial(problem);
        List<String> issues = new ArrayList<>();
        int flips = 0;
        int hl = 0;

        if (moves == null) {
            return ValidationReport.failed(List.of("计划为空"));
        }

        for (int step = 0; step < moves.size(); step++) {
            PlanMove m = moves.get(step);
            String where = "第 " + (step + 1) + " 步(" + m.type() + " " + m.containerId() + ")：";
            int cols = problem.layout().columns();

            if (m.type() == PlanMove.Type.RETRIEVE) {
                int k = state.nextRequest();
                if (k >= problem.requests().size()) {
                    issues.add(where + "取箱动作超出装船请求序列长度");
                    continue;
                }
                if (m.requestIndex() != k) {
                    issues.add(where + "请求序号不符：计划针对第 " + (m.requestIndex() + 1)
                            + " 项，当前应服务第 " + (k + 1) + " 项（必须严格按装船顺序）");
                }
                int col = m.fromColumn();
                Container top = col >= 0 && col < cols ? state.top(col) : null;
                if (top == null) {
                    issues.add(where + "列 " + (col + 1) + " 顶部无箱，无法取出 " + m.containerId());
                    continue;
                }
                if (!top.id().equals(m.containerId())) {
                    issues.add(where + "列 " + (col + 1) + " 顶部实际为 " + top.id()
                            + "，与计划箱号 " + m.containerId() + " 不符（只能取列顶箱）");
                    continue;
                }
                LoadRequest req = problem.requests().get(k);
                if (!req.matches(top)) {
                    issues.add(where + "箱子 " + top.display() + " 不满足当前请求 " + req.describe()
                            + "（卸货港/重量级顶替规则或冷藏要求不符）");
                }
                state.popTop(col);
                state.advanceRequest();

            } else {
                flips++;
                int from = m.fromColumn();
                int to = m.toColumn();
                if (from < 0 || from >= cols || to < 0 || to >= cols) {
                    issues.add(where + "列号越界：" + from + " -> " + to);
                    continue;
                }
                if (from == to) {
                    issues.add(where + "翻箱源列与目标列相同，翻箱只能落到同一贝的其他列");
                    continue;
                }
                Container box = state.top(from);
                if (box == null) {
                    issues.add(where + "源列 " + (from + 1) + " 为空，无法翻出 " + m.containerId());
                    continue;
                }
                if (!box.id().equals(m.containerId())) {
                    issues.add(where + "源列 " + (from + 1) + " 顶部实际为 " + box.id()
                            + "，与计划箱号 " + m.containerId() + " 不符（只能翻列顶箱）");
                    continue;
                }
                if (!problem.layout().canPlace(box, to, state.height(to))) {
                    Container below = state.top(to);
                    String reason;
                    if (state.height(to) >= problem.layout().cap(to)) {
                        reason = "目标列 " + (to + 1) + " 已达堆高上限 " + problem.layout().cap(to);
                    } else if (box.reefer() && !problem.layout().hasReeferSocket(to)) {
                        reason = "冷藏箱 " + box.id() + " 只能落在有电源插座的列，但列 " + (to + 1) + " 无插座";
                    } else {
                        reason = "目标列 " + (to + 1) + " 不满足落位条件";
                    }
                    issues.add(where + reason);
                }
                Container below = state.top(to);
                boolean recomputedHl = below != null
                        && box.weightClass().rank() > below.weightClass().rank();
                if (recomputedHl) {
                    hl++;
                }
                if (recomputedHl != m.heavyOnLight()) {
                    issues.add(where + "重压轻标记与实际邻接关系不一致（记录=" + m.heavyOnLight()
                            + "，重算=" + recomputedHl + "）");
                }
                // 按计划物理执行重放（即使落位违规也继续，以便一次性暴露后续所有问题）
                state.popTop(from);
                state.push(to, box);
            }
        }

        int remaining = problem.requests().size() - state.nextRequest();
        int served = state.nextRequest();
        if (remaining > 0) {
            issues.add("计划结束时仍有 " + remaining + " 条装船请求未完成");
        }
        return ValidationReport.combine(flips, hl, served, issues);
    }
}
