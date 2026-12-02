package com.ccfb.yard.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 一个贝位的完整配箱问题：布局 + 初始堆存（每列自底向上的箱子序列）+ 船方装船顺序。
 *
 * <p>初始列列表中的顺序为“自底向上”：索引 0 是列底，最后一个元素是列顶。
 * 一个贝位独立求解；真实系统可按贝位分解后并行调用本求解器。
 */
public final class YardProblem {
    private final BayLayout layout;
    private final List<List<Container>> initialColumns;
    private final List<LoadRequest> requests;
    private final Map<String, Container> containerById;

    public YardProblem(BayLayout layout, List<List<Container>> initialColumns, List<LoadRequest> requests) {
        if (layout == null) {
            throw new IllegalArgumentException("布局不能为空");
        }
        if (initialColumns == null || initialColumns.size() != layout.columns()) {
            throw new IllegalArgumentException("初始列数必须与布局一致");
        }
        if (requests == null) {
            throw new IllegalArgumentException("装船请求序列不能为空");
        }
        this.layout = layout;
        this.initialColumns = new ArrayList<>();
        this.containerById = new LinkedHashMap<>();
        for (int c = 0; c < layout.columns(); c++) {
            List<Container> col = initialColumns.get(c);
            if (col == null) {
                throw new IllegalArgumentException("第 " + (c + 1) + " 列初始状态为空");
            }
            List<Container> copy = new ArrayList<>(col);
            if (copy.size() > layout.cap(c)) {
                throw new IllegalArgumentException(
                        "第 " + (c + 1) + " 列初始堆高 " + copy.size() + " 超过上限 " + layout.cap(c));
            }
            for (Container box : copy) {
                if (box == null) {
                    throw new IllegalArgumentException("第 " + (c + 1) + " 列存在空箱");
                }
                if (box.reefer() && !layout.hasReeferSocket(c)) {
                    throw new IllegalArgumentException(
                            "冷藏箱 " + box.id() + " 初始位于无插座的" + layout.describeColumn(c));
                }
                Container old = containerById.put(box.id(), box);
                if (old != null) {
                    throw new IllegalArgumentException("箱号重复: " + box.id());
                }
            }
            this.initialColumns.add(copy);
        }
        this.requests = Collections.unmodifiableList(new ArrayList<>(requests));
    }

    public BayLayout layout() {
        return layout;
    }

    /** 返回初始列的深拷贝（自底向上）。 */
    public List<List<Container>> initialColumns() {
        List<List<Container>> copy = new ArrayList<>();
        for (List<Container> col : initialColumns) {
            copy.add(new ArrayList<>(col));
        }
        return copy;
    }

    public List<LoadRequest> requests() {
        return requests;
    }

    public Container containerById(String id) {
        return containerById.get(id);
    }

    public List<Container> allContainers() {
        return List.copyOf(containerById.values());
    }

    public int containerCount() {
        return containerById.size();
    }

    /** 每个请求是否至少存在一个可顶替的箱子（静态可行性的必要条件，不含堆压顺序）。 */
    public boolean hasEligibleContainerForEveryRequest() {
        for (LoadRequest req : requests) {
            boolean found = false;
            for (Container c : containerById.values()) {
                if (req.matches(c)) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                return false;
            }
        }
        return true;
    }
}
