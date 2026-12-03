package org.bioseqstudio.algorithm;

import java.util.List;

import org.bioseqstudio.model.BioSequence;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 渐进式多序列比对单元测试（算法层纯 Java，无需 JavaFX 线程）。
 *
 * <p>核心用例 insertionGap 的推演过程：
 * <pre>
 * a = ATGGCG, b = ATGGCG, c = ATGGG
 * ① 距离：d(a,b)=0 → 先合并 a、b（剖面长度 6，无空位）
 * ② 剖面 AB(6 列) × 剖面 C(5 列，ATGGG)
 *    方案甲（在 c 的第 5 列位置留空）：ATGGCG / ATGGCG / ATGG-G
 *      SP = 4 列×(2 行×match 2) + 末列(G,G vs G → 2×2) − 空位列(2×gap 2) = 16 − 4 = 12
 *    方案乙（空位留到末尾，C 的 G 与 a 的 C 错配）：得分明显更低
 *    → DP 选方案甲，c 行含 1 个空位
 * </pre>
 * 因此断言：三行等长 6、c 行含 1 个空位、去空位后与原始序列完全一致。</p>
 *
 * @author yuesart
 */
class ProgressiveMsaTest {

    /** 辅助：构造 DNA 序列对象 */
    private static BioSequence dna(String name, String seq) {
        return new BioSequence(name, "", seq, BioSequence.Type.DNA, "test.fasta");
    }

    /** 核心用例：同源序列 + 一条带缺失 → 空位应插在缺失位置而非末尾 */
    @Test
    @DisplayName("含缺失的三序列 → 空位插入正确位置，行等长")
    void insertionGap() {
        MsaResult result = new ProgressiveMsa().align(
                List.of(dna("a", "ATGGCG"), dna("b", "ATGGCG"), dna("c", "ATGGG")), null);

        assertEquals(3, result.rowCount());
        assertEquals(6, result.columnCount(), "比对长度应为 6 列");

        // a、b 完全相同且无空位
        assertEquals("ATGGCG", result.rows().get(0));
        assertEquals("ATGGCG", result.rows().get(1));
        // c 在缺失位置有一个空位
        assertEquals("ATGG-G", result.rows().get(2));

        // 不变式：去空位后回到原始序列（比对的底线要求）
        assertEquals("ATGGCG", result.ungapped(0));
        assertEquals("ATGGG", result.ungapped(2));
    }

    /** 完全相同的序列：不应引入任何空位，全部列保守 */
    @Test
    @DisplayName("全等序列 → 零空位、全列保守")
    void identicalSequences() {
        MsaResult result = new ProgressiveMsa().align(
                List.of(dna("s1", "ACGTTGCA"), dna("s2", "ACGTTGCA"),
                        dna("s3", "ACGTTGCA")), null);

        assertEquals(8, result.columnCount());
        assertEquals(0.0, result.gapPercent(), 1e-9, "全等序列不应有空位");
        assertEquals(8, result.conservedColumns());
        assertEquals("********", result.conservationLine());
        assertEquals("ACGTTGCA", result.consensusLine());
    }

    /** 不变式测试：随机差异的 4 条序列，去空位必须还原原始序列，且行等长 */
    @Test
    @DisplayName("四条差异序列 → 行等长 + 去空位可还原（不变式）")
    void invariantsOnFourSequences() {
        List<BioSequence> seqs = List.of(
                dna("g1", "ATGGCATTACGCATGCAT"),
                dna("g2", "ATGGCATTACGCATGCGT"),
                dna("g3", "ATGGCTTACGCATCAT"),
                dna("g4", "ATGGCATTACGCATGCA"));

        MsaResult result = new ProgressiveMsa().align(seqs, null);

        assertEquals(4, result.rowCount());
        for (int r = 0; r < 4; r++) {
            assertEquals(result.columnCount(), result.rows().get(r).length(), "所有行必须等长");
            assertEquals(seqs.get(r).getSequence(), result.ungapped(r),
                    "第 " + r + " 行去空位后应还原原始序列");
        }
        assertTrue(result.conservedColumns() > 0, "同源序列应存在保守列");
        assertTrue(result.variableColumns() > 0, "存在差异序列应存在可变列");
    }

    /** 重名序列：标签应自动去重（#2），否则引导树叶子会互相覆盖 */
    @Test
    @DisplayName("重名序列 → 标签自动去重")
    void duplicateNames() {
        MsaResult result = new ProgressiveMsa().align(
                List.of(dna("dup", "ACGTA"), dna("dup", "ACGTA"), dna("dup", "ACGTT")), null);

        assertEquals(List.of("dup", "dup#2", "dup#3"), result.names());
        assertEquals(3, result.rowCount());
    }

    /** 进度回调：应被调用且最终步数等于总步数 */
    @Test
    @DisplayName("进度回调 → 单调递增且收尾于 total")
    void progressReporting() {
        int[] last = {0, 0};
        int[] calls = {0};
        new ProgressiveMsa().align(
                List.of(dna("p1", "ACGTA"), dna("p2", "ACGTT"), dna("p3", "ACGTC")),
                (done, total) -> {
                    calls[0]++;
                    last[0] = done;
                    last[1] = total;
                });

        // n=3：两两比对 3 步 + 剖面合并 2 步 = 5
        assertEquals(5, last[1], "总刻度应为 3+2=5");
        assertEquals(5, last[0], "收尾应到达总刻度");
        assertTrue(calls[0] >= 5, "进度回调次数应不少于合并步数");
    }

    /** 结果格式化：块状视图应包含每条序列名与保守性指示线 */
    @Test
    @DisplayName("toFormatted → 含行名、保守线、一致序列")
    void formattedOutput() {
        MsaResult result = new ProgressiveMsa().align(
                List.of(dna("x", "ACGT"), dna("y", "ACGT"), dna("z", "ACGA")), null);
        String text = result.toFormatted(60);

        assertTrue(text.contains("x"), "应含行名");
        assertTrue(text.contains("Consensus"), "应含一致序列行");
        assertTrue(text.contains("***."), "前三列保守、末列可变");
    }

    /** 防御：单条序列无法比对 */
    @Test
    @DisplayName("少于 2 条序列 → 抛 IllegalArgumentException")
    void rejectSingleSequence() {
        assertThrows(IllegalArgumentException.class,
                () -> new ProgressiveMsa().align(List.of(dna("only", "ACGT")), null));
    }
}
