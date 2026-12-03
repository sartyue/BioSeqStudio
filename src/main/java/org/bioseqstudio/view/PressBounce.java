package org.bioseqstudio.view;

import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.ScaleTransition;
import javafx.animation.Timeline;
import javafx.scene.Node;
import javafx.scene.input.MouseEvent;
import javafx.util.Duration;

/**
 * 按压回弹（2026-11-27 第六轮）。
 *
 * <p>按钮 / 卡片被按下时轻微内缩，松开时**先弹过 1 再落回 1**，读起来像弹簧而不是
 * 生硬的缩放归位。三步曲线：</p>
 *
 * <pre>
 *   1.000 ─┐
 *          │ 按下 70ms 内缩
 *   0.955 ─┴─┐
 *            │ 松开 120ms 冲到 1.018（过冲）
 *   1.000 ────╮──────────────────────────
 *              ╰─ 215ms 落回 1.000
 * </pre>
 *
 * <p>只改 {@code scaleX/scaleY}（transform 里的一层），不动布局，所以不会引起
 * 兄弟节点重排；鼠标按下后拖出控件也照样回弹（{@code MOUSE_EXITED} 兜底）。</p>
 */
public final class PressBounce {

    /** 默认内缩比例：1.8% 看起来"按进去了"，再深就像在缩短 */
    private static final double DEFAULT_PRESS = 0.955;

    /** 过冲：1.8% 的弹起，足够读出"回弹"又不显得抖 */
    private static final double OVERSHOOT = 1.018;

    private PressBounce() {
    }

    /** 给一个节点装上默认幅度的按压回弹 */
    public static void install(Node node) {
        install(node, DEFAULT_PRESS);
    }

    /**
     * 给一个节点装按压回弹。
     *
     * @param node       目标节点（Button / 卡片 VBox 这类可点区域）
     * @param pressScale 按下时的缩放比（0.9~1.0，越小越"深"）
     */
    public static void install(Node node, double pressScale) {
        if (node == null) {
            return;
        }

        ScaleTransition press = new ScaleTransition(Duration.millis(70), node);
        press.setToX(pressScale);
        press.setToY(pressScale);
        press.setInterpolator(Interpolator.EASE_OUT);

        // 松开：pressScale → 1.018（过冲）→ 1.000（落定）
        Timeline release = new Timeline(
                new KeyFrame(Duration.ZERO,
                        new KeyValue(node.scaleXProperty(), pressScale, Interpolator.EASE_OUT),
                        new KeyValue(node.scaleYProperty(), pressScale, Interpolator.EASE_OUT)),
                new KeyFrame(Duration.millis(120),
                        new KeyValue(node.scaleXProperty(), OVERSHOOT, Interpolator.EASE_OUT),
                        new KeyValue(node.scaleYProperty(), OVERSHOOT, Interpolator.EASE_OUT)),
                new KeyFrame(Duration.millis(215),
                        new KeyValue(node.scaleXProperty(), 1.0, Interpolator.EASE_OUT),
                        new KeyValue(node.scaleYProperty(), 1.0, Interpolator.EASE_OUT)));

        // armed：只有"真的按下过"才允许回弹。
        // 否则鼠标只是划过按钮（EXITED 也会来）就会凭空弹一下，非常出戏。
        final boolean[] armed = {false};

        node.addEventHandler(MouseEvent.MOUSE_PRESSED, e -> {
            armed[0] = true;
            release.stop();
            press.playFromStart();
        });
        node.addEventHandler(MouseEvent.MOUSE_RELEASED, e -> {
            if (!armed[0]) {
                return;
            }
            armed[0] = false;
            press.stop();
            release.playFromStart();
        });
        // 按下后拖出控件外再松手：收不到 MOUSE_RELEASED，用 EXITED 兜底回弹
        node.addEventHandler(MouseEvent.MOUSE_EXITED, e -> {
            if (!armed[0]) {
                return;
            }
            armed[0] = false;
            press.stop();
            release.playFromStart();
        });
        node.addEventHandler(MouseEvent.MOUSE_DRAGGED, e -> {
            if (armed[0] && !node.isHover()) {
                armed[0] = false;
                press.stop();
                release.playFromStart();
            }
        });
    }
}
