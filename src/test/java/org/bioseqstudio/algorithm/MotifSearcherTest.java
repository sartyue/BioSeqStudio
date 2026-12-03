package org.bioseqstudio.algorithm;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Motif 查找器单元测试：精确匹配 / 忽略大小写 / IUPAC 简并码 /
 * 重叠命中 / 边界与非法输入。
 *
 * @author yuesart
 */
class MotifSearcherTest {

    @Test
    @DisplayName("精确匹配：TATA 在 TATATATA 中命中 3 处（位置 0/2/4，重叠计入）")
    void exactMatch() {
        List<int[]> hits = MotifSearcher.find("TATATATA", "TATA");
        assertEquals(3, hits.size());
        assertHit(hits.get(0), 0, 4);
        assertHit(hits.get(1), 2, 6);
        assertHit(hits.get(2), 4, 8);
    }

    @Test
    @DisplayName("重叠命中：AA 在 AAAA 中报 3 处（前进 1 位继续找）")
    void overlappingMatches() {
        List<int[]> hits = MotifSearcher.find("AAAA", "AA");
        assertEquals(3, hits.size());
        assertHit(hits.get(0), 0, 2);
        assertHit(hits.get(1), 1, 3);
        assertHit(hits.get(2), 2, 4);
    }

    @Test
    @DisplayName("忽略大小写：aTg 能命中序列里的 ATG")
    void caseInsensitive() {
        List<int[]> hits = MotifSearcher.find("aaATGggt", "aTg");
        assertEquals(1, hits.size());
        assertHit(hits.get(0), 2, 5);
    }

    @Test
    @DisplayName("IUPAC N 匹配任意碱基：ANT 在 AATTTC 中命中 2 处")
    void iupacNMatchesAny() {
        List<int[]> hits = MotifSearcher.find("AATTTC", "ANT");
        // i=0: A-A-T ✓；i=1: A-A-T ✓（N 吞掉 T）；i=2 起 A 对不上 T
        assertEquals(2, hits.size());
        assertHit(hits.get(0), 0, 3);
        assertHit(hits.get(1), 1, 4);
    }

    @Test
    @DisplayName("IUPAC R 只匹配嘌呤：ATCAG 中 A/G 命中、T/C 不命中")
    void iupacRPurineOnly() {
        List<int[]> hits = MotifSearcher.find("ATCAG", "R");
        assertEquals(3, hits.size());
        assertHit(hits.get(0), 0, 1); // A
        assertHit(hits.get(1), 3, 4); // A
        assertHit(hits.get(2), 4, 5); // G
    }

    @Test
    @DisplayName("经典 motif TATAWAA（W=A/T）在真实风格序列中命中")
    void tataBoxWithWeakBase() {
        // 位点：TATA[AT]AA —— TATAAAA（W=A）命中，TATACAA（W≠A/T）不命中
        String seq = "GGCTATAAAAGCCTATACAAGGC";
        List<int[]> hits = MotifSearcher.find(seq, "TATAWAA");
        assertEquals(1, hits.size());
        assertHit(hits.get(0), 3, 10);
    }

    @Test
    @DisplayName("无命中返回空列表")
    void noMatchReturnsEmpty() {
        assertTrue(MotifSearcher.find("ACGTACGT", "TTTT").isEmpty());
    }

    @Test
    @DisplayName("边界：空 motif / 空 sequence / motif 比序列长 → 空列表且不抛异常")
    void edgeInputsReturnEmpty() {
        assertTrue(MotifSearcher.find("ACGT", "").isEmpty());
        assertTrue(MotifSearcher.find("ACGT", null).isEmpty());
        assertTrue(MotifSearcher.find("", "ACG").isEmpty());
        assertTrue(MotifSearcher.find(null, "ACG").isEmpty());
        assertTrue(MotifSearcher.find("ACG", "ACGT").isEmpty());
    }

    /** 断言命中区间的 start/end */
    private void assertHit(int[] hit, int start, int end) {
        assertEquals(start, hit[0], "start 不符");
        assertEquals(end, hit[1], "end 不符");
    }
}
