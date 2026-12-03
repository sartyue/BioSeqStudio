package org.bioseqstudio.mockup;

import java.io.File;
import java.util.concurrent.CountDownLatch;

import javax.imageio.ImageIO;

import javafx.application.Platform;
import javafx.embed.swing.SwingFXUtils;
import javafx.scene.Group;
import javafx.scene.Scene;
import javafx.scene.SnapshotParameters;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.image.WritableImage;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.ArcType;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.TextAlignment;

/**
 * 「碱基组成图」四个改造方案的效果图渲染器（开发用工具，不进主程序）。
 *
 * <p>为什么要有它：口头/ASCII 描述方案，非设计背景的人读不出来差异。
 * 这里用应用同一套深色 token 与真实数据（A18 T14 G16 C12，GC 46.67%）
 * 把四个方案各画成一张 1120×250 的真尺寸图，直接看就能选。</p>
 *
 * <p>运行：{@code java -cp target\test-classes;target\classes;target\app\* org.bioseqstudio.mockup.ChartMockups}</p>
 */
public final class ChartMockups {

    private static final int W = 1120;
    private static final int H = 250;

    /* ---- 与应用一致的深色 token ---- */
    private static final Color BG = Color.web("#0e1319");
    private static final Color TEXT_MAIN = Color.web("#e8edf5");
    private static final Color TEXT_MUTED = Color.web("#98a4b6");
    private static final Color TEXT_FAINT = Color.web("#6b7788");
    private static final Color ACCENT = Color.web("#3dff8c");
    private static final Color TRACK = Color.web("#e8edf5", 0.08);

    /* ---- 四碱基色（比现版柱状图降饱和一档） ---- */
    private static final Color C_A = Color.web("#35c97a");
    private static final Color C_T = Color.web("#e8656a");
    private static final Color C_G = Color.web("#5a86f0");
    private static final Color C_C = Color.web("#f0c53a");

    private static final String[] BASE = {"A", "T", "G", "C"};
    private static final String[] NAME = {"腺嘌呤", "胸腺嘧啶", "鸟嘌呤", "胞嘧啶"};
    private static final Color[] COLOR = {C_A, C_T, C_G, C_C};
    /** 拟真数据：不用内置示例那种 15/15/15/15 的均匀值（均匀会让所有方案都显得像占位图） */
    private static final int[] COUNT = {18, 14, 16, 12};
    private static final int TOTAL = 60;

    private static final Font F_CJK = Font.font("Microsoft YaHei UI", 11.5);
    private static final Font F_LETTER = Font.font("Consolas", FontWeight.BOLD, 15);
    private static final Font F_MONO = Font.font("Consolas", 12);
    private static final Font F_MONO_SMALL = Font.font("Consolas", 10.5);
    private static final Font F_CAPTION = Font.font("Microsoft YaHei UI", 11);
    private static final Font F_BIG = Font.font("Consolas", FontWeight.BOLD, 26);

    private ChartMockups() {
    }

