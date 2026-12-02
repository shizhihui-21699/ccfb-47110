package com.ccfb.yard.app;

import com.ccfb.yard.model.BayLayout;
import com.ccfb.yard.model.Container;
import com.ccfb.yard.model.LoadRequest;
import com.ccfb.yard.model.WeightClass;
import com.ccfb.yard.model.YardProblem;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * 内置演示/自测场景。手工场景的最优代价已在类注释中给出，
 * 供自测断言“精确求解器确实找到已知最优”。
 */
public final class ExampleScenarios {

    private ExampleScenarios() {
    }

    /** 命名场景。 */
    public record Named(String name, String description, YardProblem problem, int expectedOptimalFlips) {
    }

    private static Container box(String id, String port, WeightClass wc) {
        return new Container(id, port, wc, false);
    }

    private static Container reefer(String id, String port, WeightClass wc) {
        return new Container(id, port, wc, true);
    }

    private static LoadRequest req(String port, WeightClass wc) {
        return new LoadRequest(port, wc);
    }

    private static LoadRequest reeferReq(String port, WeightClass wc) {
        return new LoadRequest(port, wc, true);
    }

    /**
     * 场景 1：落列选择决定翻箱次数。
     * 列A 底[T0(CNSHA轻)] 顶[B2(PUSHA重)]；列B [T1(PUSHA中)]；列C [T3(USNY重)]。
     * R0 CNSHA轻 只能取 T0，B2 必须翻出；翻到 C 压在同重量级 T3 上 => 仅 1 翻 0 重压轻，最优 (1,0)。
     * 若误翻到 B 压在 T1(中) 上则产生 1 次重压轻（翻箱数仍为 1，字典序下次优）。
     */
    public static YardProblem classicChoice() {
        BayLayout layout = BayLayout.of("CLASSIC", 3, 4);
        List<List<Container>> cols = List.of(
                new ArrayList<>(List.of(box("T0", "CNSHA", WeightClass.LIGHT),
                        box("B2", "PUSHA", WeightClass.HEAVY))),
                new ArrayList<>(List.of(box("T1", "PUSHA", WeightClass.MEDIUM))),
                new ArrayList<>(List.of(box("T3", "USNY", WeightClass.HEAVY))));
        List<LoadRequest> requests = List.of(
                req("CNSHA", WeightClass.LIGHT),
                req("PUSHA", WeightClass.MEDIUM),
                req("PUSHA", WeightClass.HEAVY),
                req("USNY", WeightClass.HEAVY));
        return new YardProblem(layout, cols, requests);
    }

    /**
     * 场景 2：顶替规则直接消灭翻箱。
     * A 列叠两个 PUSHA 重箱 G1(底)/G2(顶)；B 列 CNSHA 轻 H1。
     * 前两条请求都是 PUSHA/重，直接从列顶取 G2、再取 G1 => 最优 (0,0)。
     */
    public static YardProblem substitutionZero() {
        BayLayout layout = BayLayout.of("SUB-ZERO", 2, 3);
        List<List<Container>> cols = List.of(
                new ArrayList<>(List.of(box("G1", "PUSHA", WeightClass.HEAVY),
                        box("G2", "PUSHA", WeightClass.HEAVY))),
                new ArrayList<>(List.of(box("H1", "CNSHA", WeightClass.LIGHT))));
        List<LoadRequest> requests = List.of(
                req("PUSHA", WeightClass.HEAVY),
                req("PUSHA", WeightClass.HEAVY),
                req("CNSHA", WeightClass.LIGHT));
        return new YardProblem(layout, cols, requests);
    }

    /**
     * 场景 3：顶替组的箱子都被压在下面，选择先救哪个目标都至少要 2 翻。
     * A: G1(PH重,底) + X1(CN轻,顶)；B: G2(PH重,底) + X2(CN中,顶)；C: H1(USNY重)。
     * 请求 PH重×2、CN轻、CN中、USNY重。最优 (2,0)：X1 翻到 C（轻压重，无违规），
     * X2 翻到空 A；两次翻箱均不形成重压轻。
     */
    public static YardProblem substitutionBuried() {
        BayLayout layout = BayLayout.of("SUB-BURIED", 3, 3);
        List<List<Container>> cols = List.of(
                new ArrayList<>(List.of(box("G1", "PUSHA", WeightClass.HEAVY),
                        box("X1", "CNSHA", WeightClass.LIGHT))),
                new ArrayList<>(List.of(box("G2", "PUSHA", WeightClass.HEAVY),
                        box("X2", "CNSHA", WeightClass.MEDIUM))),
                new ArrayList<>(List.of(box("H1", "USNY", WeightClass.HEAVY))));
        List<LoadRequest> requests = List.of(
                req("PUSHA", WeightClass.HEAVY),
                req("PUSHA", WeightClass.HEAVY),
                req("CNSHA", WeightClass.LIGHT),
                req("CNSHA", WeightClass.MEDIUM),
                req("USNY", WeightClass.HEAVY));
        return new YardProblem(layout, cols, requests);
    }

