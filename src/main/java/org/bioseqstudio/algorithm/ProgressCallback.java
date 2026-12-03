package org.bioseqstudio.algorithm;

/**
 * 算法进度回调（贯穿整个算法层的唯一进度契约）。
 *
 * <p>纯 Java 函数式接口——算法层对 JavaFX 一无所知，Service 层
 * 把 {@code updateProgress} 接进来即可驱动进度条。统一成一个类型
 * 而非各处各定义一份，好处是 Service 侧无需关心"这步是距离计算还是
 * 比对"的类型差异，直接传同一个 lambda。</p>
 *
 * @author yuesart
 */
@FunctionalInterface
public interface ProgressCallback {

    /**
     * @param current 已完成的单位数（如：已填完的行数、已完成的比对对数）
     * @param total   总单位数
     */
    void onProgress(int current, int total);
}
