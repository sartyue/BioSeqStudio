package org.bioseqstudio.algorithm;

import java.util.List;

/**
 * 多序列比对结果（不可变值对象）。
 *
 * <p>所有行等长（列数 = 比对长度），空位用 '-' 表示。
 * 附带统计信息（保守列/可变列/空位率）与引导树 Newick，
 * 后者能让用户看到"渐进式比对的合并顺序"——这是本项目
 * 可解释性的卖点之一。</p>
 *
 * @param strategyName    产生该结果的策略名（如 "渐进式比对（UPGMA 引导树）"）
 * @param names           行名（与输入序列一一对应，顺序 = 输入顺序）
 * @param rows            比对行（含 '-'，全部等长）
 * @param score           sum-of-pairs 总分（SP 计分，反映整体一致性）
 * @param guideTreeNewick 引导树 Newick（无引导树的策略为 null）
 * @author yuesart
 */
public record MsaResult(String strategyName, List<String> names, List<String> rows,
                        int score, String guideTreeNewick) {

    /** 序列条数 */
    public int rowCount() {
        return rows.size();
    }

    /** 比对长度（列数） */
    public int columnCount() {
        return rows.isEmpty() ? 0 : rows.get(0).length();
    }

    /** 去掉空位后的第 row 行内容（应等于原始序列，可用于自检） */
    public String ungapped(int row) {
        return rows.get(row).replace("-", "");
    }

    /** 整体空位率（%）：所有行的空位总数 / (行数 × 列数) */
    public double gapPercent() {
        long total = (long) rowCount() * columnCount();
        if (total == 0) {
            return 0;
        }
        long gaps = rows.stream().mapToLong(r -> r.chars().filter(ch -> ch == '-').count()).sum();
        return gaps * 100.0 / total;
    }

    /** 完全保守列数：该列所有序列残基相同且无空位 */
    public int conservedColumns() {
        int count = 0;
        for (int c = 0; c < columnCount(); c++) {
            char first = rows.get(0).charAt(c);
            if (first == '-') {
                continue;
            }
            boolean same = true;
            for (int r = 1; r < rowCount(); r++) {
                if (rows.get(r).charAt(c) != first) {
                    same = false;
                    break;
                }
            }
            if (same) {
                count++;
            }
        }
        return count;
    }

    /** 可变列数：非全空位且至少两条序列残基不同的列 */
    public int variableColumns() {
        int count = 0;
        for (int c = 0; c < columnCount(); c++) {
            boolean hasGap = false;
            boolean hasResidue = false;
            char firstResidue = 0;
            boolean variable = false;
            for (int r = 0; r < rowCount(); r++) {
                char ch = rows.get(r).charAt(c);
                if (ch == '-') {
                    hasGap = true;
                } else {
                    if (!hasResidue) {
                        firstResidue = ch;
                        hasResidue = true;
                    } else if (ch != firstResidue) {
                        variable = true;
                    }
                }
            }
            if ((hasGap && hasResidue) || variable) {
                count++;
            }
        }
        return count;
    }

    /**
     * 保守性指示线（Clustal 风格简化版）：
     * '*' 该列残基完全一致且无空位；'.' 无空位但残基不完全一致；' ' 含空位。
     */
    public String conservationLine() {
        StringBuilder sb = new StringBuilder(columnCount());
        for (int c = 0; c < columnCount(); c++) {
            char first = rows.get(0).charAt(c);
            boolean hasGap = false;
            boolean allSame = true;
            for (int r = 0; r < rowCount(); r++) {
                char ch = rows.get(r).charAt(c);
                if (ch == '-') {
                    hasGap = true;
                }
                if (ch != first) {
                    allSame = false;
                }
            }
            sb.append(hasGap ? ' ' : (allSame ? '*' : '.'));
        }
        return sb.toString();
    }

    /**
     * 一致序列（consensus）：每列取出现次数最多的残基；
     * 该残基占非空位序列数过半则大写，否则小写；整列空位显示 '-'。
     */
    public String consensusLine() {
        StringBuilder sb = new StringBuilder(columnCount());
        for (int c = 0; c < columnCount(); c++) {
            int[] counts = new int[26];
            int residues = 0;
            for (int r = 0; r < rowCount(); r++) {
                char ch = rows.get(r).charAt(c);
                if (ch != '-') {
                    counts[ch - 'A']++;
                    residues++;
                }
            }
            if (residues == 0) {
                sb.append('-');
                continue;
            }
            int best = 0;
            for (int t = 1; t < 26; t++) {
                if (counts[t] > counts[best]) {
                    best = t;
                }
            }
            char letter = (char) ('A' + best);
            sb.append(counts[best] * 2 > residues ? letter : Character.toLowerCase(letter));
        }
        return sb.toString();
    }

    /** 摘要报告（状态栏/日志/弹窗用） */
    public String toReport() {
        return String.format(
                "策略：%s%n序列数：%d    比对长度：%d 列    空位率：%.2f%%%n"
                        + "完全保守列：%d    可变列：%d    sum-of-pairs 得分：%d%n"
                        + "引导树：%s",
                strategyName, rowCount(), columnCount(), gapPercent(),
                conservedColumns(), variableColumns(), score,
                guideTreeNewick == null ? "（该策略不使用引导树）" : guideTreeNewick);
    }

    /**
     * 生成块状比对视图（每块 blockWidth 列），形如：
     * <pre>
     * seqA    ATGGCG
     * seqB    ATGGCG
     * seqC    ATGG-G
     *         **** .
     *         ATGGCG      ← 一致序列
     * </pre>
     *
     * @param blockWidth 每块列数（建议 60，界面宽时可用 80）
     */
    public String toFormatted(int blockWidth) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("序列数 %d    比对长度 %d 列    空位率 %.2f%%    "
                        + "保守列 %d    可变列 %d    SP 得分 %d%n%n",
                rowCount(), columnCount(), gapPercent(),
                conservedColumns(), variableColumns(), score));

        // 名称列宽度：最长名字 + 2，最少 8
        int nameWidth = 8;
        for (String name : names) {
            nameWidth = Math.max(nameWidth, name.length() + 2);
        }
        String consensus = consensusLine();
        String conservation = conservationLine();

        for (int start = 0; start < columnCount(); start += blockWidth) {
            int end = Math.min(start + blockWidth, columnCount());
            for (int r = 0; r < rowCount(); r++) {
                sb.append(pad(names.get(r), nameWidth))
                        .append(rows.get(r), start, end).append('\n');
            }
            sb.append(" ".repeat(nameWidth)).append(conservation, start, end).append('\n');
            sb.append(pad("Consensus", nameWidth)).append(consensus, start, end).append("\n\n");
        }
        return sb.toString();
    }

    /** 文本左对齐到固定宽度 */
    private static String pad(String text, int width) {
        return String.format("%-" + width + "s", text);
    }
}