    /**
     * 场景 4：冷藏硬约束 + 字典序取舍。
     * 列1(有插座 A): D0(CN轻,底) 被冷藏重箱 RB 压住（RB 初始合规地在插座列）；
     * 列2(无插座 B): HB(USNY重)；列3(有插座 R): RL(CN中,普通箱)；列4(无插座): 空。
     * 请求首条 CN轻 只能取 D0。RB 翻箱时只能去另一个插座列=列3，且必然压在 RL(中) 上
     * => 直接路线 (1翻,1重压轻)。另一条路线先把 RL 辅助翻到列2/列4（第 1 翻），
     * 再把 RB 翻到空出的列3（第 2 翻，0 重压轻）=> (2,0)。
     * 按“翻箱优先”的字典序，最优为 (1,1)——这正是“求不到全优时接受什么解”的判据示例。
     */
    public static YardProblem reeferForced() {
        BayLayout layout = BayLayout.of("REEFER-FORCED", 4, 3, 0, 2); // 0-based 列0、列2 有插座
        List<List<Container>> cols = List.of(
                new ArrayList<>(List.of(box("D0", "CNSHA", WeightClass.LIGHT),
                        reefer("RB", "PUSHA", WeightClass.HEAVY))),
                new ArrayList<>(List.of(box("HB", "USNY", WeightClass.HEAVY))),
                new ArrayList<>(List.of(box("RL", "CNSHA", WeightClass.MEDIUM))),
                new ArrayList<>());
        List<LoadRequest> requests = List.of(
                req("CNSHA", WeightClass.LIGHT),
                reeferReq("PUSHA", WeightClass.HEAVY),
                req("CNSHA", WeightClass.MEDIUM),
                req("USNY", WeightClass.HEAVY));
        return new YardProblem(layout, cols, requests);
    }

    /**
     * 场景 5：同翻箱数下避免重压轻。
     * A: D0(CN轻) 被 HX(PUSHA重) 压；B: LM(EURO轻)；C: HH(USNY重)。
     * HX 可翻到 B（重压轻，+1 质量代价）或 C（重压重，无违规）=> 最优 (1,0)。
     */
    public static YardProblem heavyLightChoice() {
        BayLayout layout = BayLayout.of("HL-CHOICE", 3, 3);
        List<List<Container>> cols = List.of(
                new ArrayList<>(List.of(box("D0", "CNSHA", WeightClass.LIGHT),
                        box("HX", "PUSHA", WeightClass.HEAVY))),
                new ArrayList<>(List.of(box("LM", "EURO", WeightClass.LIGHT))),
                new ArrayList<>(List.of(box("HH", "USNY", WeightClass.HEAVY))));
        List<LoadRequest> requests = List.of(
                req("CNSHA", WeightClass.LIGHT),
                req("PUSHA", WeightClass.HEAVY),
                req("EURO", WeightClass.LIGHT),
                req("USNY", WeightClass.HEAVY));
        return new YardProblem(layout, cols, requests);
    }

    /**
     * 场景 6：容量死锁。两列均堆到上限 2，首条请求的两个 PUSHA 重箱都在列底被压，
     * 且没有任何空闲堆位可供翻箱 => 精确搜索应判定 INFEASIBLE。
     */
    public static YardProblem capacityDeadlock() {
        BayLayout layout = BayLayout.of("DEADLOCK", 2, 2);
        List<List<Container>> cols = List.of(
                new ArrayList<>(List.of(box("G0", "PUSHA", WeightClass.HEAVY),
                        box("X0", "CNSHA", WeightClass.MEDIUM))),
                new ArrayList<>(List.of(box("G1", "PUSHA", WeightClass.HEAVY),
                        box("X1", "USNY", WeightClass.LIGHT))));
        List<LoadRequest> requests = List.of(
                req("PUSHA", WeightClass.HEAVY),
                req("CNSHA", WeightClass.MEDIUM),
                req("USNY", WeightClass.LIGHT));
        return new YardProblem(layout, cols, requests);
    }

