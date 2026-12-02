package com.ccfb.yard.model;

/**
 * 方案代价。目标按字典序优化：
 * <ol>
 *   <li>{@code flips} 翻箱（倒箱/翻箱）次数 —— 码头核心 KPI，每次翻箱 = 一次额外吊车作业；</li>
 *   <li>{@code heavyLightPlacements} 翻箱落箱时新形成的“重箱直接压轻箱”相邻对数 —— 堆存质量软目标。</li>
 * </ol>
 * 字典序意味着：不为减少重压轻而多翻一次箱（翻箱是更贵的作业）。
 */
public record Cost(int flips, int heavyLightPlacements) implements Comparable<Cost> {

    public static final Cost ZERO = new Cost(0, 0);

    public Cost addFlip(boolean heavyOnLight) {
        return new Cost(flips + 1, heavyLightPlacements + (heavyOnLight ? 1 : 0));
    }

    public Cost add(Cost other) {
        return new Cost(flips + other.flips(), heavyLightPlacements + other.heavyLightPlacements());
    }

    @Override
    public int compareTo(Cost o) {
        int byFlips = Integer.compare(flips, o.flips());
        if (byFlips != 0) {
            return byFlips;
        }
        return Integer.compare(heavyLightPlacements, o.heavyLightPlacements());
    }

    public boolean isBetterThan(Cost other) {
        return compareTo(other) < 0;
    }

    public String metricText() {
        return flips + " 次翻箱 / " + heavyLightPlacements + " 次重压轻落箱";
    }
}
