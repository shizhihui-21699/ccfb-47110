package com.ccfb.yard.engine;

import com.ccfb.yard.model.Container;
import com.ccfb.yard.model.LoadRequest;
import com.ccfb.yard.model.PlanMove;

/** 取箱动作：取出某列顶部且满足当前请求的箱子。合法性由 {@link Actions} 生成时保证。 */
public final class RetrieveAction implements Action {
    private final int column;

    public RetrieveAction(int column) {
        this.column = column;
    }

    public int column() {
        return column;
    }

    @Override
    public PlanMove apply(BayState state) {
        Container box = state.popTop(column);
        int requestIndex = state.nextRequest();
        state.advanceRequest();
        return PlanMove.retrieve(requestIndex, box.id(), column);
    }

    @Override
    public Kind kind() {
        return Kind.RETRIEVE;
    }
}