    /** 全部手工场景（含已知最优翻箱数；死锁场景为 -1 表示不可行）。 */
    public static List<Named> handScenarios() {
        return List.of(
                new Named("经典落列选择", "3列/上限4，翻箱落点决定是否产生重压轻",
                        classicChoice(), 1),
                new Named("顶替零翻箱", "同港同重量级互相顶替，列顶直取",
                        substitutionZero(), 0),
                new Named("顶替且双双被压", "两个顶替目标均被挡，至少 2 翻",
                        substitutionBuried(), 2),
                new Named("冷藏硬约束取舍", "冷藏阻挡箱只能进插座列，接受 1 次重压轻换少 1 翻",
                        reeferForced(), 1),
                new Named("重压轻落点规避", "同翻箱数下选择重压重落点",
                        heavyLightChoice(), 1),
                new Named("容量死锁", "满列且无空堆位，顺序首项被压",
                        capacityDeadlock(), -1));
    }

    /**
     * 确定性随机规模实例：初始堆存保证满足堆高/插座静态约束；请求序列由随机抽取的箱子
     * （连同其冷藏属性）派生，保证每条请求至少有一个“见证箱”。
     */
    public static YardProblem randomScale(long seed, int cols, int cap,
                                          int targetBoxes, int requestCount) {
        Random rnd = new Random(seed);
        List<Integer> perm = new ArrayList<>();
        for (int c = 0; c < cols; c++) {
            perm.add(c);
        }
        Collections.shuffle(perm, rnd);
        // 至少 2 个插座列：否则唯一插座列里的冷藏阻挡箱没有“同贝其他插座列”可翻，
        // 会制造出与现场不符的人为死锁（真实贝位通常有多条冷藏列）。
        int socketCount = Math.min(cols, Math.max(2, (int) Math.round(cols * 0.4)));
        boolean[] socket = new boolean[cols];
        for (int i = 0; i < socketCount && i < cols; i++) {
            socket[perm.get(i)] = true;
        }
        BayLayout layout = new BayLayout("RND-" + seed, cols, cap, socket, null);

        String[] ports = {"CNSHA", "PUSHA", "USNY", "HKG", "SGSIN"};
        List<Container> reefers = new ArrayList<>();
        List<Container> dry = new ArrayList<>();
        int n = Math.min(targetBoxes, cols * cap - 2); // 始终留至少 2 个空闲堆层
        for (int i = 0; i < n; i++) {
            boolean isReefer = rnd.nextDouble() < 0.18;
            Container c = new Container("B" + String.format("%04d", i + 1),
                    ports[rnd.nextInt(ports.length)],
                    WeightClass.values()[rnd.nextInt(3)], isReefer);
            (isReefer ? reefers : dry).add(c);
        }

        List<List<Container>> colLists = new ArrayList<>();
        for (int c = 0; c < cols; c++) {
            colLists.add(new ArrayList<>());
        }
        List<Integer> socketCols = new ArrayList<>();
        for (int c = 0; c < cols; c++) {
            if (socket[c]) {
                socketCols.add(c);
            }
        }
        // 冷藏箱优先放到当前最矮的插座列，保证不超上限
        for (Container c : reefers) {
            int best = -1;
            int bestH = Integer.MAX_VALUE;
            for (int sc : socketCols) {
                int h = colLists.get(sc).size();
                if (h < cap && h < bestH) {
                    best = sc;
                    bestH = h;
                }
            }
            if (best < 0) {
                throw new IllegalStateException("冷藏插座总容量不足");
            }
            colLists.get(best).add(c);
        }
        // 普通箱随机放入仍有空间的列
        for (Container c : dry) {
            List<Integer> eligible = new ArrayList<>();
            for (int cc = 0; cc < cols; cc++) {
                if (colLists.get(cc).size() < cap) {
                    eligible.add(cc);
                }
            }
            if (eligible.isEmpty()) {
                throw new IllegalStateException("堆存容量不足");
            }
            colLists.get(eligible.get(rnd.nextInt(eligible.size()))).add(c);
        }

        List<Container> pool = new ArrayList<>();
        for (List<Container> col : colLists) {
            pool.addAll(col);
        }
        Collections.shuffle(pool, rnd);
        int m = Math.min(requestCount, pool.size());
        List<LoadRequest> requests = new ArrayList<>();
        for (int i = 0; i < m; i++) {
            // 严格按题目顶替规则：请求键只含卸货港+重量级（不把冷藏维度写入顶替键）；
            // 冷藏箱的特殊性由“翻落只能进插座列”的硬约束在求解中体现。
            Container witness = pool.get(i);
            requests.add(new LoadRequest(witness.dischargePort(), witness.weightClass(),
                    false, "R" + (i + 1)));
        }
        return new YardProblem(layout, colLists, requests);
    }
}
