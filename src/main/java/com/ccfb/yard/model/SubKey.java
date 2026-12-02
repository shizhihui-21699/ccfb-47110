package com.ccfb.yard.model;

/** 顶替键：同一卸货港且同一重量级的箱子在出箱时可互相顶替。 */
public record SubKey(String port, WeightClass weight) {
    public SubKey {
        if (port == null || port.isBlank()) {
            throw new IllegalArgumentException("卸货港不能为空");
        }
        if (weight == null) {
            throw new IllegalArgumentException("重量级不能为空");
        }
        port = port.trim().toUpperCase();
    }
}
