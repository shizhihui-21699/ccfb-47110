package com.ccfb.yard.engine;

import com.ccfb.yard.model.Container;
import com.ccfb.yard.model.PlanMove;

/** 翻箱动作：把源列顶部箱子移到同贝另一列，落位合法性（堆高/插座）由 {@link Actions} 保证。 */
public final class RelocateAction implements Action {
    private final int fromColumn;
    private final int toColumn;

    public RelocateAction(int fromColumn, int toColumn) {
        if (fromColumn != toColumn) {
            this.fromColumn = fromColumn;
            this.toColumn = toColumn;
        } else {
            throw new IllegalArgumentException("翻箱源列与目标列不能相同");
        }
    }

    public int fromColumn() {
        return fromColumn;
    }

    public int toColumn() {
        return toColumn;
    }

    @Override
    public PlanMove apply(BayState state) {
        Container box = state.popTop(fromColumn);
        Container below = state.top(toColumn); // push 之前的列顶
        boolean heavyOnLight = below != null && box.weightClass().rank() > below.weightClass().rank();
        state.push(toColumn, box);
        return PlanMove.relocate(box.id(), fromColumn, toColumn, heavyOnLight);
    }

    @Override
    public Kind kind() {
        return Kind.RELOCATE;
    }
}
