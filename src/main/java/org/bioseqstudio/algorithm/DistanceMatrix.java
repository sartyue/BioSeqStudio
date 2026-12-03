package org.bioseqstudio.algorithm;

import java.util.ArrayList;
import java.util.List;

/**
 * 对称距离矩阵（N 个分类单元之间的两两距离）。
 *
 * <p>UPGMA 的输入。d[i][j] = d[j][i]，对角线恒为 0。
 * 标签列表的顺序决定叶子的聚类/显示顺序，用 ArrayList 保持插入序。</p>
 *
 * <p>实现取舍：课程规模（几十条序列）直接用二维数组最清晰；
 * 若扩展到上千分类单元应换稀疏矩阵或三角压缩存储——
 * 论文"可扩展性"一节可以提这个方向。</p>
 *
 * @author yuesart
 */
public final class DistanceMatrix {

    /** 分类单元标签（与矩阵下标一一对应） */
    private final List<String> labels;

    /** 距离矩阵（n×n 对称） */
    private final double[][] distances;

    /** 按标签列表构造全零矩阵 */
    public DistanceMatrix(List<String> labels) {
        this.labels = new ArrayList<>(labels);
        int n = labels.size();
        this.distances = new double[n][n];
    }

    public int size() {
        return labels.size();
    }

    public String label(int index) {
        return labels.get(index);
    }

    public List<String> labels() {
        return List.copyOf(labels);
    }

    public double get(int i, int j) {
        return distances[i][j];
    }

    /**
     * 设置距离（自动写入对称位置，对角线拒绝写入）。
     *
     * @throws IllegalArgumentException 下标越界或试图写对角线
     */
    public void set(int i, int j, double value) {
        if (i == j) {
            throw new IllegalArgumentException("对角线距离恒为 0，不允许写入 d[" + i + "][" + j + "]");
        }
        if (i < 0 || j < 0 || i >= labels.size() || j >= labels.size()) {
            throw new IllegalArgumentException("下标越界：(" + i + "," + j + ")");
        }
        distances[i][j] = value;
        distances[j][i] = value;
    }

    /**
     * 人类可读的矩阵表（对齐列宽），用于界面/日志展示与调试。
     * 名称超过 8 字符截断显示。
     */
    public String toFormatted() {
        int n = labels.size();
        String[] shortNames = new String[n];
        for (int i = 0; i < n; i++) {
            String name = labels.get(i);
            shortNames[i] = name.length() > 8 ? name.substring(0, 8) : name;
        }

        // 列头：第一列宽 10（名称），每数据列宽 10
        StringBuilder sb = new StringBuilder();
        sb.append("%-10s".formatted(""));
        for (int j = 0; j < n; j++) {
            sb.append("%-10s".formatted(shortNames[j]));
        }
        sb.append('\n');
        for (int i = 0; i < n; i++) {
            sb.append("%-10s".formatted(shortNames[i]));
            for (int j = 0; j < n; j++) {
                sb.append("%-10.4f".formatted(distances[i][j]));
            }
            sb.append('\n');
        }
        return sb.toString();
    }
}
