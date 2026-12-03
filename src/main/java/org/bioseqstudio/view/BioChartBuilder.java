package org.bioseqstudio.view;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Paint;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.bioseqstudio.algorithm.AminoAcidComposition;
import org.bioseqstudio.algorithm.BaseComposition;
import org.bioseqstudio.algorithm.GcWindowProfile;

import org.jfree.chart.ChartFactory;
import org.jfree.chart.JFreeChart;
import org.jfree.chart.axis.CategoryAxis;
import org.jfree.chart.axis.NumberAxis;
import org.jfree.chart.plot.CategoryPlot;
import org.jfree.chart.plot.PlotOrientation;
import org.jfree.chart.plot.ValueMarker;
import org.jfree.chart.plot.XYPlot;
import org.jfree.chart.renderer.category.BarRenderer;
import org.jfree.chart.renderer.category.StandardBarPainter;
import org.jfree.chart.title.TextTitle;
import org.jfree.chart.ui.RectangleAnchor;
import org.jfree.chart.ui.TextAnchor;
import org.jfree.data.category.DefaultCategoryDataset;
import org.jfree.data.xy.XYSeries;
import org.jfree.data.xy.XYSeriesCollection;

/**
 * 统计图表的构建工厂：把算法层的结果对象翻译成 JFreeChart 图表对象。
 *
 * <p>设计意图——<strong>本类只依赖 JFreeChart，不 import 任何 JavaFX</strong>：
 * 图表"内容"与"在界面里的承载方式"是两件事，分开后：
 * <ul>
 *   <li>图表构建逻辑可脱离 JavaFX 复用（比如将来导出 PNG 到报告）；</li>
 *   <li>JavaFX 嵌入方式变化（ChartViewer 换成 ImageView）只改视图层一处；</li>
 *   <li>测试与调试时可以直接把 JFreeChart 丢进 Swing 窗口看效果。</li>
 * </ul></p>
 *
 * <p>配色约定（与 style.css「碱基荧光」设计系统同源，改色要两处同步）：
 * A/T/G/C 用测序色谱的四色编码（A 绿 / T 红 / G 蓝 / C 橙）；
 * 主强调色是「荧光染料深绿」（电泳胶紫外荧光的记忆）；
 * 参考线统一用灰色虚线（50% GC 基准线）。</p>
 *
 * @author yuesart
 */
public final class BioChartBuilder {

    /* ==================== 字体与配色 ==================== */

    /**
     * 中文字体。JFreeChart 走 Java2D 渲染，默认逻辑字体在 Windows 上
     * 虽能回退显示中文，但字形与 JavaFX 界面不一致；显式指定雅黑更整齐。
     * 非 Windows 平台找不到该字体时 Java 会自动回退到默认字体，不会异常。
     */
    private static final String CJK_FONT = "Microsoft YaHei";

    private static final Font TITLE_FONT = new Font(CJK_FONT, Font.BOLD, 15);
    private static final Font SUBTITLE_FONT = new Font(CJK_FONT, Font.PLAIN, 12);
    private static final Font LABEL_FONT = new Font(CJK_FONT, Font.PLAIN, 12);
    private static final Font TICK_FONT = new Font(CJK_FONT, Font.PLAIN, 11);

    /** 碱基配色：A 绿 / T 红 / G 蓝 / C 黄，与测序可视化、style.css 同源 */
    private static final Paint[] BASE_COLORS_DEFAULT = {
            new Color(0x4A, 0xDE, 0x80),   // A
            new Color(0xF7, 0x70, 0x70),   // T
            new Color(0x61, 0xA6, 0xFA),   // G
            new Color(0xFA, 0xCC, 0x14),   // C
            new Color(0x5C, 0x6B, 0x80)    // N/其他
    };

    /**
     * 色盲友好配色（Okabe-Ito 色板）：A 天蓝 / T 橙 / G 蓝绿 / C 紫红。
     * 与 style.css 的 {@code .root-pane.colorblind-safe} 一一对应，
     * 改色要两处同步——一处管界面（CSS 查表色），一处管图表（AWT Color）。
     */
    private static final Paint[] BASE_COLORS_SAFE = {
            new Color(0x56, 0xB4, 0xE9),   // A
            new Color(0xE6, 0x9F, 0x00),   // T
            new Color(0x00, 0x9E, 0x73),   // G
            new Color(0xCC, 0x79, 0xA7),   // C
            new Color(0x7A, 0x87, 0x9B)    // N/其他
    };

    /** 是否使用色盲友好色板（由「视图 → 色盲友好配色」切换，volatile 保证跨线程可见） */
    private static volatile boolean colorblindSafe = false;

