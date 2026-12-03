package org.bioseqstudio.algorithm;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 氨基酸组成统计单元测试（算法层纯 Java，无需 JavaFX）。
 *
 * @author yuesart
 */
class AminoAcidCompositionTest {

    /** 基本计数：20 种残基各计一次 + 百分比分母不含终止符 */
    @Test
    @DisplayName("标准残基计数与百分比（分母不含终止符）")
    void basicCounting() {
        // 3 个 M、2 个 A、1 个 G，外加 2 个终止符
        AminoAcidComposition comp = AminoAcidComposition.of("MMMAAG**");

        assertEquals(3, comp.count('M'));
        assertEquals(2, comp.count('A'));
        assertEquals(1, comp.count('G'));
        assertEquals(0, comp.count('W'));
        assertEquals(2, comp.stop(), "两个终止符应单独统计");
        assertEquals(6, comp.totalResidues(), "残基总数不含终止符");
        assertEquals(3, comp.distinctResidues());

        // 百分比：M 占 3/6 = 50%
        assertEquals(50.0, comp.percent('M'), 1e-9);
        assertEquals(0.0, comp.percent('W'), 1e-9);
    }

    /** 大小写不敏感 + 非标准字符计入 other */
    @Test
    @DisplayName("小写输入与非标准字符处理")
    void lowercaseAndNonStandard() {
        AminoAcidComposition comp = AminoAcidComposition.of("magX");

        assertEquals(1, comp.count('M'));
        assertEquals(1, comp.count('A'));
        assertEquals(1, comp.count('G'));
        assertEquals(1, comp.other(), "X 应计入非标准字符");
        assertEquals(4, comp.totalResidues(), "非标准字符计入残基总数");
        assertEquals(3, comp.distinctResidues(), "非标准字符不算入 20 种标准残基");
    }

    /** 按丰度排序：数量降序，数量相同按字母序（保证确定性） */
    @Test
    @DisplayName("residuesByFrequency → 降序 + 同数量按字母序")
    void frequencyOrder() {
        AminoAcidComposition comp = AminoAcidComposition.of("AACCGW");

        List<Character> order = comp.residuesByFrequency();
        // 前两位应为计数 2 的 A、C（字母序），其余计数 1 的按字母序排在后面
        assertEquals('A', order.get(0));
        assertEquals('C', order.get(1));
        assertEquals('G', order.get(2), "计数相同时按字母序：G < W");
        assertEquals('W', order.get(3));
        assertEquals(20, order.size(), "应始终返回 20 种残基（含计数为 0 的）");
    }

    /** 报告输出：含 20 行表格与汇总行 */
    @Test
    @DisplayName("toReport → 含 20 种残基与汇总信息")
    void reportContent() {
        String report = AminoAcidComposition.of("MAGWST").toReport();

        assertTrue(report.contains("A :"), "应含各残基行");
        assertTrue(report.contains("残基总数"));
        assertTrue(report.contains("出现的残基种类"));
    }

    /** 非法输入防御 */
    @Test
    @DisplayName("空序列 → 抛 IllegalArgumentException")
    void rejectBlank() {
        assertThrows(IllegalArgumentException.class, () -> AminoAcidComposition.of("  "));
    }
}
