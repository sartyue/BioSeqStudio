package org.bioseqstudio.algorithm;

/**
 * GC 含量与碱基组成计算器（纯算法，无任何界面依赖）。
 *
 * <p>算法说明：遍历序列一次，统计 A/T/G/C 及其他字符（N、简并碱基码），
 * GC% = (G+C)/(A+T+G+C)×100。
 * 选择手写计数而非调用 BioJava 的 getGCCount()：一是完全可控、
 * 大小写/空白/简并码的处理策略一目了然；二是算法层不依赖 BioJava，
 * 可以用纯 Java 单元测试锁定行为。</p>
 *
 * @author yuesart
 */
public final class GcCalculator {

    /** 工具类：禁止实例化 */
    private GcCalculator() {
    }

    /**
     * 计算一条 DNA 序列的碱基组成与 GC 含量。
     *
     * @param sequence DNA 序列（大小写均可，内部统一转大写）
     * @return 统计结果（永不为 null，空序列返回全 0 计数）
     */
    public static BaseComposition compute(String sequence) {
        long a = 0, c = 0, g = 0, t = 0, other = 0;
        String seq = sequence == null ? "" : sequence.toUpperCase();

        // 单次遍历完成全部计数，O(n) 时间、O(1) 额外空间
        for (int i = 0; i < seq.length(); i++) {
            switch (seq.charAt(i)) {
                case 'A' -> a++;
                case 'C' -> c++;
                case 'G' -> g++;
                case 'T' -> t++;
                default -> other++;   // N、简并码（R/Y/W/S...）或异常字符
            }
        }

        // 分母只含 A/T/G/C；序列全为 N 时返回 0.0 而不是 NaN
        long valid = a + c + g + t;
        double gcPercent = valid == 0 ? 0.0 : (g + c) * 100.0 / valid;

        return new BaseComposition(a, c, g, t, other, gcPercent);
    }
}
