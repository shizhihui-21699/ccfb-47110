package com.ccfb.yard.app;

import com.ccfb.yard.io.BayFileParser;
import com.ccfb.yard.model.Solution;
import com.ccfb.yard.model.SolveStatus;
import com.ccfb.yard.model.YardProblem;
import com.ccfb.yard.solver.AdaptiveSolver;
import com.ccfb.yard.solver.BeamSolver;
import com.ccfb.yard.solver.ExactDfsSolver;
import com.ccfb.yard.solver.GreedySolver;
import com.ccfb.yard.solver.MultiGreedySolver;
import com.ccfb.yard.solver.SolveBudget;
import com.ccfb.yard.solver.Solver;

import java.nio.file.Path;
import java.util.Locale;

/**
 * 命令行入口：
 * <pre>
 *   java com.ccfb.yard.app.YardCli &lt;实例文件&gt; [--solver auto|greedy|multi|exact|beam]
 *                                  [--time-ms 8000] [--nodes 300000] [--width 120] [--quiet]
 * </pre>
 * 退出码：0=得到经校验的可行/最优计划；2=确认不可行；1=用法/解析/系统错误。
 */
public final class YardCli {

    public static void main(String[] args) {
        int exit = run(args);
        System.exit(exit);
    }

    static int run(String[] args) {
        if (args.length < 1 || hasFlag(args, "--help", "-h")) {
            printUsage();
            return args.length < 1 ? 1 : 0;
        }
        Path file = Path.of(args[0]);
        String solverName = option(args, "--solver", "auto");
        long timeMs = Long.parseLong(option(args, "--time-ms", "8000"));
        int nodes = Integer.parseInt(option(args, "--nodes", "300000"));
        int width = Integer.parseInt(option(args, "--width", "120"));
        boolean quiet = hasFlag(args, "--quiet");

        YardProblem problem;
        try {
            problem = BayFileParser.parseFile(file);
        } catch (BayFileParser.ParseException e) {
            System.err.println("实例解析失败: " + e.getMessage());
            return 1;
        } catch (Exception e) {
            System.err.println("读取实例失败: " + e);
            return 1;
        }

        SolveBudget budget = new SolveBudget(timeMs, nodes, width);
        Solver solver = switch (solverName.toLowerCase(Locale.ROOT)) {
            case "greedy" -> new GreedySolver(GreedySolver.DestinationPolicy.BALANCED);
            case "multi", "multigreedy" -> new MultiGreedySolver();
            case "exact" -> new ExactDfsSolver(budget);
            case "beam" -> new BeamSolver(budget);
            case "auto", "adaptive" -> new AdaptiveSolver(budget);
            default -> {
                System.err.println("未知求解器: " + solverName + "（可选 auto/greedy/multi/exact/beam）");
                yield null;
            }
        };
        if (solver == null) {
            return 1;
        }

        if (!quiet) {
            System.out.println(ReportPrinter.layoutSummary(problem));
            System.out.println("初始贝位快照（列底→列顶的垂直视图，R=冷藏插座列）:");
            System.out.print(ReportPrinter.initialSnapshot(problem));
            System.out.println();
        }

        Solution solution;
        try {
            solution = solver.solve(problem, budget);
        } catch (Exception e) {
            System.err.println("求解异常: " + e);
            e.printStackTrace(System.err);
            return 1;
        }

        System.out.println(ReportPrinter.solutionReport(problem, solution, !quiet));
        if (!solution.planValid()) {
            return solution.status() == SolveStatus.INFEASIBLE ? 2 : 1;
        }
        return 0;
    }

    private static boolean hasFlag(String[] args, String... names) {
        for (String a : args) {
            for (String n : names) {
                if (a.equals(n)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static String option(String[] args, String name, String def) {
        for (int i = 0; i < args.length - 1; i++) {
            if (args[i].equals(name)) {
                return args[i + 1];
            }
        }
        return def;
    }

    private static void printUsage() {
        System.out.println("用法: YardCli <实例文件> [选项]");
        System.out.println("  --solver <auto|greedy|multi|exact|beam>  求解器（默认 auto）");
        System.out.println("  --time-ms <毫秒>                           时间预算（默认 8000）");
        System.out.println("  --nodes <节点数>                           精确搜索节点上限（默认 300000）");
        System.out.println("  --width <束宽>                             束搜索宽度（默认 120）");
        System.out.println("  --quiet                                    只输出结论与计划摘要");
        System.out.println("  --help                                     显示帮助");
    }
}
