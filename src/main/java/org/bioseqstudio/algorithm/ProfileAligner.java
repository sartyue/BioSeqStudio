package org.bioseqstudio.algorithm;

import java.util.ArrayList;
import java.util.List;

/**
 * 剖面-剖面比对（profile-profile alignment）：渐进式 MSA 的合并算子。
 *
 * <p>算法本质是 Needleman-Wunsch 的推广——把"字符 vs 字符"换成
 * "列 vs 列"，用 <strong>sum-of-pairs（SP）</strong> 计分：
 * 两列配对时，枚举一列中每条序列的残基与另一列中每条序列的残基，
 * 逐对打分求和。</p>
 *
 * <p>关键公式（论文"算法设计"章节可直接引用）：
 * 设列 X（来自剖面 A）的非空位残基计数为 x[t]，空位数 gx；
 * 列 Y（来自剖面 B）的计数为 y[t]，空位数 gy；字母表为 Σ，则
 * <pre>
 * SP(X,Y) = match · Σₜ x[t]·y[t]                                  // 相同残基对
 *         + mismatch · ( (Σx)(Σy) − Σₜ x[t]·y[t] )                // 不同残基对
 *         + gap · ( gx·Σy + gy·Σx )                               // 残基-空位对
 *         + 0 · gx·gy                                             // 空位-空位对不计分
 * </pre>
 * 列 X 与"全空位列"配对（即在 Y 中插入空位）时得分为
 * {@code gap · Σx}，同理对称。</p>
 *
 * <p>DP 转移（列数 n×m）：
 * <pre>
 * f[i][j] = max( f[i-1][j-1] + SP(A[i], B[j]),   // 对角：两列合并
 *                f[i-1][j]   + gapScore(B[j]),    // 上：A 列对空位
 *                f[i][j-1]   + gapScore(A[i]) )   // 左：空位对 B 列
 * </pre>
 * 与 {@link PairwiseAligner} 的差别只有计分函数，骨架与平局优先级
 * （对角 &gt; 上 &gt; 左）保持一致，保证结果确定性。</p>
 *
 * <p>"once a gap, always a gap"：合并后空位成为剖面中真实的一列，
 * 后续合并只能在其旁边插入新列，不能把它删掉——这是渐进式 MSA
 * 的固有近似（启发式），也是它比精确 DP 快得多的原因。
 * 论文"局限"一节必须提这一点。</p>
 *
 * @author yuesart
 */
public final class ProfileAligner {

    /** 回溯方向常量：对角（合并两列） */
    private static final byte DIAG = 1;
    /** 回溯方向常量：向上（A 的列对空位列） */
    private static final byte UP = 2;
    /** 回溯方向常量：向左（空位列对 B 的列） */
    private static final byte LEFT = 3;

    /** 矩阵单元数上限（与 PairwiseAligner 同量级，防桌面端 OOM） */
    private static final long MAX_CELLS = 4_000_000L;

    /** 工具类：禁止实例化 */
    private ProfileAligner() {
    }

    /**
     * 合并两个剖面，返回对齐后的新剖面。
     *
     * @param a      剖面 A
     * @param b      剖面 B
     * @param scheme 计分方案（match / mismatch / gap）
     * @return 合并后的剖面（行数 = A+B，列数 = 比对后长度）
     * @throws IllegalArgumentException 矩阵规模超过上限
     */
    public static Profile align(Profile a, Profile b, ScoringScheme scheme) {
        int n = a.columnCount();
        int m = b.columnCount();
        if ((long) n * m > MAX_CELLS) {
            throw new IllegalArgumentException(String.format(
                    "剖面过大（%d × %d = %d 个矩阵单元，上限 %d），"
                            + "渐进式比对只适合数百列以内的序列。",
                    n, m, (long) n * m, MAX_CELLS));
        }

        int[][] f = new int[n + 1][m + 1];
        byte[][] ptr = new byte[n + 1][m + 1];

        // 边界：一侧全空位
        for (int i = 1; i <= n; i++) {
            f[i][0] = f[i - 1][0] + gapScore(a, i - 1, scheme);
            ptr[i][0] = UP;
        }
        for (int j = 1; j <= m; j++) {
            f[0][j] = f[0][j - 1] + gapScore(b, j - 1, scheme);
            ptr[0][j] = LEFT;
        }

        // 主循环：逐格取三种转移的最大值（平局优先级 DIAG > UP > LEFT）
        for (int i = 1; i <= n; i++) {
            for (int j = 1; j <= m; j++) {
                int diag = f[i - 1][j - 1] + columnScore(a, i - 1, b, j - 1, scheme);
                int up = f[i - 1][j] + gapScore(b, j - 1, scheme);
                int left = f[i][j - 1] + gapScore(a, i - 1, scheme);

                if (diag >= up && diag >= left) {
                    f[i][j] = diag;
                    ptr[i][j] = DIAG;
                } else if (up >= left) {
                    f[i][j] = up;
                    ptr[i][j] = UP;
                } else {
                    f[i][j] = left;
                    ptr[i][j] = LEFT;
                }
            }
        }

        return traceback(a, b, ptr);
    }

    /* ==================== 结果评分 ==================== */

