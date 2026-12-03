package org.bioseqstudio.algorithm;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * GcCalculator 单元测试。
 *
 * <p>验证"算法层纯 Java、零界面依赖"的设计目标：
 * 不需要启动 JavaFX，直接 mvn test 即可运行。</p>
 */
class GcCalculatorTest {

    /** 经典用例：A/T/G/C 各 1 个 → GC% = 50.0 */
    @Test
    void gcContentOfEvenSequence() {
        BaseComposition bc = GcCalculator.compute("GCAT");
        assertEquals(50.0, bc.gcPercent(), 1e-9);
        assertEquals(4, bc.validTotal());
    }

    /** 简并碱基 N 不计入 GC 分母 */
    @Test
    void ambiguityCodesCountedAsOther() {
        BaseComposition bc = GcCalculator.compute("GGCCNNNN");
        assertEquals(100.0, bc.gcPercent(), 1e-9);
        assertEquals(4, bc.other());
    }

    /** 小写输入与全 N 序列的边界情况 */
    @Test
    void lowerCaseAndAllAmbiguousSequence() {
        BaseComposition bc = GcCalculator.compute("gcat");
        assertEquals(50.0, bc.gcPercent(), 1e-9);

        // 全 N：有效碱基为 0，返回 0 而不是 NaN/除零异常
        BaseComposition allN = GcCalculator.compute("NNNN");
        assertEquals(0.0, allN.gcPercent(), 1e-9);
    }

    /** 空序列不抛异常 */
    @Test
    void emptySequenceReturnsZeroCounts() {
        BaseComposition bc = GcCalculator.compute("");
        assertEquals(0, bc.validTotal());
        assertEquals(0.0, bc.gcPercent(), 1e-9);
    }
}
