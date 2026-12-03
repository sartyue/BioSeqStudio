package org.bioseqstudio.algorithm;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * GC 滑窗分布单元测试（算法层纯 Java，无需 JavaFX）。
 *
 * <p>重点验证两件事：
 * <ol>
 *   <li><strong>增量更新与朴素重算等价</strong>——滑动窗口的优化不能改变结果，
 *       用暴力重算做金标准逐窗口比对；</li>
 *   <li><strong>N 的处理</strong>——分母不含 N；整窗无有效碱基记为 NaN（而非 0%）。</li>
 * </ol></p>
 *
 * @author yuesart
 */
class GcWindowCalculatorTest {

    /** 朴素实现（金标准）：每个窗口直接数一遍 */
    private static double naiveGc(String sequence, int start, int window) {
        int gc = 0;
        int valid = 0;
        for (int i = start; i < start + window && i < sequence.length(); i++) {
            char ch = sequence.charAt(i);
            if (ch == 'G' || ch == 'C') {
                gc++;
                valid++;
            } else if (ch == 'A' || ch == 'T') {
                valid++;
            }
        }
        return valid == 0 ? Double.NaN : gc * 100.0 / valid;
    }

    /** 极简场景：全 GC 窗口 = 100%，全 AT 窗口 = 0% */
    @Test
    @DisplayName("不重叠窗口：GGGG/AAAA → 100% 与 0%")
    void nonOverlappingWindows() {
        GcWindowProfile profile = GcWindowCalculator.compute("GGGGAAAA", 4, 4);

        assertEquals(4, profile.windowSize());
        assertEquals(4, profile.step());
        assertEquals(2, profile.windowCount());
        assertEquals(100.0, profile.gcPercent()[0], 1e-9);
        assertEquals(0.0, profile.gcPercent()[1], 1e-9);
        assertEquals(50.0, profile.averageGc(), 1e-9);
    }

    /** 重叠窗口：步长 1，逐碱基滑动的结果应与朴素重算完全一致 */
    @Test
    @DisplayName("增量更新与朴素重算逐窗口等价")
    void incrementalEqualsNaive() {
        String sequence = "ATGGCATTACGCATGCATGGCTACGATCGTAGCATCGATCGTAGCTAGCATCGGGCAA";
        int window = 7;
        int step = 2;

        GcWindowProfile profile = GcWindowCalculator.compute(sequence, window, step);

        int expectedCount = (sequence.length() - window) / step + 1;
        assertEquals(expectedCount, profile.windowCount());
        for (int i = 0; i < profile.windowCount(); i++) {
            double expected = naiveGc(sequence, i * step, window);
            assertEquals(expected, profile.gcPercent()[i], 1e-9,
                    "第 " + i + " 个窗口（起点 " + i * step + "）结果应与朴素实现一致");
        }
        // 逐碱基滑动（step=1）也验证一遍
        GcWindowProfile dense = GcWindowCalculator.compute(sequence, window, 1);
        for (int i = 0; i < dense.windowCount(); i++) {
            assertEquals(naiveGc(sequence, i, window), dense.gcPercent()[i], 1e-9);
        }
    }

    /** N 的处理：不计入分母；整窗为 N → NaN */
    @Test
    @DisplayName("N 不计入分母，整窗 N → NaN")
    void nHandling() {
        // 窗口 4，步长 4：GGNN（有效 2 个 G → 100%）、NNNN（→ NaN）
        GcWindowProfile profile = GcWindowCalculator.compute("GGNNNNNN", 4, 4);

        assertEquals(100.0, profile.gcPercent()[0], 1e-9, "N 不进分母：GC/有效 = 2/2");
        assertTrue(Double.isNaN(profile.gcPercent()[1]), "整窗为 N 应记 NaN 而非 0%");
    }

    /** 窗口超长时自动收缩到序列长度（不越界、不空结果） */
    @Test
    @DisplayName("窗口长于序列 → 收缩为整条序列")
    void windowLongerThanSequence() {
        GcWindowProfile profile = GcWindowCalculator.compute("GGCC", 100, 5);

        assertEquals(4, profile.windowSize());
        assertEquals(1, profile.windowCount());
        assertEquals(100.0, profile.gcPercent()[0], 1e-9);
    }

    /** 统计量：max/min 忽略 NaN */
    @Test
    @DisplayName("max/min/average 忽略 NaN 窗口")
    void aggregateIgnoresNaN() {
        GcWindowProfile profile = GcWindowCalculator.compute("GGGGNNNNAAAA", 4, 4);

        assertTrue(Double.isNaN(profile.gcPercent()[1]), "中间窗口应为 NaN");
        assertEquals(100.0, profile.maxGc(), 1e-9);
        assertEquals(0.0, profile.minGc(), 1e-9);
        assertEquals(50.0, profile.averageGc(), 1e-9, "平均值只统计有效窗口");
    }

    /** 中心位置换算：第 i 个窗口中心 = i×step + window/2 + 1（1-based） */
    @Test
    @DisplayName("centerPositionAt → 1-based 中心坐标")
    void centerPositions() {
        GcWindowProfile profile = GcWindowCalculator.compute(
                "A".repeat(50), 10, 10);

        assertEquals(6, profile.centerPositionAt(0), "起点 0 + 10/2 + 1");
        assertEquals(16, profile.centerPositionAt(1));
    }

    /** 自动参数：窗口在 [10,200] 内且不超过序列长度，超长序列步长自动加大 */
    @Test
    @DisplayName("autoWindowSize / autoStep 的边界与抽稀")
    void autoParameters() {
        assertEquals(10, GcWindowCalculator.autoWindowSize(10), "短序列窗口不小于 10");
        assertEquals(20, GcWindowCalculator.autoWindowSize(100), "长度的 1/5");
        assertEquals(200, GcWindowCalculator.autoWindowSize(1_000_000), "上限 200");
        assertEquals(40, GcWindowCalculator.autoWindowSize(200), "200/5 = 40");

        // 超长序列：窗口 200、长度 1,000,000 → 步长需加大到约 200，采样点压到 5000 以内
        int window = GcWindowCalculator.autoWindowSize(1_000_000);
        int step = GcWindowCalculator.autoStep(1_000_000, window);
        int points = (1_000_000 - window) / step + 1;
        assertTrue(points <= 5000, "采样点数应被限制在 5000 以内，实际 " + points);
        assertTrue(step >= 40, "长序列步长应大于默认的 窗口/5");
    }

    /** 非法输入防御 */
    @Test
    @DisplayName("空序列 → 抛 IllegalArgumentException")
    void rejectBlank() {
        assertThrows(IllegalArgumentException.class,
                () -> GcWindowCalculator.compute("   ", 10, 1));
    }
}
