package com.ccfb.yard.model;

import java.util.Objects;

/**
 * 堆场中的一个集装箱。
 *
 * @param id            箱号，全局唯一
 * @param dischargePort 卸货港
 * @param weightClass   重量级
 * @param reefer        是否冷藏箱
 * @param weightTons    实际重量（吨），0 表示未提供
 */
public final class Container {
    private final String id;
    private final String dischargePort;
    private final WeightClass weightClass;
    private final boolean reefer;
    private final int weightTons;

    public Container(String id, String dischargePort, WeightClass weightClass, boolean reefer) {
        this(id, dischargePort, weightClass, reefer, 0);
    }

    public Container(String id, String dischargePort, WeightClass weightClass, boolean reefer, int weightTons) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("箱号不能为空");
        }
        if (dischargePort == null || dischargePort.isBlank()) {
            throw new IllegalArgumentException("箱 " + id + " 的卸货港不能为空");
        }
        if (weightClass == null) {
            throw new IllegalArgumentException("箱 " + id + " 的重量级不能为空");
        }
        this.id = id.trim();
        this.dischargePort = dischargePort.trim().toUpperCase();
        this.weightClass = weightClass;
        this.reefer = reefer;
        this.weightTons = weightTons;
    }

    public String id() {
        return id;
    }

    public String dischargePort() {
        return dischargePort;
    }

    public WeightClass weightClass() {
        return weightClass;
    }

    public boolean reefer() {
        return reefer;
    }

    public int weightTons() {
        return weightTons;
    }

    public SubKey subKey() {
        return new SubKey(dischargePort, weightClass);
    }

    /** 该箱是否满足某条装船请求（顶替规则只认卸货港+重量级；冷藏要求由请求显式标注）。 */
    public boolean eligibleFor(LoadRequest req) {
        return req != null && req.matches(this);
    }

    public String display() {
        return id + "[" + dischargePort + "/" + weightClass.cn() + (reefer ? "/冷藏" : "") + "]";
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Container c)) {
            return false;
        }
        return id.equals(c.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    @Override
    public String toString() {
        return display();
    }
}