    /** 切换碱基色板（控制器调用；切换后需重绘当前图表才生效） */
    public static void setColorblindSafe(boolean safe) {
        colorblindSafe = safe;
    }

    /** 当前生效的碱基色板（A/T/G/C/N 顺序） */
    private static Paint[] baseColors() {
        return colorblindSafe ? BASE_COLORS_SAFE : BASE_COLORS_DEFAULT;
    }

    /** 氨基酸柱状图配色（按丰度由暗到亮渐变，取荧光绿的绿色系） */
    private static final Color AA_HIGH = new Color(0x3D, 0xFF, 0x8C);
    private static final Color AA_LOW = new Color(0x14, 0x53, 0x2D);

    /** 主强调色：荧光绿（与 style.css 的 -accent 同值） */
    private static final Color ACCENT = new Color(0x3D, 0xFF, 0x8C);
    /** 图表正文字色（深色底上必须是浅字，否则黑字黑底不可读） */
    private static final Color TEXT_MAIN = new Color(0xE8, 0xED, 0xF5);
    private static final Color TEXT_DIM = new Color(0x94, 0xA1, 0xB5);
    /** 网格线：与 style.css 的 -border 同值 */
    private static final Color GRID_LINE = new Color(0x1F, 0x29, 0x3B);
    /** 偏 GC 序列的冷色（G 的蓝）与偏 AT 序列的暖色（T/C 的黄红族）成对使用 */
    private static final Color COLD_GC = new Color(0x61, 0xA6, 0xFA);
    private static final Color WARM_AT = new Color(0xFA, 0xBF, 0x24);
    private static final Color REFERENCE = new Color(0x5C, 0x6B, 0x80);
    /** 绘图区底色：与界面内容卡片 -bg-surface 同值 */
    private static final Color PLOT_BACKGROUND = new Color(0x14, 0x1C, 0x29);

    /** 工具类：禁止实例化 */
    private BioChartBuilder() {
    }

    /* ==================== 卡头协作（屏幕用 JavaFX 卡头，导出用图内标题） ==================== */

    /**
     * 图表卡片头文案。{@code JFreeChart} 自带的标题/副标题字号与界面设计系统对不上，
     * 而且会把绘图区高度吃掉一截——所以显示时把标题摘出来交给 JavaFX 渲染，
     * 只在导出成图片时再装回去（图片离开界面就没有卡头了，得自带说明）。
     *
     * @param title    主标题，如「碱基组成 · seq1」
     * @param subtitle 副标题，如「长度 60 bp（有效碱基 60）    GC 含量 50.00%」
     */
    public record ChartHeader(String title, String subtitle) {}

    /**
     * 摘掉图表自带的标题与副标题，并返回它们的文案。
     *
     * <p>幂等：图表本来就没标题时返回 {@code null} 文案，不会抛异常。</p>
     */
    public static ChartHeader stripHeader(JFreeChart chart) {
        if (chart == null) {
            return new ChartHeader(null, null);
        }
        String title = chart.getTitle() == null ? null : chart.getTitle().getText();
        String subtitle = null;
        for (org.jfree.chart.title.Title candidate : chart.getSubtitles()) {
            if (candidate instanceof TextTitle textTitle) {
                subtitle = textTitle.getText();
                break;
            }
        }
        // JFreeChart 1.5.6 只有 setTitle(TextTitle)，没有 Title 重载，清空要显式转型
        chart.setTitle((TextTitle) null);
        chart.clearSubtitles();
        return new ChartHeader(title, subtitle);
    }

    /**
     * 把卡头文案按深色主题样式装回图表（导出 PNG 前调用）。
     * 与 {@link #stripHeader} 成对使用：导出完要立刻再摘掉，否则屏幕上会出现双标题。
     */
    public static void applyHeader(JFreeChart chart, ChartHeader header) {
        if (chart == null || header == null) {
            return;
        }
        if (header.title() != null) {
            TextTitle title = new TextTitle(header.title(), TITLE_FONT);
            title.setPaint(TEXT_MAIN);
            chart.setTitle(title);
        }
        if (header.subtitle() != null) {
            TextTitle subtitle = new TextTitle(header.subtitle(), SUBTITLE_FONT);
            subtitle.setPaint(TEXT_DIM);
            chart.addSubtitle(subtitle);
        }
    }

    /* ==================== 图表 1：碱基组成 ==================== */

