package org.bioseqstudio.algorithm;

/**
 * GC 滑窗分布（不可变值对象）。
 *
 * <p>把长序列按固定窗口和步长切开，逐窗计算 GC 含量，
 * 得到"GC 含量沿序列位置的变化曲线"（GC profile）。这是
 * 生物信息学的经典分析手段——局部 GC 骤降/骤升区域常对应
 * 基因水平转移岛、复制起点或染色质结构边界。</p>
 *
 * <p>约定：无有效碱基（整窗都是 N）的窗口记为 {@link Double#NaN}，
 * 绘图时跳过（曲线断开）而不是画成 0%——0% 与"未知"在生物学上
 * 是两回事，这个细节值得在论文里点一句。</p>
 *
 * @param windowSize 窗口长度（碱基数）
 * @param step       步长（碱基数，≥1；= windowSize 时窗口不重叠）
 * @param gcPercent  每个窗口的 GC 含量（长度 = 窗口数，可能含 NaN）
 * @author yuesart
 */
public record GcWindowProfile(int windowSize, int step, double[] gcPercent) {

    /** 窗口总数 */
    public int windowCount() {
        return gcPercent.length;
    }

    /**
     * 第 index 个窗口的中心位置（1-based 碱基坐标）。
     * 用中心而非起点作横坐标，曲线在视觉上与序列位置对得更准。
     */
    public int centerPositionAt(int index) {
        return index * step + windowSize / 2 + 1;
    }

    /** 有效窗口（非 NaN）的 GC 含量平均值；全为 NaN 时返回 NaN */
    public double averageGc() {
        double sum = 0;
        int count = 0;
        for (double gc : gcPercent) {
            if (!Double.isNaN(gc)) {
                sum += gc;
                count++;
            }
        }
        return count == 0 ? Double.NaN : sum / count;
    }

    /** 有效窗口的最大/最小 GC 含量（全 NaN 时返回 NaN） */
    public double maxGc() {
        double max = Double.NaN;
        for (double gc : gcPercent) {
            if (!Double.isNaN(gc) && (Double.isNaN(max) || gc > max)) {
                max = gc;
            }
        }
        return max;
    }

    public double minGc() {
        double min = Double.NaN;
        for (double gc : gcPercent) {
            if (!Double.isNaN(gc) && (Double.isNaN(min) || gc < min)) {
                min = gc;
            }
        }
        return min;
    }
}
