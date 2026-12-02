package com.ccfb.yard.engine;

import java.util.ArrayList;
import java.util.List;

/** 计划独立回放校验报告。 */
public final class ValidationReport {
    private final boolean valid;
    private final List<String> issues;
    private final int flips;
    private final int heavyLightPlacements;
    private final int servedRequests;

    public ValidationReport(boolean valid, List<String> issues, int flips,
                            int heavyLightPlacements, int servedRequests) {
        this.valid = valid;
        this.issues = List.copyOf(issues);
        this.flips = flips;
        this.heavyLightPlacements = heavyLightPlacements;
        this.servedRequests = servedRequests;
    }

    public boolean valid() {
        return valid;
    }

    public List<String> issues() {
        return issues;
    }

    public int flips() {
        return flips;
    }

    public int heavyLightPlacements() {
        return heavyLightPlacements;
    }

    public int servedRequests() {
        return servedRequests;
    }

    public String summary() {
        return (valid ? "校验通过" : "校验失败")
                + "：翻箱 " + flips + "，重压轻落箱 " + heavyLightPlacements
                + "，完成请求 " + servedRequests;
    }

    static ValidationReport failed(List<String> issues) {
        return new ValidationReport(false, issues, 0, 0, 0);
    }

    static ValidationReport combine(int flips, int hl, int served, List<String> issues) {
        return new ValidationReport(issues.isEmpty(), new ArrayList<>(issues), flips, hl, served);
    }
}
