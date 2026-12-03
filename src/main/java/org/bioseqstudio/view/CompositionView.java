package org.bioseqstudio.view;

import java.util.ArrayList;
import java.util.List;

import javafx.geometry.Pos;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;

import org.bioseqstudio.algorithm.BaseComposition;
import org.bioseqstudio.algorithm.GcCalculator;
import org.bioseqstudio.model.BioSequence;

/**
 * 「碱基组成」的新画法（2026-11-27 第七轮，方案 A + D 合并落地）。
 *
 * <p>取代原来的四柱 JFreeChart：4 个数据点撑满 1120×250 的画布本来就浪费，
 * 柱状图还逼着人对着 y 轴读数。这里按选中条数自动切两种形态——</p>
 *
 * <ul>
 *   <li><b>单条</b>（方案 A）：每个碱基一行，色点 + 字母 + 名称 + 占比条 + 计数/百分比成列对齐；
 *       右侧独立一块 GC 甜区仪表（30–70% 绿区 + 指针 + 判定）。</li>
 *   <li><b>多条</b>（方案 D）：每行一条序列的 100% 堆叠条 + GC% + 迷你占比条，
 *       六条序列横向比较，比依次点开六次柱状图快得多。</li>
 * </ul>
 *
 * <p>"质感"全部落在三处可复用的 CSS 上：卡片是两层渐变（高光 + 压暗）、
 * 进度条在 accent 色上叠一层顶部高光（{@code linear-gradient(white → transparent)}）、
 * 色点是径向渐变加柔影。所以液态玻璃开关一切换，这里跟着一起变。</p>
 */
public final class CompositionView extends StackPane {

    /** 与设计 token 同源的 A/T/G/C 色（比旧柱状图降饱和一档） */
    private static final String[] BASES = {"A", "T", "G", "C"};
    private static final String[] NAMES = {"腺嘌呤", "胸腺嘧啶", "鸟嘌呤", "胞嘧啶"};
    private static final String[] COLORS = {"#35c97a", "#e8656a", "#5a86f0", "#f0c53a"};

    /** GC 健康区间（%）：低于 30 偏 AT，高于 70 偏 GC */
    private static final double SWEET_LOW = 30;
    private static final double SWEET_HIGH = 70;

    /** 渲染结果：卡头要显示什么，由内容自己算，Controller 只管贴上去 */
    public record Summary(String title, String subtitle, boolean matrix) {
    }

    public CompositionView() {
        getStyleClass().add("composition-view");
        setMinSize(0, 0);
    }

    /**
     * 按选中条数决定形态并渲染。
     *
     * @param current  当前主选中序列（单条形态用它）
     * @param selected 树上选中的全部序列（≥2 条走矩阵）
     */
    public Summary render(BioSequence current, List<BioSequence> selected) {
        List<BioSequence> dna = new ArrayList<>();
        for (BioSequence seq : selected) {
            if (seq != null && seq.isDna()) {
                dna.add(seq);
            }
        }

        // 矩阵形态：选中的 DNA 序列 ≥2 条时启用（把"多选"这件事直接变成图）
        if (dna.size() >= 2) {
            // 套一层透明 ScrollPane：6 行正好装得下默认高度，但用户把 dock 拖矮时
            // 宁可出滚动条，也不能把最后两条序列裁掉
            javafx.scene.control.ScrollPane scroll = new javafx.scene.control.ScrollPane(buildMatrix(dna));
            scroll.getStyleClass().add("comp-scroll");
            scroll.setFitToWidth(true);
            scroll.setHbarPolicy(javafx.scene.control.ScrollPane.ScrollBarPolicy.NEVER);
            getChildren().setAll(scroll);
            return new Summary("碱基组成对比",
                    String.format("%d 条序列 · 每行 100% 堆叠 · 右侧为 GC 含量", dna.size()),
                    true);
        }

        if (current == null) {
            getChildren().setAll(new Label("请选择一条序列"));
            return new Summary("碱基组成", "", false);
        }
        BaseComposition comp = GcCalculator.compute(current.getSequence());
        getChildren().setAll(buildSingle(current, comp));
        // 副标题只说卡头里还没有的事：长度 + GC。"有效碱基"只有存在 N/其他时才提，
        // 否则和长度是同一个数，一句话里把 60 说两遍。
        String valid = comp.other() > 0 ? String.format(" · 有效碱基 %d", comp.validTotal()) : "";
        return new Summary("碱基组成 · " + current.getName(),
                String.format("长度 %d bp%s · GC %.2f%%",
                        current.getLength(), valid, comp.gcPercent()),
                false);
    }

