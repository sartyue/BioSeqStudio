package org.bioseqstudio.algorithm;

/**
 * 碱基组成统计结果（不可变值对象，Java record）。
 *
 * <p>包含 A/T/G/C 四种碱基数量、其他字符（N、简并码等）数量，
 * 以及 GC 含量百分比。用 record 一行定义 + 只读语义，天然线程安全。</p>
 *
 * @param a         腺嘌呤计数
 * @param c         胞嘧啶计数
 * @param g         鸟嘌呤计数
 * @param t         胸腺嘧啶计数
 * @param other     其他字符计数（N、简并碱基码、异常字符）
 * @param gcPercent GC 含量 = (G + C) / (A + T + G + C) × 100，
 *                  分母不包含 other，符合常规定义
 */
public record BaseComposition(long a, long c, long g, long t, long other, double gcPercent) {

    /** 有效碱基总数（A+T+G+C，不含 other） */
    public long validTotal() {
        return a + c + g + t;
    }

    /** GC 碱基总数 */
    public long gcCount() {
        return g + c;
    }

    /**
     * 生成人类可读的统计报告（用于弹窗展示与日志）。
     * 输出示例：
     * <pre>
     * A :   45 (20.83%)
     * T :   54 (25.00%)
     * G :   58 (26.85%)
     * C :   59 (27.31%)
     * ────────────────
     * GC 含量 : 54.17%
     * 其他(N等): 0
     * </pre>
     */
    public String toReport() {
        long total = validTotal();
        return String.format(
                "A : %4d (%.2f%%)%n"
                        + "T : %4d (%.2f%%)%n"
                        + "G : %4d (%.2f%%)%n"
                        + "C : %4d (%.2f%%)%n"
                        + "────────────────%n"
                        + "GC 含量 : %.2f%%%n"
                        + "N/其他 : %d%n"
                        + "有效碱基总数 : %d",
                a, percent(a, total),
                t, percent(t, total),
                g, percent(g, total),
                c, percent(c, total),
                gcPercent,
                other,
                total);
    }

    /** 单个碱基占有效总数的百分比（总量为 0 时返回 0，避免除零） */
    private static double percent(long part, long total) {
        return total == 0 ? 0.0 : part * 100.0 / total;
    }
}
