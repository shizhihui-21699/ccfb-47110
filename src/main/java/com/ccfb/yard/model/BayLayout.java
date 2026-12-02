package com.ccfb.yard.model;

import java.util.Arrays;

/**
 * 一个堆场贝位的物理布局：列数、每列堆高上限、哪些列带冷藏电源插座。
 * 所有列号在内部一律使用 0-based；文件与报告中对用户使用 1-based。
 */
public final class BayLayout {
    private final String bayId;
    private final int columns;
    private final int defaultMaxHeight;
    private final int[] columnCap;
    private final boolean[] reeferSocket;

    public BayLayout(String bayId, int columns, int defaultMaxHeight,
                     boolean[] reeferSocket, int[] columnCap) {
        if (columns <= 0) {
            throw new IllegalArgumentException("列数必须为正");
        }
        if (defaultMaxHeight <= 0) {
            throw new IllegalArgumentException("默认堆高上限必须为正");
        }
        this.bayId = bayId == null || bayId.isBlank() ? "BAY" : bayId.trim();
        this.columns = columns;
        this.defaultMaxHeight = defaultMaxHeight;
        this.reeferSocket = reeferSocket == null
                ? new boolean[columns]
                : Arrays.copyOf(reeferSocket, columns);
        if (this.reeferSocket.length != columns) {
            throw new IllegalArgumentException("插座数组长度与列数不一致");
        }
        if (columnCap == null) {
            this.columnCap = new int[columns];
            Arrays.fill(this.columnCap, defaultMaxHeight);
        } else {
            if (columnCap.length != columns) {
                throw new IllegalArgumentException("列高上限数组长度与列数不一致");
            }
            this.columnCap = Arrays.copyOf(columnCap, columns);
            for (int h : this.columnCap) {
                if (h <= 0) {
                    throw new IllegalArgumentException("每列堆高上限必须为正");
                }
            }
        }
    }

    public static BayLayout of(String bayId, int columns, int maxHeight, int... reeferColumns0Based) {
        boolean[] socket = new boolean[columns];
        for (int c : reeferColumns0Based) {
            if (c < 0 || c >= columns) {
                throw new IllegalArgumentException("冷藏插座列号越界: " + c);
            }
            socket[c] = true;
        }
        return new BayLayout(bayId, columns, maxHeight, socket, null);
    }

    public String bayId() {
        return bayId;
    }

    public int columns() {
        return columns;
    }

    public int defaultMaxHeight() {
        return defaultMaxHeight;
    }

    /** 某列的堆高上限（该列最多叠多少箱）。 */
    public int cap(int col) {
        checkCol(col);
        return columnCap[col];
    }

    public boolean hasReeferSocket(int col) {
        checkCol(col);
        return reeferSocket[col];
    }

    public int totalCapacity() {
        int sum = 0;
        for (int h : columnCap) {
            sum += h;
        }
        return sum;
    }

    /**
     * 硬约束判定：把箱子 c 落到 col 列、当前高度 currentHeight 之后是否合法。
     * 含堆高上限与冷藏插座两项硬约束。
     */
    public boolean canPlace(Container c, int col, int currentHeight) {
        if (c == null || col < 0 || col >= columns) {
            return false;
        }
        if (currentHeight < 0 || currentHeight >= columnCap[col]) {
            return false; // 已满或状态异常
        }
        if (c.reefer() && !reeferSocket[col]) {
            return false; // 冷藏箱只能落在有电源插座的列
        }
        return true;
    }

    private void checkCol(int col) {
        if (col < 0 || col >= columns) {
            throw new IndexOutOfBoundsException("列号越界(0-based): " + col + "，列数=" + columns);
        }
    }

    public String describeColumn(int col) {
        return "列" + (col + 1) + "(上限" + columnCap[col] + (reeferSocket[col] ? "/冷藏插座" : "") + ")";
    }
}