    public static void main(String[] args) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        Platform.startup(() -> {
            try {
                File dir = new File("docs/screenshots/mockups");
                dir.mkdirs();
                save(renderA(), new File(dir, "mockup-a-横向占比条.png"));
                save(renderB(), new File(dir, "mockup-b-环形GC甜区.png"));
                save(renderC(), new File(dir, "mockup-c-柱状改造.png"));
                save(renderD(), new File(dir, "mockup-d-多序列矩阵.png"));
            } catch (Exception e) {
                e.printStackTrace();
            } finally {
                done.countDown();
            }
        });
        done.await();
        Platform.exit();
    }

    /* ==================== 方案 A：横向占比条 ==================== */

    private static WritableImage renderA() {
        Canvas canvas = new Canvas(W, H);
        GraphicsContext g = canvas.getGraphicsContext2D();
        background(g);
        caption(g, "方案 A · 横向占比条（单条序列）", "GC 46.67%　·　长度 60 bp");

        int max = 0;
        for (int c : COUNT) {
            max = Math.max(max, c);
        }
        for (int i = 0; i < 4; i++) {
            double y = 52 + i * 42;
            dot(g, 30, y + 11, COLOR[i]);
            letter(g, 44, y + 16, BASE[i], COLOR[i]);
            plain(g, 68, y + 15, NAME[i], F_CJK, TEXT_MUTED, TextAlignment.LEFT);
            roundRect(g, 196, y + 6, 520, 9, 4.5, TRACK);
            roundRect(g, 196, y + 6, 520 * COUNT[i] / (double) max, 9, 4.5, COLOR[i]);
            mono(g, 736, y + 16, String.valueOf(COUNT[i]), F_MONO, TEXT_MAIN, TextAlignment.LEFT);
            mono(g, 820, y + 16, percent(i), F_MONO, TEXT_MUTED, TextAlignment.RIGHT);
        }

        line(g, 880, 46, 880, 204, Color.web("#e8edf5", 0.10));

        plain(g, 904, 64, "GC 含量", F_CJK, TEXT_MUTED, TextAlignment.LEFT);
        mono(g, 904, 100, "46.67%", F_BIG, ACCENT, TextAlignment.LEFT);
        gcRuler(g, 904, 124, 180);
        plain(g, 904, 176, "甜区 30–70%", F_CJK, TEXT_MUTED, TextAlignment.LEFT);
        plain(g, 904, 198, "实测 46.67% · 在甜区内", F_CJK, ACCENT, TextAlignment.LEFT);
        return snapshot(canvas);
    }

    /* ==================== 方案 B：环形 + GC 甜区 ==================== */

    private static WritableImage renderB() {
        Canvas canvas = new Canvas(W, H);
        GraphicsContext g = canvas.getGraphicsContext2D();
        background(g);
        caption(g, "方案 B · 环形占比 + GC 甜区仪表", "GC 46.67%　·　长度 60 bp");

        double cx = 150;
        double cy = 138;
        double rOut = 86;
        double start = -90;
        for (int i = 0; i < 4; i++) {
            double sweep = 360.0 * COUNT[i] / TOTAL;
            g.setFill(COLOR[i]);
            g.fillArc(cx - rOut, cy - rOut, rOut * 2, rOut * 2, start, Math.max(sweep - 3, 1), ArcType.OPEN);
            start += sweep;
        }
        g.setFill(BG);
        g.fillOval(cx - 56, cy - 56, 112, 112);
        mono(g, cx, cy - 2, "46.67%", Font.font("Consolas", FontWeight.BOLD, 22), ACCENT, TextAlignment.CENTER);
        plain(g, cx, cy + 26, "GC 含量", F_CJK, TEXT_MUTED, TextAlignment.CENTER);

        for (int i = 0; i < 4; i++) {
            double y = 54 + i * 40;
            dot(g, 296, y + 9, COLOR[i]);
            letter(g, 310, y + 14, BASE[i], COLOR[i]);
            plain(g, 334, y + 13, NAME[i], F_CJK, TEXT_MUTED, TextAlignment.LEFT);
            roundRect(g, 430, y + 5, 260, 8, 4, TRACK);
            roundRect(g, 430, y + 5, 260 * COUNT[i] / 18.0, 8, 4, COLOR[i]);
            mono(g, 706, y + 15, COUNT[i] + "  " + percent(i), F_MONO, TEXT_MAIN, TextAlignment.LEFT);
        }

        plain(g, 296, 210, "GC 甜区", F_CJK, TEXT_FAINT, TextAlignment.LEFT);
        gcRuler(g, 360, 202, 420);
        plain(g, 800, 210, "30–70% 为健康区间", F_CJK, TEXT_MUTED, TextAlignment.LEFT);
        return snapshot(canvas);
    }

    /* ==================== 方案 C：保留柱状但做正经 ==================== */

    private static WritableImage renderC() {
        Canvas canvas = new Canvas(W, H);
        GraphicsContext g = canvas.getGraphicsContext2D();
        background(g);
        caption(g, "方案 C · 保留柱状，粗改造视觉", "GC 46.67%　·　长度 60 bp　·　纵轴：碱基数量");

        double x0 = 76;
        double x1 = 1064;
        double yBase = 212;
        double yTop = 60;
        double yMax = 20;

        for (int v = 0; v <= 20; v += 5) {
            double y = yBase - v / yMax * (yBase - yTop);
            g.setStroke(Color.web("#e8edf5", v == 0 ? 0.22 : 0.07));
            g.setLineWidth(1);
            g.strokeLine(x0, y, x1, y);
            mono(g, x0 - 12, y + 4, String.valueOf(v), F_MONO_SMALL, TEXT_FAINT, TextAlignment.RIGHT);
        }

        double slot = (x1 - x0) / 4.0;
        double barW = 64;
        for (int i = 0; i < 4; i++) {
            double barX = x0 + slot * i + (slot - barW) / 2;
            double barH = COUNT[i] / yMax * (yBase - yTop);
            double top = yBase - barH;
            // 圆角顶 + 方底：先画整段圆角矩形，再用同色矩形盖住底部圆角
            roundRect(g, barX, top, barW, barH, 10, COLOR[i]);
            g.setFill(COLOR[i]);
            g.fillRect(barX, yBase - 10, barW, 10);
            mono(g, barX + barW / 2, top - 10, String.valueOf(COUNT[i]), F_MONO, TEXT_MAIN, TextAlignment.CENTER);
            letter(g, barX + barW / 2 - 4, yBase + 24, BASE[i], COLOR[i]);
        }
        return snapshot(canvas);
    }

    /* ==================== 方案 D：多序列组成矩阵 ==================== */

    private static WritableImage renderD() {
        Canvas canvas = new Canvas(W, H);
        GraphicsContext g = canvas.getGraphicsContext2D();
        background(g);
        caption(g, "方案 D · 多序列组成矩阵（选中多条时）", "6 条序列　·　每行 100% 堆叠");

        String[] names = {"seq1", "seq2", "seq3", "seq4", "seq5", "demo_long"};
        int[][] rows = {
                {15, 15, 15, 15}, {18, 14, 16, 12}, {12, 10, 20, 18},
                {16, 16, 10, 15}, {10, 12, 18, 23}, {196, 180, 182, 162}
        };

        plain(g, 24, 52, "序列", F_CJK, TEXT_FAINT, TextAlignment.LEFT);
        double lx = 300;
        for (int i = 0; i < 4; i++) {
            g.setFill(COLOR[i]);
            g.fillRoundRect(lx + i * 46, 43, 9, 9, 3, 3);
            letter(g, lx + i * 46 + 15, 52, BASE[i], TEXT_MUTED);
        }
        mono(g, 880, 52, "GC 含量", F_CJK, TEXT_FAINT, TextAlignment.LEFT);

        for (int r = 0; r < rows.length; r++) {
            double y = 74 + r * 27;
            if (r == 1) {
                roundRect(g, 16, y - 9, W - 32, 26, 8, Color.web("#3dff8c", 0.06));
            }
            mono(g, 24, y + 4, names[r], F_MONO_SMALL, TEXT_MAIN, TextAlignment.LEFT);
            int sum = 0;
            for (int v : rows[r]) {
                sum += v;
            }
            double bx = 120;
            double bw = 700;
            double used = 0;
            for (int i = 0; i < 4; i++) {
                double segW = bw * rows[r][i] / (double) sum;
                roundRect(g, bx + used, y - 6, Math.max(segW - 2, 2), 12, 4, COLOR[i]);
                used += segW;
            }
            double gc = (rows[r][2] + rows[r][3]) * 100.0 / sum;
            mono(g, 880, y + 4, String.format("%.1f%%", gc), F_MONO, TEXT_MUTED, TextAlignment.LEFT);
            roundRect(g, 980, y - 4, 60, 8, 4, TRACK);
            roundRect(g, 980, y - 4, 60 * Math.min(gc / 100, 1), 8, 4,
                    gc >= 30 && gc <= 70 ? ACCENT : C_T);
        }
        return snapshot(canvas);
    }

    /* ==================== 绘图小工具 ==================== */

    private static void background(GraphicsContext g) {
        g.setFill(new LinearGradient(0, 0, 0, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#121a26")), new Stop(1, Color.web("#0e1319"))));
        g.fillRect(0, 0, W, H);
        g.setStroke(Color.web("#e8edf5", 0.08));
        g.strokeRect(0.5, 0.5, W - 1, H - 1);
    }

    private static void caption(GraphicsContext g, String left, String right) {
        plain(g, 24, 28, left, F_CAPTION, TEXT_MUTED, TextAlignment.LEFT);
        mono(g, W - 24, 28, right, F_MONO_SMALL, TEXT_FAINT, TextAlignment.RIGHT);
    }

    /** GC 甜区刻尺：0–100%，30–70% 画成绿色区间，指针标实测值 */
    private static void gcRuler(GraphicsContext g, double x, double y, double w) {
        roundRect(g, x, y, w, 8, 4, TRACK);
        roundRect(g, x + w * 0.30, y, w * 0.40, 8, 4, Color.web("#3dff8c", 0.35));
        double px = x + w * 0.4667;
        g.setFill(ACCENT);
        g.fillPolygon(new double[]{px - 5, px + 5, px}, new double[]{y - 7, y - 7, y}, 3);
        g.setStroke(ACCENT);
        g.setLineWidth(2);
        g.strokeLine(px, y, px, y + 8);
        mono(g, x, y + 20, "0%", F_MONO_SMALL, TEXT_FAINT, TextAlignment.LEFT);
        mono(g, x + w * 0.30, y + 20, "30", F_MONO_SMALL, TEXT_FAINT, TextAlignment.CENTER);
        mono(g, x + w * 0.70, y + 20, "70", F_MONO_SMALL, TEXT_FAINT, TextAlignment.CENTER);
        mono(g, x + w, y + 20, "100%", F_MONO_SMALL, TEXT_FAINT, TextAlignment.RIGHT);
    }

    private static String percent(int i) {
        return String.format("%.1f%%", COUNT[i] * 100.0 / TOTAL);
    }

    private static void dot(GraphicsContext g, double x, double y, Color color) {
        g.setFill(color);
        g.fillOval(x - 4.5, y - 4.5, 9, 9);
    }

    private static void letter(GraphicsContext g, double x, double y, String text, Color color) {
        plain(g, x, y, text, F_LETTER, color, TextAlignment.LEFT);
    }

    private static void mono(GraphicsContext g, double x, double y, String text, Font font,
                             Color color, TextAlignment align) {
        plain(g, x, y, text, font, color, align);
    }

    private static void plain(GraphicsContext g, double x, double y, String text, Font font,
                              Color color, TextAlignment align) {
        g.setFont(font);
        g.setFill(color);
        g.setTextAlign(align);
        g.fillText(text, x, y);
        g.setTextAlign(TextAlignment.LEFT);
    }

    private static void roundRect(GraphicsContext g, double x, double y, double w, double h,
                                  double r, Color color) {
        g.setFill(color);
        g.fillRoundRect(x, y, w, h, r * 2, r * 2);
    }

    private static void line(GraphicsContext g, double x1, double y1, double x2, double y2, Color color) {
        g.setStroke(color);
        g.setLineWidth(1);
        g.strokeLine(x1, y1, x2, y2);
    }

    private static WritableImage snapshot(Canvas canvas) {
        Group root = new Group(canvas);
        new Scene(root, W, H, BG);   // 离屏 Scene：不用显示窗口也能快照
        SnapshotParameters params = new SnapshotParameters();
        params.setFill(BG);
        return canvas.snapshot(params, new WritableImage(W, H));
    }

    private static void save(WritableImage image, File file) throws Exception {
        ImageIO.write(SwingFXUtils.fromFXImage(image, null), "png", file);
        System.out.println("[mockup] " + file.getPath() + " " + (int) image.getWidth()
                + "x" + (int) image.getHeight());
    }
}
