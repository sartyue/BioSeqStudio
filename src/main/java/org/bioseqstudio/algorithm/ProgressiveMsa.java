package org.bioseqstudio.algorithm;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.bioseqstudio.model.BioSequence;
import org.bioseqstudio.model.PhyloTree;

/**
 * 渐进式多序列比对（progressive MSA）——本项目默认的 {@link MsaStrategy} 实现。
 *
 * <p>算法三阶段（论文"算法设计"章节的主线）：
 * <ol>
 *   <li><strong>两两比对算距离</strong>：复用 {@link DistanceCalculator}
 *       （NW 比对 → p-distance 矩阵）；</li>
 *   <li><strong>UPGMA 建引导树</strong>：复用 {@link UpgmaTreeBuilder}，
 *       得到"谁跟谁先合并"的顺序——这一步决定了最终比对的优劣，
 *       也是渐进式方法最大的启发式来源；</li>
 *   <li><strong>沿树自底向上合并剖面</strong>：每个叶子是单序列剖面，
 *       内部节点调用 {@link ProfileAligner} 做剖面-剖面比对，
 *       空位一旦引入就固定下来（"once a gap, always a gap"）。</li>
 * </ol></p>
 *
 * <p>复杂度：两两比对 O(n²L²)，剖面合并累计 O(nL²) 量级
 * （列数随合并增长，实际为 O(n²L²) 最坏）；相对精确的
 * sum-of-pairs 最优比对（NP-hard，O(Lⁿ)）是天壤之别。</p>
 *
 * <p>结果行顺序：始终与输入序列顺序一致（内部合并顺序会打乱行序，
 * 最后按标签重排），这样界面展示与资源树顺序对得上。</p>
 *
 * @author yuesart
 */
public final class ProgressiveMsa implements MsaStrategy {

    /** 计分方案（按序列类型自动选择，允许注入做对比实验） */
    private final ScoringScheme scheme;

    /** 便捷构造：全部 DNA → DNA_DEFAULT，否则 PROTEIN_DEFAULT */
    public ProgressiveMsa() {
        this(null);
    }

    /** 完整构造：scheme 为 null 时按序列类型自动判断（见 align） */
    public ProgressiveMsa(ScoringScheme scheme) {
        this.scheme = scheme;
    }

    @Override
    public String name() {
        return "渐进式比对（UPGMA 引导树 + 剖面 sum-of-pairs）";
    }

    @Override
    public MsaResult align(List<BioSequence> sequences, ProgressCallback progress) {
        int n = sequences.size();
        if (n < 2) {
            throw new IllegalArgumentException("多序列比对至少需要 2 条序列");
        }
        ScoringScheme activeScheme = scheme != null ? scheme
                : sequences.stream().allMatch(BioSequence::isDna)
                        ? ScoringScheme.DNA_DEFAULT
                        : ScoringScheme.PROTEIN_DEFAULT;

        // 标签：序列名可能重复（同一个文件里两条同名序列），补后缀保证唯一
        List<String> labels = uniqueLabels(sequences);

        // 进度刻度：两两比对 n(n-1)/2 步 + 剖面合并 (n-1) 步
        int pairSteps = n * (n - 1) / 2;
        int totalSteps = pairSteps + (n - 1);

        // ---- 阶段 1：距离矩阵 ----
        DistanceMatrix matrix = DistanceCalculator.fromAlignments(
                sequences, activeScheme,
                (done, total) -> report(progress, done, totalSteps));

        // ---- 阶段 2：UPGMA 引导树 ----
        PhyloTree guideTree = UpgmaTreeBuilder.build(matrix);

        // ---- 阶段 3：沿树合并剖面 ----
        Map<String, Profile> leafProfiles = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) {
            leafProfiles.put(labels.get(i),
                    Profile.of(labels.get(i), sequences.get(i).getSequence()));
        }
        int[] mergesDone = {0};
        Profile root = mergeAlongTree(guideTree, leafProfiles, activeScheme,
                () -> report(progress, pairSteps + (++mergesDone[0]), totalSteps));

        // ---- 结果装配：按输入顺序重排行，计算 SP 得分 ----
        Map<String, String> rowByLabel = new HashMap<>();
        List<String> profileNames = root.names();
        List<String> profileRows = root.rows();
        for (int i = 0; i < profileNames.size(); i++) {
            rowByLabel.put(profileNames.get(i), profileRows.get(i));
        }
        List<String> orderedRows = new ArrayList<>(n);
        for (String label : labels) {
            orderedRows.add(rowByLabel.get(label));
        }

        return new MsaResult(name(), labels, orderedRows,
                ProfileAligner.sumOfPairs(root, activeScheme), guideTree.toNewick());
    }

    /**
     * 递归合并：叶子 → 单序列剖面；内部节点 → 两个子剖面做剖面-剖面比对。
     * （UPGMA 树恒为二叉树，这里的多子兜底是为了接口健壮性。）
     */
    private Profile mergeAlongTree(PhyloTree node, Map<String, Profile> leafProfiles,
                                   ScoringScheme scheme, Runnable onMerge) {
        if (node.isLeaf()) {
            return leafProfiles.get(node.getName());
        }
        Profile merged = mergeAlongTree(node.getChildren().get(0), leafProfiles, scheme, onMerge);
        for (int i = 1; i < node.getChildren().size(); i++) {
            Profile right = mergeAlongTree(node.getChildren().get(i), leafProfiles, scheme, onMerge);
            merged = ProfileAligner.align(merged, right, scheme);
            onMerge.run();
        }
        return merged;
    }

    /** 生成唯一标签：重名序列追加 #2、#3...（保证引导树叶子与剖面一一对应） */
    private List<String> uniqueLabels(List<BioSequence> sequences) {
        Map<String, Integer> seen = new HashMap<>();
        List<String> labels = new ArrayList<>(sequences.size());
        for (BioSequence seq : sequences) {
            String base = seq.getName();
            int count = seen.merge(base, 1, Integer::sum);
            labels.add(count == 1 ? base : base + "#" + count);
        }
        return labels;
    }

    /** 进度上报（progress 可为 null；已完成的步数不会超过总步数） */
    private void report(ProgressCallback progress, int done, int total) {
        if (progress != null) {
            progress.onProgress(Math.min(done, total), total);
        }
    }
}