    /**
     * 单个序列的碱基组成柱状图（A/T/G/C/N 数量）。
     * 副标题给出长度与 GC 含量，一张图看完组成与结论。
     */
    public static JFreeChart baseCompositionBar(BaseComposition composition, String sequenceName) {
        DefaultCategoryDataset dataset = new DefaultCategoryDataset();
        dataset.addValue(composition.a(), "碱基数量", "A");
        dataset.addValue(composition.t(), "碱基数量", "T");
        dataset.addValue(composition.g(), "碱基数量", "G");
        dataset.addValue(composition.c(), "碱基数量", "C");
        if (composition.other() > 0) {
            dataset.addValue(composition.other(), "碱基数量", "N/其他");
        }

        JFreeChart chart = ChartFactory.createBarChart(
                "碱基组成 · " + sequenceName,
                "碱基", "数量",
                dataset, PlotOrientation.VERTICAL,
                false,  // 图例：单系列无需
                true,   // 工具提示
                false); // URL

        chart.addSubtitle(new TextTitle(String.format(
                "长度 %d bp（有效碱基 %d）    GC 含量 %.2f%%",
                composition.validTotal() + composition.other(),
                composition.validTotal(),
                composition.gcPercent()), SUBTITLE_FONT));

        CategoryPlot plot = chart.getCategoryPlot();
        // 每个类别一种颜色：匿名子类覆写 getItemPaint —— JFreeChart 里
        // "按类别着色"没有现成 API，这是官方示例中的标准做法
        plot.setRenderer(new BarRenderer() {
            @Override
            public Paint getItemPaint(int row, int column) {
                // 每次绘制都取当前色板：切换色盲配色后重绘即可生效，无需重建图表
                Paint[] palette = baseColors();
                return palette[column % palette.length];
            }
        });
        styleCategoryChart(chart, plot);
        return chart;
    }

    /* ==================== 图表 2：GC 滑窗分布 ==================== */

    /**
     * GC 含量滑窗分布折线图（GC profile）。
     * 叠加两条参考线：50% 基准虚线、窗口平均 GC 实线，
     * 让"局部偏高/偏低"一眼可判。
     */
    public static JFreeChart gcWindowLine(GcWindowProfile profile, String sequenceName) {
        XYSeries series = new XYSeries("GC 含量");
        for (int i = 0; i < profile.windowCount(); i++) {
            double gc = profile.gcPercent()[i];
            if (Double.isNaN(gc)) {
                continue; // 整窗无有效碱基：跳过该点，曲线自然断开
            }
            series.add(profile.centerPositionAt(i), gc);
        }

        JFreeChart chart = ChartFactory.createXYLineChart(
                "GC 含量沿序列分布 · " + sequenceName,
                "序列位置（bp）", "GC 含量（%）",
                new XYSeriesCollection(series),
                PlotOrientation.VERTICAL,
                false, true, false);

        chart.addSubtitle(new TextTitle(String.format(
                "窗口 %d bp，步长 %d bp，共 %d 个窗口    平均 %.2f%%    区间 %.2f%% ~ %.2f%%",
                profile.windowSize(), profile.step(), profile.windowCount(),
                profile.averageGc(), profile.minGc(), profile.maxGc()), SUBTITLE_FONT));

        XYPlot plot = chart.getXYPlot();
        plot.setBackgroundPaint(PLOT_BACKGROUND);
        plot.setDomainGridlinePaint(GRID_LINE);
        plot.setRangeGridlinePaint(GRID_LINE);
        plot.getRenderer().setSeriesStroke(0, new BasicStroke(1.8f));
        plot.getRenderer().setSeriesPaint(0, ACCENT);

        // 50% 基准线（灰色虚线）
        ValueMarker baseline = new ValueMarker(50.0, REFERENCE,
                new BasicStroke(1.0f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER,
                        6.0f, new float[]{4.0f, 4.0f}, 0.0f));
        plot.addRangeMarker(baseline);

        // 平均 GC 线（主色实线 + 文字标注）
        double average = profile.averageGc();
        if (!Double.isNaN(average)) {
            ValueMarker avgMarker = new ValueMarker(average, ACCENT, new BasicStroke(1.2f));
            avgMarker.setLabel(String.format("平均 %.2f%%", average));
            avgMarker.setLabelFont(TICK_FONT);
            avgMarker.setLabelPaint(ACCENT);
            avgMarker.setLabelAnchor(RectangleAnchor.TOP_RIGHT);
            avgMarker.setLabelTextAnchor(TextAnchor.BOTTOM_RIGHT);
            plot.addRangeMarker(avgMarker);
        }

        NumberAxis rangeAxis = (NumberAxis) plot.getRangeAxis();
        rangeAxis.setRange(0, 100);   // GC 含量固定 0~100%，多序列对比时才可比
        styleXYChart(chart, plot);
        return chart;
    }

