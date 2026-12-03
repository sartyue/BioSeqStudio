package org.bioseqstudio.algorithm;

/**
 * Needleman-Wunsch 全局双序列比对（经典 DP 实现，含回溯）。
 *
 * <p>算法说明（论文"算法设计"章节可直接引用）：
 * 状态定义 f[i][j] = "s 的前 i 个字符与 t 的前 j 个字符的最优比对得分"，
 * 转移方程：f[i][j] = max( f[i-1][j-1] + score(s[i], t[j]),   // 对角：配对
 *                         f[i-1][j]   + gap,                   // 上方：s[i] 对空位
 *                         f[i][j-1]   + gap )                  // 左方：空位对 t[j]
 * 边界：f[i][0] = i × gap，f[0][j] = j × gap。
 * 时间复杂度 O(nm)；空间 O(nm)（保留整张回溯指针矩阵；
 * 课程规模序列可接受，论文可讨论 Hirschberg 线性空间优化）。</p>
 *
 * <p>回溯方向编码：ptr[i][j] ∈ {DIAG, UP, LEFT}，
 * 从 f[n][m] 回到 f[0][0]，每次出栈一个字符，最后整体反转。</p>
 *
 * @author yuesart
 */
public final class PairwiseAligner {

    /** 回溯方向常量：对角线（配对） */
    private static final byte DIAG = 1;
    /** 回溯方向常量：向上（s 字符对空位） */
    private static final byte UP = 2;
    /** 回溯方向常量：向左（空位对 t 字符） */
    private static final byte LEFT = 3;

    /** 全矩阵单元数上限：超过则拒绝执行（约 400 万单元 ≈ 20MB 内存的 int 矩阵） */
    private static final long MAX_CELLS = 4_000_000L;

    /** 工具类：禁止实例化 */
    private PairwiseAligner() {
    }

    /** 便捷重载：不带进度回调 */
    public static AlignmentResult align(String seqA, String seqB, ScoringScheme scheme) {
        return align(seqA, seqB, scheme, null);
    }

    /**
     * 执行全局比对。
     *
     * @param seqA    序列 A（大小写均可）
     * @param seqB    序列 B（大小写均可）
     * @param scheme  计分方案
     * @param progress 进度回调（可为 null）
     * @return 最优全局比对结果
     * @throws IllegalArgumentException 序列为空，或矩阵规模超上限
     */
    public static AlignmentResult align(String seqA, String seqB,
                                         ScoringScheme scheme, ProgressCallback progress) {
        if (seqA == null || seqB == null || seqA.isBlank() || seqB.isBlank()) {
            throw new IllegalArgumentException("比对序列不能为空");
        }
        String s = seqA.toUpperCase().replaceAll("\\s", "");
        String t = seqB.toUpperCase().replaceAll("\\s", "");
        int n = s.length();
        int m = t.length();

        if ((long) n * m > MAX_CELLS) {
            throw new IllegalArgumentException(String.format(
                    "序列过长（%d × %d = %d 个矩阵单元，上限 %d）。" +
                    "全矩阵回溯实现适用于数千 bp 以内的序列，更长请等待线性空间版本。",
                    n, m, (long) n * m, MAX_CELLS));
        }

        final int match = scheme.match();
        final int mismatch = scheme.mismatch();
        final int gap = scheme.gap();

        // ---- 1. DP 主循环：填得分矩阵 f 与回溯指针矩阵 ptr ----
        int[][] f = new int[n + 1][m + 1];
        byte[][] ptr = new byte[n + 1][m + 1];

        f[0][0] = 0;
        for (int i = 1; i <= n; i++) {
            f[i][0] = i * gap;      // s 前 i 个字符全部对空位
            ptr[i][0] = UP;
        }
        for (int j = 1; j <= m; j++) {
            f[0][j] = j * gap;      // t 前 j 个字符全部对空位
            ptr[0][j] = LEFT;
        }

        for (int i = 1; i <= n; i++) {
            char ca = s.charAt(i - 1);
            for (int j = 1; j <= m; j++) {
                int diagonal = f[i - 1][j - 1]
                        + (ca == t.charAt(j - 1) ? match : mismatch);
                int up = f[i - 1][j] + gap;
                int left = f[i][j - 1] + gap;

                // 三者取最大；并列时优先级 对角 > 上 > 左（结果确定，便于测试）
                int best = diagonal;
                byte direction = DIAG;
                if (up > best) {
                    best = up;
                    direction = UP;
                }
                if (left > best) {
                    best = left;
                    direction = LEFT;
                }
                f[i][j] = best;
                ptr[i][j] = direction;
            }
            // 每填完一行汇报一次进度（回调为 null 时零开销）
            if (progress != null) {
                progress.onProgress(i, n);
            }
        }

        // ---- 2. 回溯：从 f[n][m] 回到 f[0][0]，逆序构建比对串 ----
        StringBuilder aBuilder = new StringBuilder();
        StringBuilder bBuilder = new StringBuilder();
        StringBuilder lineBuilder = new StringBuilder();
        int matches = 0;
        int gaps = 0;

        int i = n;
        int j = m;
        while (i > 0 || j > 0) {
            if (i > 0 && j > 0 && ptr[i][j] == DIAG) {
                // 对角步：s[i] 与 t[j] 配对
                char ca = s.charAt(i - 1);
                char cb = t.charAt(j - 1);
                aBuilder.append(ca);
                bBuilder.append(cb);
                if (ca == cb) {
                    lineBuilder.append('|');
                    matches++;
                } else {
                    lineBuilder.append(' ');
                }
                i--;
                j--;
            } else if (i > 0 && (j == 0 || ptr[i][j] == UP)) {
                // 向上步：s[i] 对空位
                aBuilder.append(s.charAt(i - 1));
                bBuilder.append('-');
                lineBuilder.append(' ');
                gaps++;
                i--;
            } else {
                // 向左步：空位对 t[j]
                aBuilder.append('-');
                bBuilder.append(t.charAt(j - 1));
                lineBuilder.append(' ');
                gaps++;
                j--;
            }
        }

        return new AlignmentResult(
                aBuilder.reverse().toString(),
                bBuilder.reverse().toString(),
                lineBuilder.reverse().toString(),
                f[n][m],
                matches,
                gaps);
    }
}
