package com.ccfb.yard.app;

import com.ccfb.yard.engine.BayState;
import com.ccfb.yard.model.Solution;
import com.ccfb.yard.model.YardProblem;

/** 终端报告输出：贝位快照、求解结论、逐步作业计划。 */
public final class ReportPrinter {

    private ReportPrinter() {
    }

    public static String layoutSummary(YardProblem p) {
        StringBuilder sb = new StringBuilder();
        sb.append("贝位 ").append(p.layout().bayId())
                .append("：").append(p.layout().columns()).append(" 列，")
                .append("箱数 ").append(p.containerCount())
                .append("，装船请求 ").append(p.requests().size()).append(" 条\n");
        for (int c = 0; c < p.layout().columns(); c++) {
            sb.append("  ").append(p.layout().describeColumn(c))
                    .append("，当前 ").append(p.initialColumns().get(c).size()).append(" 箱");
            if (p.layout().hasReeferSocket(c)) {
                sb.append(" [冷藏插座]");
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    public static String initialSnapshot(YardProblem p) {
        return BayState.initial(p).asciiSnapshot();
    }

    public static String solutionReport(YardProblem p, Solution s, boolean verbose) {
        StringBuilder sb = new StringBuilder();
        sb.append("─".repeat(72)).append('\n');
        sb.append("求解器: ").append(s.solverName())
                .append(" | 状态: ").append(s.statusText())
                .append(" | 耗时: ").append(s.elapsedMs()).append(" ms\n");
        sb.append("代价: ").append(s.cost().metricText());
        if (s.provenLowerBoundFlips() != null) {
            sb.append(" | 根状态翻箱下界: ").append(s.provenLowerBoundFlips());
        }
        sb.append('\n');
        sb.append("校验: ").append(s.validation().summary()).append('\n');
        if (!s.validation().issues().isEmpty()) {
            for (String issue : s.validation().issues()) {
                sb.append("  ✗ ").append(issue).append('\n');
            }
        }
        if (s.message() != null && !s.message().isBlank()) {
            sb.append("说明: ").append(s.message()).append('\n');
        }
        if (verbose && s.planValid()) {
            sb.append("作业计划（共 ").append(s.moves().size()).append(" 步）:\n");
            int n = 1;
            for (var move : s.moves()) {
                sb.append(String.format("  %2d. %s%n", n++, move.describe(p)));
            }
        }
        sb.append("─".repeat(72));
        return sb.toString();
    }
}
