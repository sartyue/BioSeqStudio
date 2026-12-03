package org.bioseqstudio.app;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.ptr.IntByReference;

import javafx.application.Platform;
import javafx.stage.Stage;

/**
 * Windows 10/11 深色标题栏适配。
 *
 * <p>为什么需要它：JavaFX 的 {@code Stage} 用的是系统原生窗体，标题栏由 DWM 绘制，
 * 默认跟随系统主题（浅色）。界面本身是深色的，一条白色标题栏横在顶上，
 * 截图里非常刺眼，而且没法用 CSS 管——CSS 只作用于 Scene 内部。</p>
 *
 * <p>做法：调 {@code dwmapi!DwmSetWindowAttribute} 把
 * {@code DWMWA_USE_IMMERSIVE_DARK_MODE} 置 1，然后 {@code SetWindowPos}
 * 触发一次边框重绘。属性编号在 Windows 10 20H1 前后是 20，更早的版本是 19，
 * 所以先试 20、失败再试 19。</p>
 *
 * <p><strong>降级策略</strong>：非 Windows、缺 JNA、API 不存在、窗口找不到句柄，
 * 任一环节失败都只记一条日志到 stderr 并保持系统默认外观，绝不抛异常打断启动。
 * 界面其余部分不依赖本类。</p>
 *
 * @author yuesart
 */
final class DarkTitleBar {

    /** Windows 10 20H1+ 的属性编号 */
    private static final int DWMWA_USE_IMMERSIVE_DARK_MODE = 20;

    /** Windows 10 1809 ~ 19H2 的属性编号 */
    private static final int DWMWA_USE_IMMERSIVE_DARK_MODE_LEGACY = 19;

    /** SetWindowPos 标志：不移动 / 不改尺寸 / 不改层级 / 强制重算边框 */
    private static final int SWP_NOSIZE = 0x0001;
    private static final int SWP_NOMOVE = 0x0002;
    private static final int SWP_NOZORDER = 0x0004;
    private static final int SWP_FRAMECHANGED = 0x0020;

    /** dwmapi 的最小绑定：只用到设置窗口属性这一个函数 */
    private interface DwmApi extends Library {

        DwmApi INSTANCE = Native.load("dwmapi", DwmApi.class);

        int DwmSetWindowAttribute(WinDef.HWND hwnd, int attribute,
                                  IntByReference value, int size);
    }

    private DarkTitleBar() {
    }

    /**
     * 在窗口显示之后调用（需要窗口已经创建了原生句柄）。
     *
     * <p>内部用 {@link Platform#runLater} 再推一帧，确保 {@code stage.show()}
     * 返回时原生窗口已经就绪。</p>
     *
     * @param stage 主窗口
     */
    static void apply(Stage stage) {
        if (stage == null) {
            return;
        }
        Platform.runLater(() -> applyNow(stage));
    }

    private static void applyNow(Stage stage) {
        try {
            if (!System.getProperty("os.name", "").toLowerCase().contains("win")) {
                return;
            }
            // JavaFX 不暴露 HWND：按标题查找本进程的顶层窗口。
            // 标题由 Main 设为固定值，正常启动时唯一。
            WinDef.HWND hwnd = User32.INSTANCE.FindWindow(null, stage.getTitle());
            if (hwnd == null) {
                log("未找到窗口句柄，保持系统默认标题栏");
                return;
            }

            IntByReference on = new IntByReference(1);
            int hr = DwmApi.INSTANCE.DwmSetWindowAttribute(
                    hwnd, DWMWA_USE_IMMERSIVE_DARK_MODE, on, 4);
            if (hr != 0) {
                hr = DwmApi.INSTANCE.DwmSetWindowAttribute(
                        hwnd, DWMWA_USE_IMMERSIVE_DARK_MODE_LEGACY, on, 4);
            }
            if (hr != 0) {
                log("DwmSetWindowAttribute 返回 0x" + Integer.toHexString(hr)
                        + "，当前系统可能不支持深色标题栏");
                return;
            }

            // 属性变了不会立刻重绘，推一次边框重算让标题栏颜色生效
            User32.INSTANCE.SetWindowPos(hwnd, null, 0, 0, 0, 0,
                    SWP_NOMOVE | SWP_NOSIZE | SWP_NOZORDER | SWP_FRAMECHANGED);
            log("已启用深色标题栏");

        } catch (Throwable t) {
            // 缺 JNA / 缺 dwmapi / 权限不足：全部当作"没有这个增强"处理
            log("深色标题栏不可用（" + t.getClass().getSimpleName() + ": "
                    + t.getMessage() + "），保持系统默认外观");
        }
    }

    private static void log(String message) {
        System.err.println("[DarkTitleBar] " + message);
    }
}