    /* ==================== 图表 3：氨基酸组成 ==================== */

    /**
     * 翻译产物的氨基酸组成柱状图：按丰度降序排列，
     * 柱色随丰度深浅渐变，副标题给出残基总数与终止符个数。
     *
     * <p>只绘制<strong>实际出现过</strong>的残基（计数 &gt; 0）：短肽往往只用到
     * 十种左右残基，把 20 个类别全画出来会有半屏空槽，视觉上很糟；
     * 未出现的种类数由副标题的"出现 x/20 种"交代。</p>
     */
    public static JFreeChart aminoAcidBar(AminoAcidComposition composition, String sequenceName) {
        List<Character> residues = composition.residuesByFrequency().stream()
                .filter(r -> composition.count(r) > 0)
                .toList();
        DefaultCategoryDataset dataset = new DefaultCategoryDataset();
        for (char residue : residues) {
            dataset.addValue(composition.count(residue), "残基数", String.valueOf(residue));
        }

        JFreeChart chart = ChartFactory.createBarChart(
                "氨基酸组成 · " + sequenceName,
                "氨基酸（单字母编码）", "残基数量",
                dataset, PlotOrientation.VERTICAL,
                false, true, false);

        chart.addSubtitle(new TextTitle(String.format(
                "共 %d 个残基，出现 %d/20 种氨基酸，终止符 %d 个%s",
                composition.totalResidues(), composition.distinctResidues(),
                composition.stop(),
                composition.other() > 0 ? "，非标准字符 " + composition.other() + " 个" : ""),
                SUBTITLE_FONT));

        // 丰度渐变：最大值给深色，最小值给浅色
        long max = residues.isEmpty() ? 1 : composition.count(residues.get(0));
        CategoryPlot plot = chart.getCategoryPlot();
        plot.setRenderer(new BarRenderer() {
            @Override
            public Paint getItemPaint(int row, int column) {
                long value = getPlot().getDataset().getValue(row, column).longValue();
                double ratio = max <= 0 ? 0 : (double) value / max;
                return blend(AA_LOW, AA_HIGH, ratio);
            }
        });
        plot.setDomainGridlinesVisible(false);
        styleCategoryChart(chart, plot);
        return chart;
    }

    /* ==================== 图表 4：全项目 GC 对比 ==================== */

    /**
     * 所有已导入序列的 GC 含量对比柱状图（多序列横向比较）。
     * 固定 0~100% 量程并叠加 50% 基准线，便于判断 AT/GC 偏好。
     *
     * @param gcBySequence 序列名 → GC 含量（%）；按传入顺序绘制
     */
    public static JFreeChart projectGcBar(Map<String, Double> gcBySequence) {
        DefaultCategoryDataset dataset = new DefaultCategoryDataset();
        for (Map.Entry<String, Double> entry : gcBySequence.entrySet()) {
            dataset.addValue(entry.getValue(), "GC 含量", shorten(entry.getKey()));
        }

        JFreeChart chart = ChartFactory.createBarChart(
                "各序列 GC 含量对比",
                "序列", "GC 含量（%）",
                dataset, PlotOrientation.VERTICAL,
                false, true, false);

        chart.addSubtitle(new TextTitle(
                "虚线为 50% 基准：高于 50% 偏 GC，低于 50% 偏 AT（共 "
                        + gcBySequence.size() + " 条序列）", SUBTITLE_FONT));

        CategoryPlot plot = chart.getCategoryPlot();
        // 按 GC 高低着色，颜色即语义：偏 GC 冷（G 的蓝）、偏 AT 暖（T/C 的橙红族），
        // 与工具栏碱基图例、测序色谱同一套编码
        List<Double> gcValues = new ArrayList<>(gcBySequence.values());
        plot.setRenderer(new BarRenderer() {
            @Override
            public Paint getItemPaint(int row, int column) {
                double gc = gcValues.get(column % gcValues.size());
                return gc >= 50 ? COLD_GC : WARM_AT;
            }
        });
        NumberAxis rangeAxis = (NumberAxis) plot.getRangeAxis();
        rangeAxis.setRange(0, 100);
        plot.addRangeMarker(new ValueMarker(50.0, REFERENCE,
                new BasicStroke(1.0f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER,
                        6.0f, new float[]{4.0f, 4.0f}, 0.0f)));
        styleCategoryChart(chart, plot);
        return chart;
    }

    /* ==================== 私有工具 ==================== */