    /* ==================== 单条：横向占比条 + GC 甜区 ==================== */

    private javafx.scene.Node buildSingle(BioSequence seq, BaseComposition comp) {
        long[] counts = {comp.a(), comp.t(), comp.g(), comp.c()};
        long total = Math.max(comp.validTotal(), 1);
        // 归一化用"占总量"而不是"占最大值"：条长与右侧百分比同源，
        // 均匀组成时四条等长（正好是 25%）而不是四条同时拉满
        long max = total;

        VBox rows = new VBox(6);
        rows.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(rows, Priority.ALWAYS);
        for (int i = 0; i < 4; i++) {
            rows.getChildren().add(buildSingleRow(i, counts[i], max, total));
        }

        // 三块：左上角身份小注 / 中间四行（吃掉剩余宽度）/ 右侧 GC 仪表固定宽度
        javafx.scene.layout.BorderPane pane = new javafx.scene.layout.BorderPane();
        pane.setCenter(rows);
        javafx.scene.layout.BorderPane.setMargin(rows, new javafx.geometry.Insets(4, 0, 0, 0));
        pane.setRight(buildGcPanel(comp.gcPercent()));

        return pane;
    }

    private HBox buildSingleRow(int index, long count, long max, long total) {
        Region dot = swatch(COLORS[index], 10);
        Label letter = new Label(BASES[index]);
        letter.getStyleClass().add("comp-letter");
        letter.setStyle("-fx-text-fill: " + COLORS[index] + ";");

        Label name = new Label(NAMES[index]);
        name.getStyleClass().add("comp-name");
        name.setMinWidth(64);
        name.setPrefWidth(64);

        ProgressBar bar = new ProgressBar(count / (double) max);
        bar.getStyleClass().add("comp-ratio");
        bar.setStyle("-fx-accent: " + COLORS[index] + ";");
        bar.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(bar, Priority.ALWAYS);

        Label countLabel = new Label(String.valueOf(count));
        countLabel.getStyleClass().add("comp-count");
        countLabel.setMinWidth(48);
        countLabel.setPrefWidth(48);
        countLabel.setAlignment(Pos.CENTER_RIGHT);

        Label pctLabel = new Label(String.format("%.1f%%", count * 100.0 / total));
        pctLabel.getStyleClass().add("comp-pct");
        pctLabel.setMinWidth(58);
        pctLabel.setPrefWidth(58);
        pctLabel.setAlignment(Pos.CENTER_RIGHT);

        HBox row = new HBox(10, dot, letter, name, bar, countLabel, pctLabel);
        row.getStyleClass().add("comp-row");
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    /** 右侧 GC 仪表：大字 + 甜区刻尺 + 判定文案 */
    private VBox buildGcPanel(double gcPercent) {
        Label caption = new Label("GC 含量");
        caption.getStyleClass().add("comp-name");

        Label value = new Label(String.format("%.2f%%", gcPercent));
        value.getStyleClass().add("comp-gc-value");

        Canvas gauge = new Canvas(210, 34);
        gauge.getStyleClass().add("gc-gauge");
        GcGauge painter = new GcGauge(gauge, gcPercent);
        painter.paint(210);

        Label zone = new Label("甜区 30–70%");
        zone.getStyleClass().add("comp-zone");

        boolean healthy = gcPercent >= SWEET_LOW && gcPercent <= SWEET_HIGH;
        Label verdict = new Label(healthy
                ? "✓ 在甜区内"
                : (gcPercent < SWEET_LOW ? "偏低（偏 AT）" : "偏高（偏 GC）"));
        verdict.getStyleClass().addAll("comp-verdict", healthy ? "ok" : "warn");

        VBox panel = new VBox(6, caption, value, gauge, zone, verdict);
        panel.getStyleClass().add("comp-gc-panel");
        panel.setMinWidth(236);
        panel.setPrefWidth(236);
        panel.setAlignment(Pos.CENTER_LEFT);

        // 刻尺宽度跟着面板走（右栏宽度随窗口变，刻尺不能写死）；
        // 宽度变化时重画一遍，指针与甜区才能始终对得上刻度
        gauge.widthProperty().addListener((obs, oldValue, newValue) -> painter.paint(newValue.doubleValue()));
        gauge.widthProperty().bind(panel.widthProperty().subtract(18));
        return panel;
    }

    /* ==================== 多条：100% 堆叠矩阵 ==================== */

    private VBox buildMatrix(List<BioSequence> sequences) {
        // 矩阵形态不放身份小注（卡头副标题已经写了"6 条序列 · 每行 100% 堆叠"），
        // 6 行内容要正好装进 dock 的 ~175px，纵向一像素都不浪费
        VBox box = new VBox(4);
        box.setFillWidth(true);

        HBox header = new HBox(10);
        header.setAlignment(Pos.CENTER_LEFT);
        Label nameHead = new Label("序列");
        nameHead.getStyleClass().add("comp-name");
        nameHead.setMinWidth(96);
        nameHead.setPrefWidth(96);
        Region spring = new Region();
        HBox.setHgrow(spring, Priority.ALWAYS);
        header.getChildren().addAll(nameHead, spring);
        for (int i = 0; i < 4; i++) {
            HBox tag = new HBox(5, swatch(COLORS[i], 8), letterTag(BASES[i]));
            tag.setAlignment(Pos.CENTER_LEFT);
            header.getChildren().add(tag);
        }
        Region spring2 = new Region();
        spring2.setMinWidth(96);
        Label gcHead = new Label("GC 含量");
        gcHead.getStyleClass().add("comp-name");
        header.getChildren().addAll(spring2, gcHead);
        box.getChildren().add(header);

        for (BioSequence seq : sequences) {
            box.getChildren().add(buildMatrixRow(seq));
        }
        return box;
    }

    private HBox buildMatrixRow(BioSequence seq) {
        BaseComposition comp = GcCalculator.compute(seq.getSequence());
        long[] counts = {comp.a(), comp.t(), comp.g(), comp.c()};
        long total = Math.max(comp.validTotal(), 1);

        Label name = new Label(seq.getName());
        name.getStyleClass().add("comp-matrix-name");
        name.setMinWidth(96);
        name.setPrefWidth(96);

        HBox stack = new HBox(2);
        stack.getStyleClass().add("comp-stack");
        stack.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(stack, Priority.ALWAYS);
        stack.setMaxWidth(Double.MAX_VALUE);
        for (int i = 0; i < 4; i++) {
            Region seg = new Region();
            seg.getStyleClass().add("comp-seg");
            seg.setStyle("-fx-background-color: "
                    + "linear-gradient(to bottom, rgba(255,255,255,0.34), rgba(255,255,255,0.02) 62%, rgba(0,0,0,0.12)), "
                    + COLORS[i] + ";");
            double ratio = counts[i] / (double) total;
            // 段宽按比例绑定到整条宽度：HBox 的 hgrow 只按剩余空间均分，做不出占比
            seg.prefWidthProperty().bind(stack.widthProperty().multiply(ratio).subtract(2));
            seg.setMinWidth(3);
            stack.getChildren().add(seg);
        }

        Label gc = new Label(String.format("%.1f%%", comp.gcPercent()));
        gc.getStyleClass().add("comp-count");
        gc.setMinWidth(58);
        gc.setPrefWidth(58);
        gc.setAlignment(Pos.CENTER_RIGHT);

        double gcRatio = Math.min(Math.max(comp.gcPercent() / 100.0, 0), 1);
        ProgressBar mini = new ProgressBar(gcRatio);
        mini.getStyleClass().add("comp-mini");
        mini.setStyle("-fx-accent: " + (comp.gcPercent() >= SWEET_LOW && comp.gcPercent() <= SWEET_HIGH
                ? COLORS[0] : "#e8656a") + ";");
        mini.setMinWidth(64);
        mini.setPrefWidth(64);

        HBox row = new HBox(10, name, stack, gc, mini);
        row.getStyleClass().add("comp-matrix-row");
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    /* ==================== 小零件 ==================== */

    /** 带高光的圆角色点（径向渐变 + 柔影，靠 CSS 也可，但每格颜色不同，直接内联更快） */
    private Region swatch(String color, double size) {
        Region dot = new Region();
        dot.setMinSize(size, size);
        dot.setPrefSize(size, size);
        dot.setMaxSize(size, size);
        dot.getStyleClass().add("comp-dot");
        dot.setStyle("-fx-background-color: "
                + "linear-gradient(to bottom, rgba(255,255,255,0.62), rgba(255,255,255,0.06) 58%, rgba(0,0,0,0.16)), "
                + color + ";");
        return dot;
    }

    private Label letterTag(String base) {
        Label label = new Label(base);
        label.getStyleClass().add("comp-legend-letter");
        return label;
    }

    /** 左上角的身份小注：哪条序列 / 多长 / 有多少个 N（卡头负责大字标题，这里只补细节） */
    private Label metaLine(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("comp-meta");
        return label;
    }

    /**
     * GC 甜区刻尺：0–100% 的轨道，30–70% 画成绿色区间，指针落在实测值上。
     * 用 Canvas 而不是多个 Region：区间、指针、刻度都在一条 34px 的画布里，
     * 换算简单、也不用摆十几个绝对定位节点。
     */
    private static final class GcGauge {

        private final Canvas canvas;
        private final double gcPercent;

        GcGauge(Canvas canvas, double gcPercent) {
            this.canvas = canvas;
            this.gcPercent = gcPercent;
        }

        void paint(double width) {
            if (width <= 0) {
                return;
            }
            GraphicsContext g = canvas.getGraphicsContext2D();
            g.clearRect(0, 0, width, canvas.getHeight());

            double barY = 12;
            double barH = 9;

            // 轨道
            g.setFill(Color.web("#e8edf5", 0.07));
            g.fillRoundRect(1, barY, width - 2, barH, barH, barH);

            // 甜区 30–70%
            double x0 = width * SWEET_LOW / 100.0;
            double x1 = width * SWEET_HIGH / 100.0;
            g.setFill(Color.web("#3dff8c", 0.30));
            g.fillRoundRect(x0, barY, x1 - x0, barH, barH, barH);
            g.setFill(new LinearGradient(0, barY, 0, barY + barH, false, CycleMethod.NO_CYCLE,
                    new Stop(0, Color.web("#3dff8c", 0.55)),
                    new Stop(1, Color.web("#3dff8c", 0.12))));
            g.fillRoundRect(x0, barY, x1 - x0, barH / 2, barH, barH);

            // 指针
            double px = Math.min(Math.max(width * gcPercent / 100.0, 3), width - 3);
            g.setStroke(Color.web("#e8edf5", 0.9));
            g.setLineWidth(2);
            g.strokeLine(px, barY - 5, px, barY + barH + 3);
            g.setFill(Color.web("#e8edf5", 0.95));
            g.fillPolygon(new double[]{px - 4, px + 4, px},
                    new double[]{barY - 6, barY - 6, barY - 1}, 3);

            // 刻度标签
            g.setFill(Color.web("#6b7788"));
            g.setFont(javafx.scene.text.Font.font("Consolas", 9.5));
            g.setTextAlign(javafx.scene.text.TextAlignment.LEFT);
            g.fillText("0%", 1, 33);
            g.setTextAlign(javafx.scene.text.TextAlignment.CENTER);
            g.fillText("30", x0, 33);
            g.fillText("70", x1, 33);
            g.setTextAlign(javafx.scene.text.TextAlignment.RIGHT);
            g.fillText("100%", width - 1, 33);
            g.setTextAlign(javafx.scene.text.TextAlignment.LEFT);
        }
    }
}
