package com.ccfb.yard.model;

/** 求解结果状态。 */
public enum SolveStatus {
    /** 精确搜索在预算内穷尽了状态空间，当前计划为字典序最优。 */
    OPTIMAL,
    /** 启发式/预算截断得到的可行计划（硬约束已全部满足，最优性未证明）。 */
    FEASIBLE,
    /** 精确搜索穷尽后确认不存在满足全部硬约束与顺序的计划。 */
    INFEASIBLE,
    /** 未在预算内得到任何经校验的可行计划（不代表严格不可行）。 */
    FAILED
}
