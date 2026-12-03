package org.bioseqstudio.algorithm;

/**
 * GC 滑窗分布计算器（滑动窗口算法）。
 *
 * <p>朴素做法是每个窗口重新数一遍碱基，复杂度 O(n × 窗口长度)；
 * 这里用<strong>增量更新</strong>：窗口右移一位时，只需
 * "减去离开窗口的碱基、加上新进入的碱基"，整体降到 O(n)。
 * 对 1 Mb 级序列，这是"能跑"和"卡住"的区别。</p>
 *
 * <p>与 {@link GcCalculator} 的口径保持一致：分母只含 A/T/G/C，
 * N 与简并码不计入（因此整窗为 N 时无有效碱基，结果记 NaN）。</p>
 *
 * @author yuesart
 */
public final class GcWindowCalculator {

    /** 自动窗口下限（太短的窗口 GC 曲线会剧烈抖动，没有生物学意义） */
    private static final int MIN_AUTO_WINDOW = 10;

    /** 自动窗口上限（窗口过长会掩盖局部结构） */
    private static final int MAX_AUTO_WINDOW = 200;

    /** 采样点数上限：超长序列自动加大步长，避免画几万个点卡住 UI */
    private static final int MAX_POINTS = 5000;

    /** 工具类：禁止实例化 */
    private GcWindowCalculator() {
    }

    /**
     * 计算 GC 滑窗分布。
     *
     * @param sequence   序列（大小写均可，可含 N 等字符）
     * @param windowSize 窗口长度（&lt;1 或超过序列长度时自动收缩到序列长度）
     * @param step       步长（&lt;1 时按 1 处理）
     * @return 滑窗分布结果
     * @throws IllegalArgumentException 序列为空
     */
    public static GcWindowProfile compute(String sequence, int windowSize, int step) {
        if (sequence == null || sequence.isBlank()) {
            throw new IllegalArgumentException("计算 GC 滑窗分布需要非空序列");
        }
        String s = sequence.toUpperCase().replaceAll("\\s", "");
        int length = s.length();

        int window = Math.max(1, Math.min(windowSize, length));
        int stride = Math.max(1, step);
        int windowCount = (length - window) / stride + 1;
        double[] result = new double[windowCount];

        // ---- 首个窗口：完整统计一次 ----
        int gc = 0;
        int valid = 0;
        for (int i = 0; i < window; i++) {
            char ch = s.charAt(i);
            if (ch == 'G' || ch == 'C') {
                gc++;
                valid++;
            } else if (ch == 'A' || ch == 'T') {
                valid++;
            }
        }
        result[0] = valid == 0 ? Double.NaN : gc * 100.0 / valid;

        // ---- 后续窗口：增量更新（滑出、滑入）----
        for (int w = 1; w < windowCount; w++) {
            int outIndex = (w - 1) * stride;
            int inIndex = outIndex + window;
            for (int i = outIndex; i < outIndex + stride && i < length; i++) {
                char out = s.charAt(i);
                if (out == 'G' || out == 'C') {
                    gc--;
                    valid--;
                } else if (out == 'A' || out == 'T') {
                    valid--;
                }
            }
            for (int i = inIndex; i < inIndex + stride && i < length; i++) {
                char in = s.charAt(i);
                if (in == 'G' || in == 'C') {
                    gc++;
                    valid++;
                } else if (in == 'A' || in == 'T') {
                    valid++;
                }
            }
            result[w] = valid == 0 ? Double.NaN : gc * 100.0 / valid;
        }

        return new GcWindowProfile(window, stride, result);
    }

    /**
     * 按序列长度推荐窗口长度：取长度的 1/5，限制在 [10, 200]，
     * 且不超过序列长度本身。短序列（&lt; 50 bp）退化为长度 1/5 的小窗口。
     */
    public static int autoWindowSize(int sequenceLength) {
        if (sequenceLength <= 0) {
            return 1;
        }
        int preferred = sequenceLength / 5;
        return Math.max(1, Math.min(Math.min(MAX_AUTO_WINDOW, Math.max(MIN_AUTO_WINDOW, preferred)),
                sequenceLength));
    }

    /**
     * 按序列长度与窗口长度推荐步长：默认窗口的 1/5（保留细节又不过密），
     * 若窗口数超过 {@link #MAX_POINTS} 则加大步长，把总点数压到上限以内。
     */
    public static int autoStep(int sequenceLength, int windowSize) {
        int base = Math.max(1, windowSize / 5);
        int span = Math.max(1, sequenceLength - windowSize);
        if (span / base + 1 > MAX_POINTS) {
            base = Math.max(1, span / MAX_POINTS + 1);
        }
        return base;
    }
}