    /** 类目轴图表的统一样式：字体、深色底、浅色文字、网格线颜色、柱子宽度上限 */
    private static void styleCategoryChart(JFreeChart chart, CategoryPlot plot) {
        chart.setBackgroundPaint(PLOT_BACKGROUND);
        applyDarkText(chart);
        plot.setBackgroundPaint(PLOT_BACKGROUND);
        plot.setRangeGridlinePaint(GRID_LINE);
        plot.setDomainGridlinesVisible(false);
        plot.setOutlineVisible(false);

        // 类目数少时（如 4 种碱基）默认柱宽会胖得像色块，这里限宽更精致
        if (plot.getRenderer() instanceof BarRenderer barRenderer) {
            barRenderer.setMaximumBarWidth(0.09);
            barRenderer.setItemMargin(0.06);
            // JFreeChart 默认给柱子画"高光渐变 + 投影"（快照里能看到柱子上有一道亮条），
            // 深色背景下像 3D 塑料玩具。平涂 + 去投影才和设计稿的色块一致。
            barRenderer.setBarPainter(new StandardBarPainter());
            barRenderer.setShadowVisible(false);
        }

        CategoryAxis domainAxis = (CategoryAxis) plot.getDomainAxis();
        domainAxis.setTickLabelFont(TICK_FONT);
        domainAxis.setLabelFont(LABEL_FONT);
        domainAxis.setTickLabelPaint(TEXT_MAIN);
        domainAxis.setLabelPaint(TEXT_MAIN);
        domainAxis.setAxisLinePaint(TEXT_DIM);
        NumberAxis rangeAxis = (NumberAxis) plot.getRangeAxis();
        rangeAxis.setTickLabelFont(TICK_FONT);
        rangeAxis.setLabelFont(LABEL_FONT);
        rangeAxis.setTickLabelPaint(TEXT_MAIN);
        rangeAxis.setLabelPaint(TEXT_MAIN);
        rangeAxis.setAxisLinePaint(TEXT_DIM);
        rangeAxis.setStandardTickUnits(NumberAxis.createIntegerTickUnits());
    }

    /** XY 轴图表的统一样式 */
    private static void styleXYChart(JFreeChart chart, XYPlot plot) {
        chart.setBackgroundPaint(PLOT_BACKGROUND);
        applyDarkText(chart);
        plot.setOutlineVisible(false);
        plot.getDomainAxis().setTickLabelFont(TICK_FONT);
        plot.getDomainAxis().setLabelFont(LABEL_FONT);
        plot.getDomainAxis().setTickLabelPaint(TEXT_MAIN);
        plot.getDomainAxis().setLabelPaint(TEXT_MAIN);
        plot.getDomainAxis().setAxisLinePaint(TEXT_DIM);
        plot.getRangeAxis().setTickLabelFont(TICK_FONT);
        plot.getRangeAxis().setLabelFont(LABEL_FONT);
        plot.getRangeAxis().setTickLabelPaint(TEXT_MAIN);
        plot.getRangeAxis().setLabelPaint(TEXT_MAIN);
        plot.getRangeAxis().setAxisLinePaint(TEXT_DIM);
        plot.setDomainGridlinePaint(GRID_LINE);
        plot.setRangeGridlinePaint(GRID_LINE);
    }

    /**
     * 深色主题的文字适配：标题/副标题一律浅色。
     * JFreeChart 默认文字是黑色，深底上不可读，这里集中处理，
     * 新增图表时只要调用了 style*Chart 就自动生效。
     */
    private static void applyDarkText(JFreeChart chart) {
        if (chart.getTitle() != null) {
            chart.getTitle().setPaint(TEXT_MAIN);
            chart.getTitle().setFont(TITLE_FONT);
        }
        for (org.jfree.chart.title.Title subtitle : chart.getSubtitles()) {
            if (subtitle instanceof TextTitle textTitle) {
                textTitle.setPaint(TEXT_DIM);
            }
        }
    }

    /** 线性插值混色：ratio=0 取 from，ratio=1 取 to */
    private static Color blend(Color from, Color to, double ratio) {
        double r = Math.max(0, Math.min(1, ratio));
        return new Color(
                (int) (from.getRed() + (to.getRed() - from.getRed()) * r),
                (int) (from.getGreen() + (to.getGreen() - from.getGreen()) * r),
                (int) (from.getBlue() + (to.getBlue() - from.getBlue()) * r));
    }

    /** 类目标签截断：名字过长会让类目轴挤成一团 */
    private static String shorten(String name) {
        return name.length() <= 12 ? name : name.substring(0, 11) + "…";
    }
}
