package com.ccfb.yard.model;

/**
 * 船方装船顺序中的一条取箱请求。请求按序列下标严格依次服务。
 *
 * <p>顶替语义：{@code (port, weight)} 相同的箱子可互相顶替（题目规则）。
 * {@code reeferRequired} 表示该船位要求冷藏箱（船方订舱硬属性）；
 * 不标注时严格按题目规则，同港同重量级的箱子（含冷藏箱）均可顶替。
 *
 * @param port             卸货港
 * @param weight           重量级
 * @param reeferRequired   是否必须为冷藏箱
 * @param label            船方顺序号/备注，可为 null
 */
public record LoadRequest(String port, WeightClass weight, boolean reeferRequired, String label) {

    public LoadRequest(String port, WeightClass weight) {
        this(port, weight, false, null);
    }

    public LoadRequest(String port, WeightClass weight, boolean reeferRequired) {
        this(port, weight, reeferRequired, null);
    }

    public LoadRequest {
        if (port == null || port.isBlank()) {
            throw new IllegalArgumentException("请求卸货港不能为空");
        }
        if (weight == null) {
            throw new IllegalArgumentException("请求重量级不能为空");
        }
        port = port.trim().toUpperCase();
        if (label != null && label.isBlank()) {
            label = null;
        }
    }

    public SubKey key() {
        return new SubKey(port, weight);
    }

    /** 箱子是否可用于满足本请求。 */
    public boolean matches(Container c) {
        if (c == null) {
            return false;
        }
        if (!port.equals(c.dischargePort()) || weight != c.weightClass()) {
            return false;
        }
        return !reeferRequired || c.reefer();
    }

    public String describe() {
        return (label != null ? label + " " : "") + port + "/" + weight.cn()
                + (reeferRequired ? "/冷藏要求" : "");
    }
}
