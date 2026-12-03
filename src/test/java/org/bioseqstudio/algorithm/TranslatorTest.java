package org.bioseqstudio.algorithm;

import org.biojava.nbio.core.exceptions.CompoundNotFoundException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * DNA 翻译集成测试：真实调用 BioJava 的标准密码子表。
 *
 * <p>本测试的期望值不是"推测"出来的，而是先跑实测再固化的——
 * 尤其终止密码子的处理（BioJava 会裁掉末尾终止密码子）容易想当然写错。
 * 详见 {@link Translator} 类注释里的实测对照表。</p>
 *
 * @author yuesart
 */
class TranslatorTest {

    @Test
    @DisplayName("基本翻译：ATGGCG → MA")
    void basicTranslation() throws CompoundNotFoundException {
        assertEquals("MA", Translator.translate("ATGGCG"));
    }

    @Test
    @DisplayName("内部终止密码子译成 '*' 且继续翻译：ATGTAAATGGCG → M*MA")
    void internalStopCodonKeepsTranslating() throws CompoundNotFoundException {
        assertEquals("M*MA", Translator.translate("ATGTAAATGGCG"));
    }

    @Test
    @DisplayName("末尾终止密码子被裁剪（BioJava 行为）：ATGTAA → M")
    void trailingStopCodonIsTrimmed() throws CompoundNotFoundException {
        assertEquals("M", Translator.translate("ATGTAA"),
                "末尾 TAA 不会出现在翻译结果里，这不是 bug");
    }

    @Test
    @DisplayName("末尾不完整密码子被截断：ATGG → M")
    void truncateIncompleteCodon() throws CompoundNotFoundException {
        assertEquals("M", Translator.translate("ATGG"));
        assertEquals("", Translator.translate("AT"), "不足 3 碱基返回空串");
    }

    @Test
    @DisplayName("含 N 的密码子译为 X：ATGNNNTAA → MX")
    void ambiguousCodonBecomesX() throws CompoundNotFoundException {
        assertEquals("MX", Translator.translate("ATGNNNTAA"));
    }

    @Test
    @DisplayName("小写与空白字符可正常处理")
    void lowercaseAndWhitespace() throws CompoundNotFoundException {
        assertEquals("MA", Translator.translate("atg gcg\n"));
    }

    @Test
    @DisplayName("反向互补链翻译：ATGCCG 的反向互补链为 CGGCAT → RH")
    void reverseComplementTranslation() throws CompoundNotFoundException {
        // 互补：ATGCCG → TACGGC；再反向：CGGTAC... 逐碱基写清：
        // 原链 A T G C C G → 互补 T A C G G C → 反向 C G G C A T
        // 分组 CGG | CAT → R、H
        assertEquals("RH", Translator.translateReverseComplement("ATGCCG"));
    }

    @Test
    @DisplayName("空输入返回空串（不抛异常）")
    void emptyInput() throws CompoundNotFoundException {
        assertEquals("", Translator.translate(""));
        assertEquals("", Translator.translateReverseComplement(""));
    }

    @Test
    @DisplayName("非法字符（蛋白质字母）→ 抛 CompoundNotFoundException")
    void rejectInvalidLetters() {
        assertThrows(CompoundNotFoundException.class, () -> Translator.translate("ATGMEEK"));
    }

    @Test
    @DisplayName("endsWithStopCodon：判断是否为完整编码序列")
    void detectTrailingStopCodon() {
        assertTrue(Translator.endsWithStopCodon("ATGGCGTAA"));
        assertTrue(Translator.endsWithStopCodon("atggcgtaa"), "大小写不敏感");
        assertTrue(Translator.endsWithStopCodon("ATGTAG"));
        assertTrue(Translator.endsWithStopCodon("ATGTGA"));
        assertFalse(Translator.endsWithStopCodon("ATGGCG"), "无终止密码子");
        assertFalse(Translator.endsWithStopCodon("ATGGCGT"), "长度不是 3 的倍数");
        assertFalse(Translator.endsWithStopCodon(""), "空序列");
        assertFalse(Translator.endsWithStopCodon(null), "null 安全");
    }

    @Test
    @DisplayName("usableLength：按读框计算可翻译长度")
    void usableLengthPerFrame() {
        assertEquals(9, Translator.usableLength("ACGTACGTAC", 1), "10 → 9");
        assertEquals(9, Translator.usableLength("ACGTACGTAC", 2), "跳过 1 个后剩 9");
        assertEquals(6, Translator.usableLength("ACGTACGTAC", 3), "跳过 2 个后剩 8 → 6");
    }
}
