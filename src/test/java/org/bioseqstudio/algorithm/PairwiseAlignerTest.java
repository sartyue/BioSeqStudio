package org.bioseqstudio.algorithm;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * PairwiseAligner 单元测试。
 *
 * <p>测试用例均手工推演过 DP 表（论文可附推导过程作为验证材料）：
 * 矩阵规模小到可以整表列出，是最可靠的金标准测试法。</p>
 */
class PairwiseAlignerTest {

    private static final ScoringScheme SCHEME = ScoringScheme.DNA_DEFAULT;

    /** 经典用例："ACGT" vs "AGT" → ACGT / A-GT，得分 4，一致度 75% */
    @Test
    void knownSmallAlignment() {
        AlignmentResult result = PairwiseAligner.align("ACGT", "AGT", SCHEME);

        assertEquals(4, result.score());
        assertEquals("ACGT", result.alignedA());
        assertEquals("A-GT", result.alignedB());
        assertEquals(3, result.matches());
        assertEquals(1, result.gaps());
        assertEquals(4, result.alignmentLength());
        assertEquals(75.0, result.identityPercent(), 1e-9);
    }

    /** 相同序列：得分 = 长度 × match，一致度 100%，无空位 */
    @Test
    void identicalSequencesAlignFully() {
        AlignmentResult result = PairwiseAligner.align("ACGTACGT", "ACGTACGT", SCHEME);

        assertEquals(16, result.score(), "8 列 × match(2)");
        assertEquals(0, result.gaps());
        assertEquals(8, result.matches(), "8 bp 全匹配");
        assertEquals(100.0, result.identityPercent(), 1e-9);
        assertEquals(8, result.matchLine().chars().filter(c -> c == '|').count(),
                "匹配指示线上应有 8 个 '|'");
        assertEquals(8, result.alignmentLength());
    }

    /** 大小写与空白应被归一化后比对 */
    @Test
    void inputIsNormalized() {
        AlignmentResult result = PairwiseAligner.align("ac gt", "ACGT", SCHEME);
        assertEquals(8, result.score());
        assertEquals(100.0, result.identityPercent(), 1e-9);
    }

    /** 空序列是非法输入 */
    @Test
    void emptySequenceIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> PairwiseAligner.align("ACGT", "", SCHEME));
        assertThrows(IllegalArgumentException.class,
                () -> PairwiseAligner.align(null, "ACGT", SCHEME));
    }
}
