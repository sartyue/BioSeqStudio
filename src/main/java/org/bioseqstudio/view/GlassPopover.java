package org.bioseqstudio.view;

import javafx.geometry.Bounds;
import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.SnapshotParameters;
import javafx.scene.effect.BoxBlur;
import javafx.scene.image.ImageView;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.stage.Popup;

/**
 * 「液态玻璃」浮层：汉堡菜单的载体。
 *
 * <p>JavaFX 没有 CSS 的 {@code backdrop-filter}，所以这里用最朴素也最有效的办法
 * 做真背景模糊：把浮层<strong>将要覆盖的那块场景</strong>快照下来 → 高斯模糊
 * （{@link BoxBlur}）→ 当浮层底图，再叠一层半透明高光渐变与描边。</p>
 *
 * <p>两个实现细节（都是踩过的）：</p>
 * <ul>
 *   <li>快照视口比浮层四周各大 24px：模糊会把边缘"吸"成透明的，
 *       留出余量再把底图偏移回去，才不会出现一圈毛边；</li>
 *   <li>浮层内容自带 {@code root-pane} 样式类：Popup 是独立 Scene，
 *       拿不到主场景的查表色（-text-main 之类），必须自己带上 token 定义。</li>
 * </ul>
 *
 * <p>每打开一次只快照一次（菜单是瞬态界面），不会跟着滚动持续重绘。</p>
 */
public final class GlassPopover {

    /** 模糊半径余量：底图四周外扩这么多像素，避免边缘透明 */
    private static final double BLEED = 24;

    private final Popup popup = new Popup();

    /** 浮层容器：底层模糊图 + 上层菜单（菜单自带玻璃底色） */
    private final StackPane content = new StackPane();

    /** 菜单本体（调用方往里塞条目） */
    private final VBox menu = new VBox();

    private final ImageView backdrop = new ImageView();

    public GlassPopover() {
        menu.getStyleClass().add("popover-menu");
        menu.setFillWidth(true);

        content.getStyleClass().addAll("root-pane", "glass-popover");
        content.getChildren().addAll(backdrop, menu);
        content.setMinSize(0, 0);

        // 圆角裁剪：底图是矩形图片，不裁剪会在四个角露出直角
        Rectangle clip = new Rectangle();
        clip.setArcWidth(32);
        clip.setArcHeight(32);
        clip.widthProperty().bind(content.widthProperty());
        clip.heightProperty().bind(content.heightProperty());
        content.setClip(clip);

        popup.setAutoHide(true);
        popup.setHideOnEscape(true);
        popup.getContent().add(content);
    }

    /** 菜单内容容器（调用方每次打开前重建条目） */
    public VBox menu() {
        return menu;
    }

    /** 把浮层贴在锚点元素下方显示（自动避开屏幕右侧/底部边界） */
    public void show(Node anchor) {
        Scene scene = anchor.getScene();
        if (scene == null) {
            return;
        }
        // 继承了主场景的样式表，浮层才能用同一套 token
        if (content.getStylesheets().isEmpty()) {
            content.getStylesheets().addAll(scene.getStylesheets());
        }

        // 先按内容算尺寸（浮层宽度固定，高度随条目数）
        menu.applyCss();
        double width = 262;
        menu.resize(width - 16, menu.prefHeight(width - 16));
        menu.applyCss();
        menu.layout();
        double height = menu.prefHeight(width - 16) + 16;
        content.setPrefSize(width, height);
        content.resize(width, height);
        content.applyCss();
        content.layout();

        Bounds anchorBounds = anchor.localToScreen(anchor.getBoundsInLocal());
        if (anchorBounds == null) {
            return;
        }
        double screenRight = javafx.stage.Screen.getPrimary().getVisualBounds().getMaxX();
        double screenBottom = javafx.stage.Screen.getPrimary().getVisualBounds().getMaxY();
        double x = Math.min(anchorBounds.getMinX(), screenRight - width - 8);
        double y = anchorBounds.getMaxY() + 6;
        if (y + height > screenBottom) {
            y = Math.max(8, anchorBounds.getMinY() - height - 6);
        }

        applyBackdrop(scene, x, y, width, height);
        popup.show(scene.getWindow(), x, y);
    }

    public void hide() {
        popup.hide();
    }

    public boolean isShowing() {
        return popup.isShowing();
    }

    /**
     * 抓取浮层"下面"的场景内容并模糊成底图。
     * 视口用场景坐标，所以先把屏幕坐标换算回场景坐标。
     */
    private void applyBackdrop(Scene scene, double screenX, double screenY,
                               double width, double height) {
        Node root = scene.getRoot();
        Point2D origin = root.screenToLocal(screenX, screenY);
        if (origin == null) {
            return;
        }

        SnapshotParameters params = new SnapshotParameters();
        params.setFill(Color.TRANSPARENT);
        params.setViewport(new Rectangle2D(
                origin.getX() - BLEED, origin.getY() - BLEED,
                width + BLEED * 2, height + BLEED * 2));
        try {
            WritableImage snapshot = root.snapshot(params, null);
            backdrop.setImage(snapshot);
            backdrop.setFitWidth(width + BLEED * 2);
            backdrop.setFitHeight(height + BLEED * 2);
            backdrop.setTranslateX(-BLEED);
            backdrop.setTranslateY(-BLEED);
            backdrop.setEffect(new BoxBlur(BLEED * 0.75, BLEED * 0.75, 2));
        } catch (RuntimeException e) {
            // 快照失败（例如窗口最小化）不影响菜单可用：退化成纯半透明玻璃
            backdrop.setImage(null);
        }
    }
}
