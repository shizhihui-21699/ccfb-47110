package com.ccfb.yard.engine;

import com.ccfb.yard.model.PlanMove;

/** 一个可在 {@link BayState} 上执行的原子动作；执行后返回对应的作业记录。 */
public interface Action {

    /** 在状态副本上执行动作并返回作业记录（记录中的重压轻标记由实际落位邻接关系重算）。 */
    PlanMove apply(BayState state);

    /** 动作类别，用于搜索排序。 */
    default Kind kind() {
        return Kind.OTHER;
    }

    enum Kind {
        RETRIEVE, RELOCATE, OTHER
    }
}