    /**
     * 计算整个剖面的 sum-of-pairs 总分（所有序列两两打分之和）。
     *
     * <p>用途：给最终 MSA 结果一个可比较的数值指标。换策略
     * （自研 vs MAFFT）时对比同一组序列的 SP 得分，就是论文里
     * 最直观的一组实验数据。列内统计同样用计数向量完成：
     * 同残基对 = Σ C(x[t], 2)，残基对总数 = C(非空位数, 2)。</p>
     */
    public static int sumOfPairs(Profile profile, ScoringScheme scheme) {
        int score = 0;
        for (int c = 0; c < profile.columnCount(); c++) {
            int[] x = profile.countsAt(c);
            int gaps = profile.gapCountAt(c);
            int residues = profile.rowCount() - gaps;

            int identical = 0;
            for (int t = 0; t < 26; t++) {
                identical += x[t] * (x[t] - 1) / 2;
            }
            int residuePairs = residues * (residues - 1) / 2;
            int different = residuePairs - identical;

            score += scheme.match() * identical
                    + scheme.mismatch() * different
                    + scheme.gap() * (gaps * residues);
        }
        return score;
    }

    /* ==================== 计分 ==================== */
    /**
     * 列-列 sum-of-pairs 得分（公式见类注释）。
     *
     * <p>实现要点：把"枚举所有序列对"等价换算成"对残基计数向量做乘加"——
     * 残基-残基对总数 = 非空位残基数之积，其中同字母对 = Σ x[t]·y[t]。</p>
     */
    private static int columnScore(Profile a, int colA, Profile b, int colB,
                                   ScoringScheme scheme) {
        int[] x = a.countsAt(colA);
        int[] y = b.countsAt(colB);
        int gx = a.gapCountAt(colA);
        int gy = b.gapCountAt(colB);

        int residuesX = a.rowCount() - gx;   // Σx
        int residuesY = b.rowCount() - gy;   // Σy

        int identical = 0;
        for (int t = 0; t < 26; t++) {
            identical += x[t] * y[t];
        }
        int different = residuesX * residuesY - identical;

        return scheme.match() * identical
                + scheme.mismatch() * different
                + scheme.gap() * (gx * residuesY + gy * residuesX);
    }

    /** 某列整体对空位列的得分：每个非空位残基罚一次 gap */
    private static int gapScore(Profile p, int column, ScoringScheme scheme) {
        int residues = p.rowCount() - p.gapCountAt(column);
        return scheme.gap() * residues;
    }

    /* ==================== 回溯与行装配 ==================== */

    /**
     * 从 f[n][m] 回溯到 f[0][0]，反向收集每一列的操作，
     * 再整体反转并按操作拼接两个剖面的行。
     */
    private static Profile traceback(Profile a, Profile b, byte[][] ptr) {
        int i = a.columnCount();
        int j = b.columnCount();
        List<Byte> ops = new ArrayList<>();   // 逆序收集

        while (i > 0 || j > 0) {
            byte op = (i > 0 && j > 0) ? ptr[i][j] : (i > 0 ? UP : LEFT);
            ops.add(op);
            if (op == DIAG) {
                i--;
                j--;
            } else if (op == UP) {
                i--;
            } else {
                j--;
            }
        }
        java.util.Collections.reverse(ops);

        // 拼接：A 的每行 + B 的每行各维护一个 StringBuilder
        List<StringBuilder> rowsA = new ArrayList<>();
        for (int r = 0; r < a.rowCount(); r++) {
            rowsA.add(new StringBuilder());
        }
        List<StringBuilder> rowsB = new ArrayList<>();
        for (int r = 0; r < b.rowCount(); r++) {
            rowsB.add(new StringBuilder());
        }

        int ia = 0;
        int jb = 0;
        for (byte op : ops) {
            if (op == DIAG) {
                String colA = a.columnStringAt(ia);
                String colB = b.columnStringAt(jb);
                for (int r = 0; r < rowsA.size(); r++) {
                    rowsA.get(r).append(colA.charAt(r));
                }
                for (int r = 0; r < rowsB.size(); r++) {
                    rowsB.get(r).append(colB.charAt(r));
                }
                ia++;
                jb++;
            } else if (op == UP) {
                // A 的列保留，B 侧补一整列空位
                String colA = a.columnStringAt(ia);
                for (int r = 0; r < rowsA.size(); r++) {
                    rowsA.get(r).append(colA.charAt(r));
                }
                for (StringBuilder sb : rowsB) {
                    sb.append('-');
                }
                ia++;
            } else {
                // B 的列保留，A 侧补一整列空位
                for (StringBuilder sb : rowsA) {
                    sb.append('-');
                }
                String colB = b.columnStringAt(jb);
                for (int r = 0; r < rowsB.size(); r++) {
                    rowsB.get(r).append(colB.charAt(r));
                }
                jb++;
            }
        }

        List<String> mergedRows = new ArrayList<>(rowsA.size() + rowsB.size());
        for (StringBuilder sb : rowsA) {
            mergedRows.add(sb.toString());
        }
        for (StringBuilder sb : rowsB) {
            mergedRows.add(sb.toString());
        }
        return Profile.merge(a.names(), mergedRows.subList(0, a.rowCount()),
                b.names(), mergedRows.subList(a.rowCount(), mergedRows.size()));
    }
}
