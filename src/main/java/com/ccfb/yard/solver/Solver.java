package com.ccfb.yard.solver;

import com.ccfb.yard.model.Solution;
import com.ccfb.yard.model.YardProblem;

/** 配箱/翻箱求解器统一接口。实现必须返回经 {@link com.ccfb.yard.engine.PlanValidator} 校验的计划。 */
public interface Solver {

    /** 求解器名称（用于结果展示与对比）。 */
    String name();

    /** 在给定预算内求解。任何实现都不应向调用方抛出求解过程异常（内部失败应返回 FAILED 结果）。 */
    Solution solve(YardProblem problem, SolveBudget budget);
}
