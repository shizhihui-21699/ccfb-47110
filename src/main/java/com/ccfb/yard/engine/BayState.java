package com.ccfb.yard.engine;

import com.ccfb.yard.model.BayLayout;
import com.ccfb.yard.model.Container;
import com.ccfb.yard.model.YardProblem;

import java.util.ArrayList;
import java.util.List;

/**
 * 求解过程中的可变贝位状态。每列为自底向上的 {@link ArrayList}（末元素为列顶）。
 * 搜索节点通过 {@link #copy()} 取得独立副本，避免回溯式撤销的出错面。
 */
public final class BayState {
    private final BayLayout layout;
    private final List<List<Container>> columns;
    private int nextRequest;

    public BayState(BayLayout layout, List<List<Container>> columns, int nextRequest) {
        this.layout = layout;
        this.columns = columns;
        this.nextRequest = nextRequest;
    }

    public static BayState initial(YardProblem problem) {
        return new BayState(problem.layout(), problem.initialColumns(), 0);
    }

    public BayState copy() {
        List<List<Container>> cols = new ArrayList<>(layout.columns());
        for (List<Container> col : columns) {
            cols.add(new ArrayList<>(col));
        }
        return new BayState(layout, cols, nextRequest);
    }

    public BayLayout layout() {
        return layout;
    }

    public int height(int col) {
        return columns.get(col).size();
    }

    public Container top(int col) {
        List<Container> column = columns.get(col);
        return column.isEmpty() ? null : column.get(column.size() - 1);
    }

    /** 自底向上的列视图（调用方不应修改）。 */
    public List<Container> column(int col) {
        return columns.get(col);
    }

    public Container popTop(int col) {
        List<Container> c = columns.get(col);
        if (c.isEmpty()) {
            throw new IllegalStateException("列 " + (col + 1) + " 为空，无法取顶");
        }
        return c.remove(c.size() - 1);
    }

    public void push(int col, Container container) {
        columns.get(col).add(container);
    }

    public int nextRequest() {
        return nextRequest;
    }

    public void advanceRequest() {
        nextRequest++;
    }

    public boolean finished(int requestCount) {
        return nextRequest >= requestCount;
    }

    /**
     * 规范状态键：请求下标 + 每列箱子 id（底→顶，列内用 &gt; 连接，列间用 | 连接）。
     * 用于记忆化去重与束搜索去重。
     */
    public String key() {
        StringBuilder sb = new StringBuilder(64);
        sb.append(nextRequest).append('@');
        for (int c = 0; c < layout.columns(); c++) {
            if (c > 0) {
                sb.append('|');
            }
            List<Container> col = columns.get(c);
            for (int i = 0; i < col.size(); i++) {
                if (i > 0) {
                    sb.append('>');
                }
                sb.append(col.get(i).id());
            }
        }
        return sb.toString();
    }

    /** 便于日志的 ASCII 快照（列号 1-based，顶部在上）。 */
    public String asciiSnapshot() {
        int maxH = 0;
        for (int c = 0; c < layout.columns(); c++) {
            maxH = Math.max(maxH, height(c));
        }
        StringBuilder sb = new StringBuilder();
        for (int tier = maxH; tier >= 1; tier--) {
            for (int c = 0; c < layout.columns(); c++) {
                int h = height(c);
                if (tier <= h) {
                    Container box = column(c).get(tier - 1);
                    sb.append(pad(box.id(), 10));
                } else {
                    sb.append(pad(".", 10));
                }
            }
            sb.append('\n');
        }
        for (int c = 0; c < layout.columns(); c++) {
            String marker = (layout.hasReeferSocket(c) ? "R" : " ") + (c + 1);
            sb.append(pad(marker, 10));
        }
        return sb.toString();
    }

    private static String pad(String s, int width) {
        if (s.length() >= width) {
            return s.length() == width ? s : s.substring(0, width - 1) + "…";
        }
        return s + " ".repeat(width - s.length());
    }
}
