package com.ccfb.yard.io;

import com.ccfb.yard.model.BayLayout;
import com.ccfb.yard.model.Container;
import com.ccfb.yard.model.LoadRequest;
import com.ccfb.yard.model.WeightClass;
import com.ccfb.yard.model.YardProblem;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 配箱实例文本格式解析器（零依赖）。
 *
 * <pre>
 * # 以 # 开头为注释；列号一律 1-based（内部转 0-based）
 * bay BAY-A01
 * columns 6
 * max-height 5
 * reefer-columns 3,6          # 带冷藏电源插座的列
 * height-limit 2=4,5=3        # 可选：单列堆高上限覆盖
 *
 * column 1                    # 列块内按书写顺序自底向上
 *   C001 CNSHA LIGHT
 *   C002 PUSHA HEAVY REEFER
 * column 2
 *   ...
 *
 * request CNSHA LIGHT         # 船方装船顺序，逐条严格执行
 * request PUSHA HEAVY REEFER  # 第三段 REEFER 表示该船位要求冷藏箱
 * </pre>
 * 也允许不带 request 关键字的裸请求行 {@code 卸货港 重量级 [REEFER]}。
 */
public final class BayFileParser {

    /** 解析错误（带行号）。 */
    public static final class ParseException extends Exception {
        private final int line;

        public ParseException(int line, String message) {
            super("第 " + line + " 行: " + message);
            this.line = line;
        }

        public int line() {
            return line;
        }
    }

    private BayFileParser() {
    }

    public static YardProblem parseFile(Path path) throws IOException, ParseException {
        String content = Files.readString(path, StandardCharsets.UTF_8);
        return parseString(content);
    }

    public static YardProblem parseString(String content) throws ParseException {
        String bayId = "BAY";
        Integer columns = null;
        int maxHeight = 5;
        List<Integer> reeferCols = new ArrayList<>();
        Map<Integer, Integer> capOverride = new LinkedHashMap<>();
        Map<Integer, List<RawBox>> columnsBoxes = new LinkedHashMap<>();
        List<RawRequest> requests = new ArrayList<>();

        Integer currentCol = null;
        String[] lines = content.split("\r\n|\r|\n", -1);
        for (int lineNo = 1; lineNo <= lines.length; lineNo++) {
            String raw = lines[lineNo - 1];
            String line = stripComment(raw).trim();
            if (line.isEmpty()) {
                continue;
            }
            String[] tok = line.split("\\s+");
            String kw = tok[0].toLowerCase();

            switch (kw) {
                case "bay" -> {
                    if (tok.length < 2) {
                        throw new ParseException(lineNo, "bay 后需要贝位号");
                    }
                    bayId = tok[1];
                }
                case "columns", "col-count", "cols" -> {
                    columns = parseInt(lineNo, tok, 1, "列数");
                }
                case "max-height", "maxheight", "height", "stack-height" -> {
                    maxHeight = parseInt(lineNo, tok, 1, "默认堆高上限");
                }
                case "reefer-columns", "reefer-cols", "reefer" -> {
                    if (tok.length < 2) {
                        throw new ParseException(lineNo, "reefer-columns 后需要逗号分隔的列号");
                    }
                    List<Integer> cols = parseCsvInts(lineNo, tok[1]);
                    for (int c : cols) {
                        if (c < 1) {
                            throw new ParseException(lineNo, "列号必须从 1 开始: " + c);
                        }
                        reeferCols.add(c);
                    }
                }
                case "height-limit", "height-limits", "cap" -> {
                    if (tok.length < 2) {
                        throw new ParseException(lineNo, "height-limit 后需要如 2=4,5=3 的覆盖项");
                    }
                    for (String pair : tok[1].split(",")) {
                        String[] kv = pair.split("[=:]");
                        if (kv.length != 2) {
                            throw new ParseException(lineNo, "堆高覆盖项格式应为 列=高: " + pair);
                        }
                        int col = parsePlainInt(lineNo, kv[0].trim());
                        int h = parsePlainInt(lineNo, kv[1].trim());
                        if (col < 1 || h < 1) {
                            throw new ParseException(lineNo, "堆高覆盖的列号/高度必须为正: " + pair);
                        }
                        capOverride.put(col, h);
                    }
                }
                case "column", "col" -> {
                    if (tok.length < 2) {
                        throw new ParseException(lineNo, "column 后需要列号");
                    }
                    currentCol = parseInt(lineNo, tok, 1, "列号");
                    columnsBoxes.computeIfAbsent(currentCol, k -> new ArrayList<>());
                }
                case "order", "orders", "sequence", "loading-order" -> currentCol = null;
                case "request", "req" -> {
                    if (tok.length < 3) {
                        throw new ParseException(lineNo, "request 行格式: request 卸货港 重量级 [REEFER]");
                    }
                    requests.add(parseRequestTokens(lineNo, tok, 1));
                    currentCol = null;
                }
                default -> {
                    // 列块内的集装箱行：箱号 港 重量级 [REEFER]
                    if (currentCol != null && tok.length >= 3 && tok.length <= 4
                            && isWeightToken(tok[2])) {
                        WeightClass wc = WeightClass.parse(tok[2]);
                        boolean reefer = tok.length == 4 && isReeferToken(tok[3]);
                        if (tok.length == 4 && !reefer) {
                            throw new ParseException(lineNo,
                                    "第 4 段只能是 REEFER/冷藏/RF，实际: " + tok[3]);
                        }
                        columnsBoxes.computeIfAbsent(currentCol, k -> new ArrayList<>())
                                .add(new RawBox(tok[0], tok[1], wc, reefer));
                    } else if (tok.length >= 2 && tok.length <= 3 && isWeightToken(tok[1])) {
                        // 裸请求行：港 重量级 [REEFER]
                        requests.add(parseRequestTokens(lineNo, tok, 0));
                        currentCol = null;
                    } else {
                        throw new ParseException(lineNo,
                                "无法识别的行: " + line + "（支持 bay/columns/max-height/reefer-columns/"
                                        + "height-limit/column/request 或集装箱行）");
                    }
                }
            }
        }

        if (columns == null) {
            throw new ParseException(1, "缺少 columns <列数> 声明");
        }
        for (Integer c : columnsBoxes.keySet()) {
            if (c > columns) {
                throw new ParseException(0, "column " + c + " 超出声明列数 " + columns);
            }
        }
        for (Map.Entry<Integer, Integer> e : capOverride.entrySet()) {
            if (e.getKey() > columns) {
                throw new ParseException(0, "height-limit 列 " + e.getKey() + " 超出列数 " + columns);
            }
        }
        boolean[] finalSocket = new boolean[columns];
        for (int c1 : reeferCols) {
            if (c1 > columns) {
                throw new ParseException(0, "reefer-columns 列 " + c1 + " 超出声明列数 " + columns);
            }
            finalSocket[c1 - 1] = true;
        }
        int[] caps = new int[columns];
        for (int c = 1; c <= columns; c++) {
            caps[c - 1] = capOverride.getOrDefault(c, maxHeight);
        }
        BayLayout layout = new BayLayout(bayId, columns, maxHeight, finalSocket, caps);

        List<List<Container>> initial = new ArrayList<>();
        for (int c = 1; c <= columns; c++) {
            List<Container> col = new ArrayList<>();
            for (RawBox rb : columnsBoxes.getOrDefault(c, List.of())) {
                col.add(new Container(rb.id(), rb.port(), rb.weight(), rb.reefer()));
            }
            initial.add(col);
        }
        List<LoadRequest> reqs = new ArrayList<>();
        for (int i = 0; i < requests.size(); i++) {
            RawRequest rr = requests.get(i);
            reqs.add(new LoadRequest(rr.port(), rr.weight(), rr.reefer(), "R" + (i + 1)));
        }
        return new YardProblem(layout, initial, reqs);
    }

