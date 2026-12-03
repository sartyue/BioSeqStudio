package org.bioseqstudio.algorithm;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 氨基酸组成统计（不可变值对象）。
 *
 * <p>输入是翻译产物（蛋白质序列，单字母编码），统计 20 种标准氨基酸
 * 各自的出现次数与占比，并单独记录终止符 '*' 与非标准字符
 * （X、B、Z、U 等）。</p>
 *
 * <p>统计口径说明（论文需交代清楚）：
 * 百分比分母为<strong>非终止符残基总数</strong>——终止符不是氨基酸，
 * 计入会稀释每种残基的比例；非标准字符计入分母但在报告中单列。</p>
 *
 * @param counts 20 种标准氨基酸的计数（键为单字母编码）
 * @param stop   终止符 '*' 的数量（未截断的翻译产物可能含多个）
 * @param other  非标准字符数量（X/B/Z/U 等，计入残基总数）
 * @author yuesart
 */
public record AminoAcidComposition(Map<Character, Long> counts, long stop, long other) {

    /** 20 种标准氨基酸的单字母编码（固定顺序，用于报告表格） */
    public static final String STANDARD_RESIDUES = "ACDEFGHIKLMNPQRSTVWY";

    /**
     * 统计一条蛋白质序列的氨基酸组成。
     *
     * @param protein 蛋白质序列（大小写均可，可含 '*' 终止符与 X 等非标准字符）
     * @return 组成统计结果
     * @throws IllegalArgumentException 序列为空
     */
    public static AminoAcidComposition of(String protein) {
        if (protein == null || protein.isBlank()) {
            throw new IllegalArgumentException("蛋白质序列不能为空");
        }
        Map<Character, Long> counts = new LinkedHashMap<>();
        for (char residue : STANDARD_RESIDUES.toCharArray()) {
            counts.put(residue, 0L);
        }

        long stop = 0;
        long other = 0;
        for (char ch : protein.toUpperCase().toCharArray()) {
            if (ch == '*' || ch == '-') {
                stop++;   // '-' 视为翻译终止的占位，与 '*' 同等对待
            } else if (counts.containsKey(ch)) {
                counts.merge(ch, 1L, Long::sum);
            } else if (!Character.isWhitespace(ch)) {
                other++;
            }
        }
        return new AminoAcidComposition(Map.copyOf(counts), stop, other);
    }

    /** 某残基的计数（非标准字符传 'X' 等会返回 0，请用 other()） */
    public long count(char residue) {
        return counts.getOrDefault(Character.toUpperCase(residue), 0L);
    }

    /** 残基总数 = 标准氨基酸 + 非标准字符（不含终止符） */
    public long totalResidues() {
        return counts.values().stream().mapToLong(Long::longValue).sum() + other;
    }

    /** 某残基的百分比（分母为残基总数，避免除零） */
    public double percent(char residue) {
        long total = totalResidues();
        return total == 0 ? 0.0 : count(residue) * 100.0 / total;
    }

    /**
     * 按计数降序排列的残基列表（计数相同按字母序，保证确定性）。
     * 供柱状图按丰度排序展示。
     */
    public List<Character> residuesByFrequency() {
        List<Character> residues = new ArrayList<>(counts.keySet());
        residues.sort(Comparator
                .comparingLong((Character r) -> counts.get(r)).reversed()
                .thenComparing(Comparator.naturalOrder()));
        return residues;
    }

    /** 出现过的（计数 > 0）残基种数，用于评估序列复杂度 */
    public long distinctResidues() {
        return counts.values().stream().filter(v -> v > 0).count();
    }

    /**
     * 生成人类可读报告：按标准字母序排列的 20 行表格 + 汇总行。
     */
    public String toReport() {
        StringBuilder sb = new StringBuilder();
        long total = totalResidues();
        for (char residue : STANDARD_RESIDUES.toCharArray()) {
            sb.append(String.format("%c : %5d (%6.2f%%)%n", residue, count(residue), percent(residue)));
        }
        sb.append(String.format("────────────────%n"
                        + "残基总数（不含终止符）: %d%n"
                        + "出现的残基种类        : %d / 20%n"
                        + "终止符 '*'            : %d%n"
                        + "非标准字符等          : %d",
                total, distinctResidues(), stop, other));
        return sb.toString();
    }
}
