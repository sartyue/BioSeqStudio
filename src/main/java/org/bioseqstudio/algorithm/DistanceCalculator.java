package org.bioseqstudio.algorithm;

import java.util.ArrayList;
import java.util.List;

import org.bioseqstudio.model.BioSequence;

/**
 * 两两距离计算器：把 N 条序列变成 N×N 距离矩阵（建树的输入）。
 *
 * <p>距离定义——p-distance（未校正的比对差异比例）：
 * d(A,B) = 1 − 一致度 = 1 − matches / alignmentLength，
 * 其中一致度来自 Needleman-Wunsch 全局比对（复用
 * {@link PairwiseAligner}），对空位友好（插入缺失不算替换）。</p>
 *
 * <p>论文可讨论的改进方向：
 * <ul>
 *   <li>Jukes-Cantor 校正：d = -(3/4)·ln(1 - 4p/3)，修正同一位点
 *       多次替换的低估问题（p 接近 0.75 时发散）；</li>
 *   <li>对蛋白质用相似度（BLOSUM 换算）而非一致度；</li>
 *   <li>Kimura 2-parameter 模型区分转换/颠换。</li>
 * </ul>
 * 课程范围用 p-distance 足够，且结果可解释。</p>
 *
 * <p>复杂度：N 条序列要做 N(N−1)/2 次比对（每次 O(L²)），
 * 10 条 500bp 序列约 22.5M 矩阵单元，秒级完成。</p>
 *
 * @author yuesart
 */
public final class DistanceCalculator {

    /** 工具类：禁止实例化 */
    private DistanceCalculator() {
    }

    /**
     * 对序列列表做两两比对，返回距离矩阵。
     *
     * @param sequences 序列列表（至少 2 条，须同类型）
     * @param scheme    计分方案（DNA 与蛋白质应传入对应默认值）
     * @param progress  进度回调（可为 null）
     * @return N×N 对称距离矩阵，标签为序列名
     */
    public static DistanceMatrix fromAlignments(List<BioSequence> sequences,
                                                ScoringScheme scheme,
                                                ProgressCallback progress) {
        int n = sequences.size();
        if (n < 2) {
            throw new IllegalArgumentException("计算距离矩阵至少需要 2 条序列");
        }

        List<String> names = new ArrayList<>(n);
        for (BioSequence seq : sequences) {
            names.add(seq.getName());
        }
        DistanceMatrix matrix = new DistanceMatrix(names);

        int totalPairs = n * (n - 1) / 2;
        int donePairs = 0;

        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                // 复用全局比对：一致度 = 匹配列数 / 比对长度
                AlignmentResult result = PairwiseAligner.align(
                        sequences.get(i).getSequence(),
                        sequences.get(j).getSequence(),
                        scheme);

                double identity = result.matches() / (double) result.alignmentLength();
                matrix.set(i, j, 1.0 - identity);

                if (progress != null) {
                    progress.onProgress(++donePairs, totalPairs);
                }
            }
        }
        return matrix;
    }
}