    private static String stripComment(String line) {
        int hash = line.indexOf('#');
        return hash >= 0 ? line.substring(0, hash) : line;
    }

    private static boolean isWeightToken(String t) {
        try {
            WeightClass.parse(t);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static boolean isReeferToken(String t) {
        String u = t.trim().toUpperCase();
        return u.equals("REEFER") || u.equals("RF") || u.equals("R") || t.trim().equals("冷藏");
    }

    private static RawRequest parseRequestTokens(int lineNo, String[] tok, int portIdx)
            throws ParseException {
        if (tok.length < portIdx + 2) {
            throw new ParseException(lineNo, "请求行缺少卸货港或重量级");
        }
        String port = tok[portIdx];
        WeightClass wc;
        try {
            wc = WeightClass.parse(tok[portIdx + 1]);
        } catch (IllegalArgumentException e) {
            throw new ParseException(lineNo, e.getMessage());
        }
        boolean reefer = false;
        if (tok.length > portIdx + 2) {
            String flag = tok[portIdx + 2];
            if (!isReeferToken(flag)) {
                throw new ParseException(lineNo, "请求行第 " + (portIdx + 3)
                        + " 段只能是 REEFER/冷藏/RF，实际: " + flag);
            }
            reefer = true;
        }
        return new RawRequest(port, wc, reefer);
    }

    private static int parseInt(int lineNo, String[] tok, int idx, String what) throws ParseException {
        if (tok.length <= idx) {
            throw new ParseException(lineNo, "缺少 " + what + " 数值");
        }
        return parsePlainInt(lineNo, tok[idx]);
    }

    private static int parsePlainInt(int lineNo, String s) throws ParseException {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            throw new ParseException(lineNo, "不是整数: " + s);
        }
    }

    private static List<Integer> parseCsvInts(int lineNo, String csv) throws ParseException {
        List<Integer> out = new ArrayList<>();
        for (String s : csv.split(",")) {
            if (!s.isBlank()) {
                out.add(parsePlainInt(lineNo, s));
            }
        }
        if (out.isEmpty()) {
            throw new ParseException(lineNo, "逗号列表为空");
        }
        return out;
    }

    private record RawBox(String id, String port, WeightClass weight, boolean reefer) {
    }

    private record RawRequest(String port, WeightClass weight, boolean reefer) {
    }
}
