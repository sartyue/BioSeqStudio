package org.bioseqstudio.view;

import java.util.IdentityHashMap;
import java.util.Map;

import org.bioseqstudio.model.PhyloTree;

import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;

/**
 * 进化树画布：把 UPGMA 结果渲染成矩形谱系图（rectangular phylogram）。
 *
 * <p>绘制算法（两遍扫描，经典做法）：
 * <ol>
 *   <li><strong>纵坐标</strong>（第一遍递归）：叶子自上而下均匀分布，
 *       内部节点取所有子节点 y 的算术平均——保证枝线不交叉；</li>
 *   <li><strong>横坐标</strong>（由聚类高度直接换算）：x = 左边距 + height × 比例尺，
 *       UPGMA 树是超度量树（根到每个叶子总枝长相等），画出来顶部天然对齐；</li>
 *   <li><strong>连边</strong>：每个子节点向父节点画"┐"形折线——
 *       先水平伸到父节点 x，再在父节点 x 处用竖线把兄弟连起来。</li>
 * </ol></p>
 *
 * <p>工程说明：Canvas 是立即模式绘制（非场景图节点），
 * 本类画完即出图，不支持随窗口缩放——包一层 ScrollPane 滚动查看。
 * 若要响应窗口尺寸变化，可在宽度属性上挂监听重画，属于后续增强。</p>
 *
 * @author yuesart
 */
public class TreeCanvas extends Canvas {

    /* ==================== 布局常量 ==================== */

    /** 画布左边距（树干起点） */
    private static final double MARGIN_LEFT = 24;
    /** 右边距（留给叶子名称标签） */
    private static final double MARGIN_RIGHT = 140;
    /** 顶/底边距（底部留比例尺） */
    private static final double MARGIN_TOP = 20;
    private static final double MARGIN_BOTTOM = 44;
    /** 每个叶子占据的行高（像素） */
    private static final double ROW_HEIGHT = 30;

    /* ==================== 配色（与 style.css「碱基荧光」深色系统同源） ==================== */

    private static final Color BRANCH_COLOR = Color.web("#94a1b5");   // 枝线（-text-secondary，深底上清晰）
    private static final Color LEAF_COLOR = Color.web("#e8edf5");    // 叶子文字（-text-main）
    private static final Color SCALE_COLOR = Color.web("#7a879b");   // 比例尺 / 枝长标注（-text-faint）

    /**
     * 字体与界面保持一致：style.css 用「雅黑 UI + Cascadia Mono」双轨制，
     * 这里若继续写 "Segoe UI"，中文叶子名会 fallback 到别的字体，
     * 同一屏里出现两套字重与基线（JavaFX 找不到字体时会静默退回默认字体）。
     */
    private static final String UI_FONT = "Microsoft YaHei UI";
    private static final String MONO_FONT = "Cascadia Mono";

    /** 待绘制的树根 */
    private final PhyloTree root;

    /**
     * 构造并立即完成绘制（立即模式）。
     *
     * @param root  树根（通常来自 UPGMA）
     * @param width 画布宽度（建议 860，外层 ScrollPane 可滚动）
     */
    public TreeCanvas(PhyloTree root, double width) {
        this.root = root;
        double height = MARGIN_TOP + root.leafCount() * ROW_HEIGHT + MARGIN_BOTTOM;
        setWidth(width);
        setHeight(height);
        paint();
    }

    /** 便捷构造：默认宽度 860px */
    public TreeCanvas(PhyloTree root) {
        this(root, 860);
    }

    /* ==================== 绘制主流程 ==================== */

    /** 两遍扫描绘制：先分配纵坐标，再画边与标签、比例尺 */
    private void paint() {
        GraphicsContext gc = getGraphicsContext2D();
        gc.setFont(new Font(UI_FONT, 13));

        // ---- 第一遍：分配纵坐标（叶子均匀、内部取子均值）----
        Map<PhyloTree, Double> ys = new IdentityHashMap<>();
        assignY(root, ys, new double[]{0});

        // ---- 横向比例尺：把聚类高度映射到像素宽度 ----
        double maxHeight = maxHeight(root);
        double plotWidth = getWidth() - MARGIN_LEFT - MARGIN_RIGHT;
        // 平衡极端情况：全等序列（maxHeight=0）时比例尺取 1，画在左侧一列
        double scale = maxHeight > 0 ? plotWidth / maxHeight : 1;

        // ---- 第二遍：递归画枝（子 → 父的 ┐ 形折线）----
        drawEdges(gc, root, ys, scale);

        // ---- 叶子标签 + 枝长 ----
        gc.setFont(new Font(MONO_FONT, 13));
        for (Map.Entry<PhyloTree, Double> e : ys.entrySet()) {
            PhyloTree node = e.getKey();
            if (!node.isLeaf()) {
                continue;
            }
            double x = xOf(node, scale);
            double y = e.getValue();
            gc.setFill(LEAF_COLOR);
            gc.fillText(node.getName(), x + 8, y + 4);
            // 枝长标注（小号灰字，论文截图时很有说服力）
            gc.setFill(SCALE_COLOR);
            gc.setFont(new Font(UI_FONT, 10));
            gc.fillText(String.format("%.3f", node.getBranchLength()), x + 8, y + 15);
            gc.setFont(new Font(MONO_FONT, 13));
        }

        // ---- 底部比例尺 ----
        drawScaleBar(gc, scale, maxHeight);
    }

