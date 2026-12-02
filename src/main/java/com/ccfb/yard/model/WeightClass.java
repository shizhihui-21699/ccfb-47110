package com.ccfb.yard.model;

/** 重量级（箱级）。rank 越大越重，用于“重箱压轻箱”判定与顶替分组。 */
public enum WeightClass {
    LIGHT(1, "轻"), MEDIUM(2, "中"), HEAVY(3, "重");

    private final int rank;
    private final String cn;

    WeightClass(int rank, String cn) {
        this.rank = rank;
        this.cn = cn;
    }

    public int rank() {
        return rank;
    }

    public String cn() {
        return cn;
    }

    public static WeightClass parse(String token) {
        if (token == null) {
            throw new IllegalArgumentException("重量级为空");
        }
        switch (token.trim().toUpperCase()) {
            case "LIGHT":
            case "L":
            case "1":
            case "轻":
                return LIGHT;
            case "MEDIUM":
            case "M":
            case "2":
            case "中":
                return MEDIUM;
            case "HEAVY":
            case "H":
            case "3":
            case "重":
                return HEAVY;
            default:
                throw new IllegalArgumentException(
                        "无法识别的重量级: " + token + "（应为 LIGHT/MEDIUM/HEAVY 或 轻/中/重 或 1/2/3）");
        }
    }
}
