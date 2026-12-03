package org.bioseqstudio.algorithm;

import java.util.ArrayList;
import java.util.List;

import org.bioseqstudio.model.PhyloTree;

/**
 * UPGMA（Unweighted Pair Group Method with Arithmetic Mean）层次聚类建树。
 *
 * <p>算法说明（论文"算法设计"章节可直接引用）：
 * <ol>
 *   <li>每个分类单元自成一个簇（叶子），聚类高度为 0；</li>
 *   <li>找当前距离最小的两簇 i、j，合并为新簇 k，
 *       新簇高度 = d(i,j) / 2；</li>
 *   <li>两子节点枝长 = 新簇高度 − 子节点原高度（保证超度量性
 *       ultrametric：根到每个叶子的总枝长相等）；</li>
 *   <li>用簇大小加权平均更新距离（这是 "Unweighted" 的真正含义——
 *       每个原始分类单元权重相同，而不是每个簇权重相同）：<br>
 *       d(k, m) = ( |Ci|·d(i,m) + |Cj|·d(j,m) ) / ( |Ci| + |Cj| )</li>
 *   <li>重复直到只剩一个簇，即树的根。</li>
 * </ol>
 * 时间复杂度 O(n³)（n 为序列数，n≤100 完全无压力）。</p>
 *
 * <p>与邻居连接法（Neighbor-Joining）的区别建议写进论文：
 * UPGMA 假设分子钟（所有谱系进化速率相同），输出超度量树；
 * NJ 不需要该假设，适合真实数据。课程项目选 UPGMA 是因为
 * 算法简单可解释、结果直观；NJ 可作为后续扩展。</p>
 *
 * <p>平局处理：取扫描到的第一对最小距离簇，保证输出确定性
 * （单元测试依赖这一点）。</p>
 *
 * @author yuesart
 */
public final class UpgmaTreeBuilder {

    /** 工具类：禁止实例化 */
    private UpgmaTreeBuilder() {
    }

    /**
     * 执行 UPGMA 聚类，返回带枝长与高度的树根。
     *
     * @param matrix 对称距离矩阵（至少 2 个分类单元）
     * @return 进化树的根节点（branchLength 为 0）
     * @throws IllegalArgumentException 矩阵少于 2 个分类单元
     */
    public static PhyloTree build(DistanceMatrix matrix) {
        int n = matrix.size();
        if (n < 2) {
            throw new IllegalArgumentException("构建进化树至少需要 2 条序列");
        }

        // ---- 工作状态：三个平行列表按同一套下标对齐 ----
        List<PhyloTree> clusters = new ArrayList<>();  // 当前活跃簇（初始为叶子）
        List<Integer> sizes = new ArrayList<>();       // 每个簇包含的原始分类单元数
        double[][] d = new double[n][n];               // 工作距离矩阵（会逐步收缩）

        for (int i = 0; i < n; i++) {
            clusters.add(PhyloTree.leaf(matrix.label(i)));
            sizes.add(1);
            for (int j = 0; j < n; j++) {
                d[i][j] = matrix.get(i, j);
            }
        }

        // ---- 主循环：每次合并两簇，簇数减一，直到剩根 ----
        while (clusters.size() > 1) {
            int k = clusters.size();

            // 1. 扫描最小距离对（平局取先到者，保证确定性）
            int bi = 0, bj = 1;
            double best = Double.MAX_VALUE;
            for (int i = 0; i < k; i++) {
                for (int j = i + 1; j < k; j++) {
                    if (d[i][j] < best) {
                        best = d[i][j];
                        bi = i;
                        bj = j;
                    }
                }
            }

            // 2. 创建合并节点：高度 = d(bi,bj)/2，子枝长 = 高度差
            PhyloTree merged = PhyloTree.internal();
            double height = best / 2.0;
            merged.setHeight(height);

            PhyloTree left = clusters.get(bi);
            PhyloTree right = clusters.get(bj);
            left.setBranchLength(height - left.getHeight());
            right.setBranchLength(height - right.getHeight());
            merged.addChild(left);
            merged.addChild(right);

            int mergedSize = sizes.get(bi) + sizes.get(bj);

            // 3. 收缩三个平行列表（跳过 bi、bj，末尾追加新簇）
            List<PhyloTree> newClusters = new ArrayList<>();
            List<Integer> newSizes = new ArrayList<>();
            for (int i = 0; i < k; i++) {
                if (i != bi && i != bj) {
                    newClusters.add(clusters.get(i));
                    newSizes.add(sizes.get(i));
                }
            }
            newClusters.add(merged);
            newSizes.add(mergedSize);

            // 4. 重建收缩后的距离矩阵（m×m，最后一行/列是新簇）
            int m = newClusters.size();
            double[][] nd = new double[m][m];

            // 旧→新下标映射：保留的旧簇按原顺序压缩到 0..m-2
            int[] oldOfNew = new int[m];        // 新下标 → 旧下标（最后一项是新簇，记 -1）
            int cursor = 0;
            for (int i = 0; i < k; i++) {
                if (i != bi && i != bj) {
                    oldOfNew[cursor++] = i;
                }
            }
            oldOfNew[m - 1] = -1;

            // 旧簇 × 旧簇：照抄
            for (int i = 0; i < m - 1; i++) {
                for (int j = i + 1; j < m - 1; j++) {
                    nd[i][j] = nd[j][i] = d[oldOfNew[i]][oldOfNew[j]];
                }
            }
            // 旧簇 × 新簇：UPGMA 加权平均公式
            for (int i = 0; i < m - 1; i++) {
                int old = oldOfNew[i];
                double weighted = (sizes.get(bi) * d[bi][old] + sizes.get(bj) * d[bj][old])
                        / (double) mergedSize;
                nd[i][m - 1] = nd[m - 1][i] = weighted;
            }

            clusters = newClusters;
            sizes = newSizes;
            d = nd;
        }

        PhyloTree root = clusters.get(0);
        root.setBranchLength(0); // 根没有父节点
        return root;
    }
}
