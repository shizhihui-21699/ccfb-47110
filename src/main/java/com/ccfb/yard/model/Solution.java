package com.ccfb.yard.model;

import com.ccfb.yard.engine.PlanValidator;
import com.ccfb.yard.engine.ValidationReport;

import java.util.List;

/**
 * 一次求解的最终结果。计划是否合法不由求解器自陈，而由 {@link PlanValidator}
 * 在初始布局上独立重放全部作业后裁定。
 */
public final class Solution {
    private final SolveStatus status;
    private final String solverName;
    private final List<PlanMove> moves;
    private final Cost cost;
    private final long elapsedMs;
    private final Integer provenLowerBoundFlips;
    private final ValidationReport validation;
    private final String message;

    private Solution(SolveStatus status, String solverName, List<PlanMove> moves, Cost cost,
                     long elapsedMs, Integer provenLowerBoundFlips, ValidationReport validation,
                     String message) {
        this.status = status;
        this.solverName = solverName;
        this.moves = List.copyOf(moves);
        this.cost = cost;
        this.elapsedMs = elapsedMs;
        this.provenLowerBoundFlips = provenLowerBoundFlips;
        this.validation = validation;
        this.message = message;
    }

    /** 用计划构造结果，并立即独立校验；代价以回放重算为准。 */
    public static Solution of(YardProblem problem, String solverName, SolveStatus status,
                               List<PlanMove> moves, long elapsedMs, Integer lowerBoundFlips,
                               String message) {
        ValidationReport report = PlanValidator.validate(problem, moves);
        Cost recomputed = new Cost(report.flips(), report.heavyLightPlacements());
        SolveStatus effective = status;
        if (status != SolveStatus.INFEASIBLE && status != SolveStatus.FAILED && !report.valid()) {
            effective = SolveStatus.FAILED;
        }
        return new Solution(effective, solverName, moves, recomputed, elapsedMs,
                lowerBoundFlips, report, message);
    }

    public static Solution failure(String solverName, String message, long elapsedMs) {
        return new Solution(SolveStatus.FAILED, solverName, List.of(), Cost.ZERO, elapsedMs,
                null, new ValidationReport(false, List.of(message), 0, 0, 0), message);
    }

    public SolveStatus status() {
        return status;
    }

    public String solverName() {
        return solverName;
    }

    public List<PlanMove> moves() {
        return moves;
    }

    public Cost cost() {
        return cost;
    }

    public long elapsedMs() {
        return elapsedMs;
    }

    /** 精确搜索给出的、对剩余/初始问题成立的翻箱数下界（可为 null）。 */
    public Integer provenLowerBoundFlips() {
        return provenLowerBoundFlips;
    }

    public ValidationReport validation() {
        return validation;
    }

    public boolean planValid() {
        return validation.valid();
    }

    public String message() {
        return message;
    }

    public String statusText() {
        switch (status) {
            case OPTIMAL:
                return "最优(已证明)";
            case FEASIBLE:
                return "可行(预算内最佳,未证明最优)";
            case INFEASIBLE:
                return "不可行(已穷尽)";
            case FAILED:
            default:
                return "未得到可行解";
        }
    }
}
