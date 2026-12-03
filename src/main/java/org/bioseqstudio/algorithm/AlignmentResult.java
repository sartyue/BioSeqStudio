package org.bioseqstudio.algorithm;

/**
 * 双序列比对结果（不可变值对象）。
 *
 * <p>三行对齐串等长：alignedA / matchLine / alignedB，
 * 空位用 '-' 表示，matchLine 中 '|' 表示完全匹配，空格表示错配或空位。</p>
 *
 * @param alignedA   序列 A 的比对串（含 '-'）
 * @param alignedB   序列 B 的比对串（含 '-'）
 * @param matchLine  匹配指示线（'|' = 匹配）
 * @param score      最优路径的比对得分
 * @param matches    完全匹配的列数
 * @param gaps       空位列数（两条序列的 '-' 总数）
 */
public record AlignmentResult(String alignedA, String alignedB, String matchLine,
                              int score, int matches, int gaps) {

    /** 比对总长度（对齐后的列数） */
    public int alignmentLength() {
        return alignedA.length();
    }

    /** 一致度 = 匹配列数 / 比对总长度 × 100（空序列返回 0） */
    public double identityPercent() {
        return alignmentLength() == 0 ? 0.0 : matches * 100.0 / alignmentLength();
    }

    /**
     * 生成人类可读的比对报告（块状显示，每块 blockWidth 列）。
     *
     * <p>输出示例（60 列一块，名称左对齐）：</p>
     * <pre>
     * 比对得分：124   一致度：85.00%（102/120）   空位数：9
     *
     * seqA    ATGGCGAATT CGATCGATCG ...
     *         |||| ||||| ...
     * seqB    ATGGTGAATT CGATCGATCG ...
     * </pre>
     *
     * @param nameA      序列 A 显示名
     * @param nameB      序列 B 显示名
     * @param blockWidth 每块显示的列数（建议 60）
     */
    public String toFormatted(String nameA, String nameB, int blockWidth) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("比对得分：%d    一致度：%.2f%%（%d/%d）    空位数：%d%n%n",
                score, identityPercent(), matches, alignmentLength(), gaps));

        // 名称列宽度：取两个名字的较长者 + 2 空隙，最少 10 列
        int nameWidth = Math.max(10, Math.max(nameA.length(), nameB.length()) + 2);

        for (int start = 0; start < alignmentLength(); start += blockWidth) {
            int end = Math.min(start + blockWidth, alignmentLength());
            sb.append(pad(nameA, nameWidth)).append(alignedA, start, end).append('\n');
            sb.append(" ".repeat(nameWidth)).append(matchLine, start, end).append('\n');
            sb.append(pad(nameB, nameWidth)).append(alignedB, start, end).append('\n').append('\n');
        }
        return sb.toString();
    }

    /** 文本左对齐到固定宽度 */
    private static String pad(String text, int width) {
        return String.format("%-" + width + "s", text);
    }
}
