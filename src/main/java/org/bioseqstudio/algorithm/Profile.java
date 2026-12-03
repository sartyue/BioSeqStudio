package org.bioseqstudio.algorithm;

import java.util.ArrayList;
import java.util.List;

/**
 * 比对剖面（alignment profile）：一组等长比对行构成的"超级序列"。
 *
 * <p>渐进式 MSA 的核心数据结构：每合并一次，就把两个剖面合成一个新的
 * 剖面。剖面里一<strong>列</strong>（column）是比对的计分单位——
 * 它代表若干条序列在该位点的残基集合（含空位），
 * 与单序列比对里"一个字符"的角色完全对应。</p>
 *
 * <p>为了高效计算 sum-of-pairs 得分，本类在构造时预统计每一列的
 * 残基计数（26 个字母桶 + 空位计数）。这样列-列打分只需对
 * 计数向量做乘加，复杂度 O(字母表) 而不是 O(行数²)——
 * 20 行 × 100 列的规模下这不是瓶颈，但写成计数形式更能说明
 * "剖面即列分布"的本质（论文可写这一笔）。</p>
 *
 * @author yuesart
 */
public final class Profile {

    /** 行名称（与 {@link org.bioseqstudio.model.BioSequence} 的序列名对应） */
    private final List<String> names;

    /** 比对行，全部等长，字符集含 '-'（空位） */
    private final List<String> rows;

    /** 每列的残基计数：counts[列][字母]（26 桶，只用到 A-Z 中的合法残基） */
    private final int[][] counts;

    /** 每列的空位数量 */
    private final int[] gapCounts;

    /**
     * 私有构造：调用方用 {@link #of(String, String)} 或
     * {@link #merge} 创建，保证 rows 等长与计数一致。
     */
    private Profile(List<String> names, List<String> rows) {
        this.names = names;
        this.rows = rows;
        int columns = columnCount();
        this.counts = new int[columns][26];
        this.gapCounts = new int[columns];

        for (String row : rows) {
            for (int c = 0; c < columns; c++) {
                char ch = row.charAt(c);
                if (ch == '-') {
                    gapCounts[c]++;
                } else {
                    counts[c][ch - 'A']++;
                }
            }
        }
    }

    /** 从一个原始（未比对）序列创建单行剖面 */
    public static Profile of(String name, String sequence) {
        return new Profile(List.of(name), List.of(sequence));
    }

    /** 平行合并两个剖面（行拼接，列由调用方保证已对齐等长） */
    public static Profile merge(List<String> namesA, List<String> rowsA,
                                List<String> namesB, List<String> rowsB) {
        List<String> names = new ArrayList<>(namesA);
        names.addAll(namesB);
        List<String> rows = new ArrayList<>(rowsA);
        rows.addAll(rowsB);
        return new Profile(names, rows);
    }

    /** 行数（剖面对应的序列条数） */
    public int rowCount() {
        return rows.size();
    }

    /** 列数（比对长度） */
    public int columnCount() {
        return rows.isEmpty() ? 0 : rows.get(0).length();
    }

    public List<String> names() {
        return List.copyOf(names);
    }

    public List<String> rows() {
        return List.copyOf(rows);
    }

    /** 第列的空位数 */
    public int gapCountAt(int column) {
        return gapCounts[column];
    }

    /** 第列的残基计数数组（26 桶，调用方只读） */
    public int[] countsAt(int column) {
        return counts[column];
    }

    /** 第列的比对字符数组（用于输出） */
    public String columnStringAt(int column) {
        StringBuilder sb = new StringBuilder(rowCount());
        for (String row : rows) {
            sb.append(row.charAt(column));
        }
        return sb.toString();
    }
}
