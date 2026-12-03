package org.bioseqstudio.service;

import java.util.List;

import org.bioseqstudio.algorithm.DistanceCalculator;
import org.bioseqstudio.algorithm.DistanceMatrix;
import org.bioseqstudio.algorithm.ScoringScheme;
import org.bioseqstudio.algorithm.UpgmaTreeBuilder;
import org.bioseqstudio.model.BioSequence;
import org.bioseqstudio.model.PhyloTree;

import javafx.concurrent.Service;
import javafx.concurrent.Task;

/**
 * 进化树构建后台服务：N 条序列 → 距离矩阵 → UPGMA → 树根。
 *
 * <p>线程模型与 {@link AlignmentService} 一致：
 * N(N−1)/2 次两两比对 + O(n³) 聚类都是 CPU 密集操作，
 * 全部在后台线程执行；进度按"已完成比对对数"上报
 * （聚类阶段耗时占比极小，不单独报进度）。</p>
 *
 * <p>流程编排（论文"技术路线"小节可直接引用）：
 * <pre>
 * 序列集 --两两NW比对--> p-distance 矩阵 --UPGMA聚类--> 超度量树 --Newick序列化--> 展示
 * </pre></p>
 *
 * @author yuesart
 */
public class PhylogenyService extends Service<PhyloTree> {

    /** 参与建树的序列（调用前已校验同类型、去重） */
    private final List<BioSequence> sequences;

    /** 计分方案（按序列类型选择） */
    private final ScoringScheme scheme;

    /**
     * 便捷构造：全部 DNA → DNA_DEFAULT，否则（蛋白质）→ PROTEIN_DEFAULT。
     * 混合类型应由调用方提前拦截，这里取"非全 DNA 即蛋白质"的兜底策略。
     */
    public PhylogenyService(List<BioSequence> sequences) {
        this(sequences, sequences.stream().allMatch(BioSequence::isDna)
                ? ScoringScheme.DNA_DEFAULT
                : ScoringScheme.PROTEIN_DEFAULT);
    }

    /** 完整构造：允许注入自定义计分方案（对比实验用） */
    public PhylogenyService(List<BioSequence> sequences, ScoringScheme scheme) {
        this.sequences = List.copyOf(sequences);
        this.scheme = scheme;
    }

    @Override
    protected Task<PhyloTree> createTask() {
        return new Task<>() {
            @Override
            protected PhyloTree call() {
                // 阶段 1：两两比对 → 距离矩阵（进度按比对对数走动）
                updateMessage("计算两两距离矩阵...");
                DistanceMatrix matrix = DistanceCalculator.fromAlignments(
                        sequences, scheme,
                        (done, total) -> updateProgress(done, total));

                // 阶段 2：UPGMA 聚类建树
                updateMessage("UPGMA 聚类...");
                return UpgmaTreeBuilder.build(matrix);
            }
        };
    }
}
