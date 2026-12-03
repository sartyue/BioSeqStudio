package org.bioseqstudio.app;

/**
 * 打包专用启动入口（刻意<strong>不继承</strong> {@link javafx.application.Application}）。
 *
 * <p>为什么需要这么一个"多余"的类？JavaFX 的启动器有一条硬性检查：
 * 当 main 方法所在类继承自 {@code Application} 时，JVM 会要求
 * javafx.graphics 模块被**作为模块解析**；而打包成可执行 jar/exe 后，
 * JavaFX 通常是以 classpath 形式带上的（非模块路径），此时就会抛出
 * 经典的运行期错误：</p>
 * <pre>
 * Error: JavaFX runtime components are missing, and are required to run this application
 * </pre>
 *
 * <p>绕开办法就是让"被启动的 main 类"是一个普通类：JVM 不再做上面的检查，
 * 而是直接执行我们的代码，由 {@link Main#main} 内部调用
 * {@code Application.launch()} 正常启动 JavaFX 运行时。
 * IDEA 里运行 {@code Main} 与运行 {@code Launcher} 效果完全一致。</p>
 *
 * @author yuesart
 */
public final class Launcher {

    /** 工具类：禁止实例化 */
    private Launcher() {
    }

    /** 程序入口：纯粹把控制权转交给 JavaFX 启动类 */
    public static void main(String[] args) {
        Main.main(args);
    }
}