    /**
     * 第一遍递归：分配纵坐标。
     * 叶子：第 i 个叶子（按树的中序）y = 顶边距 + (i + 0.5) × 行高；
     * 内部：所有子节点 y 的平均（与"子节点中点"等价，多子时更稳）。
     *
     * @param counter 单元素数组模拟引用传参（叶子计数器）
     */
    private double assignY(PhyloTree node, Map<PhyloTree, Double> ys, double[] counter) {
        double y;
        if (node.isLeaf()) {
            y = MARGIN_TOP + counter[0] * ROW_HEIGHT + ROW_HEIGHT / 2;
            counter[0]++;
        } else {
            double sum = 0;
            for (PhyloTree child : node.getChildren()) {
                sum += assignY(child, ys, counter);
            }
            y = sum / node.getChildren().size();
        }
        ys.put(node, y);
        return y;
    }

    /** 节点横坐标：聚类高度 × 比例尺 + 左边距 */
    private double xOf(PhyloTree node, double scale) {
        return MARGIN_LEFT + node.getHeight() * scale;
    }

    /** 树的最大高度（根的高度就是最大值，此处防御性递归取 max） */
    private double maxHeight(PhyloTree node) {
        double h = node.getHeight();
        for (PhyloTree child : node.getChildren()) {
            h = Math.max(h, maxHeight(child));
        }
        return h;
    }

    /**
     * 第二遍递归：对每个内部节点，先把所有子节点水平连到父节点 x，
     * 再在父节点 x 处画一条竖线贯穿首尾子节点（┐ 形折线）。
     */
    private void drawEdges(GraphicsContext gc, PhyloTree node,
                           Map<PhyloTree, Double> ys, double scale) {
        if (node.isLeaf()) {
            return;
        }
        double parentX = xOf(node, scale);
        double firstChildY = Double.MAX_VALUE;
        double lastChildY = -Double.MAX_VALUE;

        gc.setStroke(BRANCH_COLOR);
        gc.setLineWidth(1.6);
        for (PhyloTree child : node.getChildren()) {
            double childX = xOf(child, scale);
            double childY = ys.get(child);
            // 水平段：子节点 → 父节点 x
            gc.strokeLine(childX, childY, parentX, childY);
            firstChildY = Math.min(firstChildY, childY);
            lastChildY = Math.max(lastChildY, childY);
            drawEdges(gc, child, ys, scale);
        }
        // 竖直段：在父节点 x 处连接所有子节点
        gc.strokeLine(parentX, firstChildY, parentX, lastChildY);
    }

    /**
     * 底部比例尺：画一段代表 0.1 距离单位的横线（p-distance，
     * 即"每百位点 10 个替换"），并标注数值。
     */
    private void drawScaleBar(GraphicsContext gc, double scale, double maxHeight) {
        // 选一个"好看"的刻度：0.1；序列差异很小时退化到 0.01
        double unit = maxHeight >= 0.1 ? 0.1 : 0.01;
        double barWidth = unit * scale;
        if (barWidth < 10) {
            return; // 比例尺太短就不画，避免视觉噪音
        }
        double y = getHeight() - MARGIN_BOTTOM / 2;
        double x0 = MARGIN_LEFT;

        gc.setStroke(SCALE_COLOR);
        gc.setLineWidth(1.2);
        // 主横线 + 两端刻度
        gc.strokeLine(x0, y, x0 + barWidth, y);
        gc.strokeLine(x0, y - 5, x0, y + 5);
        gc.strokeLine(x0 + barWidth, y - 5, x0 + barWidth, y + 5);

        gc.setFill(SCALE_COLOR);
        gc.setFont(new Font(UI_FONT, 11));
        gc.fillText(String.format("%.2f 替换/位点（p-distance）", unit), x0, y + 20);
    }
}
