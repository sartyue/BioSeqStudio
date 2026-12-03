package org.bioseqstudio.algorithm;

import java.util.List;

import org.bioseqstudio.model.BioSequence;
import org.bioseqstudio.model.PhyloTree;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * UPGMA 建树单元测试（算法层纯 Java，无需 JavaFX 线程）。
 *
 * <p>核心用例 classicFourTaxa 的整棵树我手工推演过：
 * <pre>
 * 初始距离：  A-B=4  A-C=8  A-D=8  B-C=8  B-D=8  C-D=2
 *
 * 第 1 轮：min = C-D(2) → 合并 (C,D)，高度 1，枝长 C=1、D=1
 *          d(A,CD)=(8+8)/2=8   d(B,CD)=(8+8)/2=8
 * 第 2 轮：min = A-B(4) → 合并 (A,B)，高度 2，枝长 A=2、B=2
 *          d(AB,CD)=(8+8)/2=8
 * 第 3 轮：合并 (CD,AB) → 根高度 4，CD 枝长 3、AB 枝长 2
 * </pre>
 * 得到的 Newick 应为
 * {@code ((C:1.00000,D:1.00000):3.00000,(A:2.00000,B:2.00000):2.00000);}
 * （根节点按 Newick 惯例省略枝长）</p>
 *
 * @author yuesart
 */
class UpgmaTreeBuilderTest {

    /** 教科书经典 4 分类单元数据：验证聚类顺序、枝长、Newick 输出全链路 */
    @Test
    @DisplayName("经典四分类数据 → 拓扑/枝长/Newick 全断言")
    void classicFourTaxa() {
        DistanceMatrix m = new DistanceMatrix(List.of("A", "B", "C", "D"));
        m.set(0, 1, 4);
        m.set(0, 2, 8);
        m.set(0, 3, 8);
        m.set(1, 2, 8);
        m.set(1, 3, 8);
        m.set(2, 3, 2);

        PhyloTree tree = UpgmaTreeBuilder.build(m);

        // Newick 全串断言（锁定平局优先级下的确定性输出）
        assertEquals("((C:1.00000,D:1.00000):3.00000,(A:2.00000,B:2.00000):2.00000);",
                tree.toNewick());
        assertEquals(4, tree.leafCount());
        assertEquals(4.0, tree.getHeight(), 1e-9, "根高度应为 8/2");
    }

    /** 两分类最小输入：树退化为根 + 两叶，枝长各为距离的一半 */
    @Test
    @DisplayName("两条序列 → 根 + 两叶，枝长 = 距离/2")
    void twoTaxa() {
        DistanceMatrix m = new DistanceMatrix(List.of("x", "y"));
        m.set(0, 1, 0.3);

        PhyloTree tree = UpgmaTreeBuilder.build(m);
        assertEquals("(x:0.15000,y:0.15000);", tree.toNewick());
        assertEquals(0.15, tree.getHeight(), 1e-9);
    }

    /** 全等序列（距离 0）：所有枝长为 0，Newick 仍应合法 */
    @Test
    @DisplayName("全等序列 → 零枝长树")
    void zeroDistances() {
        DistanceMatrix m = new DistanceMatrix(List.of("p", "q", "r"));
        m.set(0, 1, 0);
        m.set(0, 2, 0);
        m.set(1, 2, 0);

        PhyloTree tree = UpgmaTreeBuilder.build(m);
        assertEquals(3, tree.leafCount());
        assertEquals(0.0, tree.getHeight(), 1e-9);
        assertTrue(tree.toNewick().startsWith("("), "至少应有一层内部节点");
    }

    /** 加权平均正确性：合并大簇后与小簇的距离应按簇大小加权（UPGMA ≠ WPGMA 的分水岭） */
    @Test
    @DisplayName("簇大小加权平均 → UPGMA 的 Unweighted 语义")
    void weightedAverageUpdate() {
        // 手工推演（三步）：
        //   ① min = A-B(2) → (A,B) 高度 1，枝长 A=1、B=1（大小 2 的簇）
        //      d(AB,C) = (9+3)/2 = 6    d(AB,D) = (5+2)/2 = 3.5
        //   ② min = AB-D(3.5) → (D,AB) 高度 1.75，枝长 D=1.75、AB=0.75（大小 3 的簇）
        //      d(ABD,C) = (2×6 + 1×4)/3 = 16/3   ← 本用例的核心：按簇大小加权！
        //                 （WPGMA 会算成 (6+4)/2 = 5，结果不同）
        //   ③ 根高度 = (16/3)/2 = 8/3，枝长 C = 8/3、ABD = 8/3 - 1.75 = 11/12
        DistanceMatrix m = new DistanceMatrix(List.of("A", "B", "C", "D"));
        m.set(0, 1, 2);
        m.set(0, 2, 9);
        m.set(0, 3, 5);
        m.set(1, 2, 3);
        m.set(1, 3, 2);
        m.set(2, 3, 4);

        PhyloTree tree = UpgmaTreeBuilder.build(m);

        // 根高度 = 8/3（若实现误用 WPGMA，会得到 2.5）
        assertEquals(8.0 / 3.0, tree.getHeight(), 1e-9, "簇大小加权平均后的根高度");
        // 全 Newick 断言（含合并顺序与全部枝长）
        assertEquals("(C:2.66667,(D:1.75000,(A:1.00000,B:1.00000):0.75000):0.91667);",
                tree.toNewick());
    }

    /** 距离计算器：identical 序列距离 0，单差异序列距离 = 1/长度 */
    @Test
    @DisplayName("p-distance 计算：相同=0，单点差异=1/L")
    void distanceFromAlignments() {
        BioSequence a = new BioSequence("a", "", "ACGTACGTAC", BioSequence.Type.DNA, "t.fasta");
        BioSequence b = new BioSequence("b", "", "ACGTACGTAC", BioSequence.Type.DNA, "t.fasta");
        BioSequence c = new BioSequence("c", "", "ACGTACGTAA", BioSequence.Type.DNA, "t.fasta");

        DistanceMatrix m = DistanceCalculator.fromAlignments(
                List.of(a, b, c), ScoringScheme.DNA_DEFAULT, null);

        assertEquals(0.0, m.get(0, 1), 1e-9, "相同序列距离为 0");
        assertEquals(0.1, m.get(0, 2), 1e-9, "10bp 差 1 位 → p = 0.1");
    }

    /** 防御：少于 2 条序列直接拒绝 */
    @Test
    @DisplayName("少于 2 条序列 → 抛 IllegalArgumentException")
    void rejectTooFew() {
        DistanceMatrix m = new DistanceMatrix(List.of("only"));
        assertThrows(IllegalArgumentException.class, () -> UpgmaTreeBuilder.build(m));
    }
}
