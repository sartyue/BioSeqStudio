package org.bioseqstudio.app;

import java.io.File;
import java.net.URL;
import java.util.Objects;

import javax.imageio.ImageIO;

import javafx.animation.PauseTransition;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.embed.swing.SwingFXUtils;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Rectangle2D;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.scene.image.WritableImage;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.util.Duration;

/**
 * BioSeqStudio 主程序启动类。
 *
 * <p>职责单一：加载 FXML 主界面 → 挂载全局样式表 → 显示主窗口。
 * 所有界面逻辑都在 FXML / Controller 中，本类不包含任何业务代码，
 * 这也是 View 层与启动引导分离的推荐写法。</p>
 *
 * <p>运行方式：mvn javafx:run</p>
 *
 * @author yuesart
 */
public class Main extends Application {

    /*
     * 窗口尺度：这是个"三栏 + 结果 dock"的工作台界面，1100×720 塞不下，
     * 深色大面积留白会被读成"简陋"而不是"克制"。所以按屏幕工作区取比例，
     * 下限 1280×800（正常 1080p 屏幕上正好留出边距），上限 1680×1000
     * （再大就没有意义了，用户自己会最大化）。
     */
    private static final double MIN_WIDTH = 1280;
    private static final double MIN_HEIGHT = 800;
    private static final double MAX_WIDTH = 1680;
    private static final double MAX_HEIGHT = 1000;

    /**
     * JavaFX 应用入口：start() 由 launch() 在 JavaFX Application Thread 上调用。
     *
     * @param stage 主窗口（由框架创建并传入）
     */
    @Override
    public void start(Stage stage) throws Exception {
        // 1. 加载 FXML 布局；FXMLLoader 会自动实例化 fx:controller 指定的
        //    MainController，并完成 @FXML 字段注入与 initialize() 回调。
        URL fxml = Objects.requireNonNull(
                getClass().getResource("/org/bioseqstudio/view/MainWindow.fxml"),
                "找不到 FXML 资源，请检查 resources 目录布局");
        Parent root = FXMLLoader.load(fxml);

        // 2. 按屏幕工作区决定初始尺寸（留 10% 边距，夹在上下限之间）
        Rectangle2D visual = Screen.getPrimary().getVisualBounds();
        double width = clamp(visual.getWidth() * 0.90, MIN_WIDTH, MAX_WIDTH);
        double height = clamp(visual.getHeight() * 0.90, MIN_HEIGHT, MAX_HEIGHT);

        // 3. 创建场景并挂载全局样式表（「碱基荧光」设计系统）
        Scene scene = new Scene(root, width, height);
        URL css = getClass().getResource("/org/bioseqstudio/view/style.css");
        if (css != null) {
            scene.getStylesheets().add(css.toExternalForm());
        }

        // 4. 配置并显示主窗口
        stage.setTitle("BioSeqStudio — 生物序列分析工作台");
        // 应用图标：标题栏 / 任务栏 / Alt+Tab 都取自这里。
        // 注意与安装包图标是两件事——exe 的图标由 jpackage --icon 指定（packaging/icon.ico），
        // 少了这一段，窗口在任务栏上会退回 Java 默认的咖啡杯。
        URL icon = getClass().getResource("/org/bioseqstudio/app/icon.png");
        if (icon != null) {
            stage.getIcons().add(new Image(icon.toExternalForm()));
        }
        // 最小尺寸按"三栏不重叠"的下限给：左栏 180 + 中栏 620 + 右栏 250 + 分隔线
        stage.setMinWidth(1000);
        stage.setMinHeight(660);
        stage.setScene(scene);
        stage.show();

        // 5. 标题栏配色：界面是深色的，原生浅色标题栏会在顶上加一条亮带。
        //    失败时静默降级（非 Windows / 无 JNA），不影响启动。
        DarkTitleBar.apply(stage);

        // 6. 自动截图（-Dbioseq.shot=<png 路径>）：等首帧渲染完后把场景快照写成 PNG 再退出。
        //    用途是文档/答辩截图与 UI 回归对比——手工截窗口要处理前台焦点、DPI 缩放、
        //    窗口被遮挡等一堆事，程序自己快照是确定性的。不传这个参数就完全无感。
        takeScreenshotAndExit(scene);
    }

    /** 场景快照落盘后退出（只在带 -Dbioseq.shot 时生效） */
    private static void takeScreenshotAndExit(Scene scene) {
        String path = System.getProperty("bioseq.shot");
        if (path == null || path.isBlank()) {
            return;
        }
        PauseTransition delay = new PauseTransition(Duration.seconds(3));
        delay.setOnFinished(event -> {
            try {
                WritableImage image = scene.snapshot(null);
                ImageIO.write(SwingFXUtils.fromFXImage(image, null), "png", new File(path));
                System.out.println("[shot] saved " + path + " (" + (int) image.getWidth()
                        + "x" + (int) image.getHeight() + ")");
            } catch (Exception e) {
                System.err.println("[shot] failed: " + e);
            }
            Platform.exit();
        });
        delay.play();
    }

    /** 把 value 夹在 [min, max] 区间内 */
    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    /**
     * 程序入口。JDK 11+ 的 JavaFX 应用建议保留 main()，
     * 以便在没有 javafx.launcher 的环境下（如部分 IDE）也能启动。
     */
    public static void main(String[] args) {
        launch(args);
    }
}
