package org.bioseqstudio.view;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.ResourceBundle;

import org.bioseqstudio.algorithm.AlignmentResult;
import org.bioseqstudio.algorithm.AminoAcidComposition;
import org.bioseqstudio.algorithm.BaseComposition;
import org.bioseqstudio.algorithm.GcCalculator;
import org.bioseqstudio.algorithm.GcWindowCalculator;
import org.bioseqstudio.algorithm.GcWindowProfile;
import org.bioseqstudio.algorithm.MotifSearcher;
import org.bioseqstudio.algorithm.MsaResult;
import org.bioseqstudio.algorithm.Translator;
import org.bioseqstudio.io.ResultExporter;
import org.bioseqstudio.io.SequenceImporter;
import org.bioseqstudio.model.BioSequence;
import org.bioseqstudio.model.PhyloTree;
import org.bioseqstudio.service.AlignmentService;
import org.bioseqstudio.service.MsaService;
import org.bioseqstudio.service.PhylogenyService;

import org.jfree.chart.JFreeChart;
import org.jfree.chart.fx.ChartViewer;

import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.ParallelTransition;
import javafx.animation.ScaleTransition;
import javafx.animation.Timeline;
import javafx.animation.TranslateTransition;
import javafx.beans.binding.Bindings;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.Node;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.scene.control.TitledPane;
import javafx.scene.control.Tooltip;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.SVGPath;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import javafx.util.Duration;

/**
 * 主界面控制器。
 *
 * <p>职责边界：只做"事件转发 + 界面状态维护"——
 * 解析在 {@link SequenceImporter}（IO 层），统计在 {@link GcCalculator}、
 * 翻译在 {@link Translator}（算法层），耗时比对/建树/多序列比在
 * {@link org.bioseqstudio.service.AlignmentService}、
 * {@link org.bioseqstudio.service.PhylogenyService} 与
 * {@link org.bioseqstudio.service.MsaService}（Service 层后台线程），
 * 树的绘制在 {@link TreeCanvas}（视图层）。
 * 轻量操作同步执行，O(n×m) 的比对与建树走后台线程避免冻结 UI。</p>
 *
 * @author yuesart
 */
public class MainController implements Initializable {

    /* ==================== FXML 注入的视图节点 ==================== */

    /** 根容器（动效挂载点：启动淡入作用在整棵场景树上） */
    @FXML private BorderPane rootPane;

    /** 左侧：项目资源树（文件 → 序列） */
    @FXML private TreeView<String> sequenceTreeView;

    /** 中央标签页 1：序列四色视图（ATGC 逐碱基着色，见 SequenceTextView） */
    @FXML private SequenceTextView sequenceTextView;

    /** Tab1 搜索栏（Ctrl+F 呼出）：输入框 / 命中计数 / 上下导航与关闭按钮（FXML onAction 绑定） */
    @FXML private HBox searchBar;
    @FXML private TextField searchField;
    @FXML private Label searchCountLabel;

    /** 当前搜索命中区间列表与导航游标（-1 表示尚未导航） */
    private List<int[]> searchHits = List.of();
    private int searchCursor = -1;

    /** 中下部：运行日志区（默认折叠在 logPane 里，点击标题条展开） */
    @FXML private TextArea logArea;

    /** 底部日志条容器 / 折叠后的单行摘要 / 展开箭头 */
    @FXML private VBox logPane;
    /** 色盲友好配色是否开启（原 MenuBar 的 CheckMenuItem 状态位，菜单栏删除后独立存放） */
    private boolean colorblindSafe;

    /** 状态栏左侧的「日志」开关：日志块的唯一入口 */
    @FXML private Button logToggleButton;

    /** 视图菜单里的两个开关（与日志条 / 配色保持同步，避免菜单与实际状态脱节） */

    /** 中央 Tab1 的空态引导卡：序列仓库为空时显示，导入或载入示例后隐藏 */
    @FXML private VBox welcomePane;

    /** 中央：分析视图 TabPane（翻译结果等动态标签页挂在这里） */
    @FXML private TabPane analysisTabPane;

    /** 固定标签页"进化树"及其内容容器（建树结果渲染处） */
    @FXML private Tab treeTab;
    @FXML private StackPane treeContainer;

    /** 固定标签页"统计图表"（Tab 引用，便于切到该页） */
    @FXML private Tab chartTab;

    /** 固定标签页"统计图表"：图表类型选择器 + 图表容器 + 无数据占位提示 */
    @FXML private ComboBox<String> chartTypeCombo;
    /** 图表卡头行（标题 / 类型下拉 / 导出）：空态时整行收起，避免与页签名重复 */
    @FXML private HBox chartToolbar;
    @FXML private StackPane chartContainer;
    @FXML private Label chartPlaceholder;

    /** 图表卡片头（标题/副标题由 JavaFX 渲染，图内不再自绘） */
    @FXML private Label chartCardTitle;
    @FXML private Label chartCardSubtitle;

    /** 当前显示的图表对象（导出 PNG 时用）与其卡头文案 */
    private JFreeChart displayedChart;
    private BioChartBuilder.ChartHeader chartHeader;

    /** 底部状态栏：状态文本 / 进度条 / 序列计数 */
    @FXML private Label statusLabel;
    @FXML private javafx.scene.control.ProgressBar progressBar;
    @FXML private Label seqCountLabel;

    /** 工具栏按钮（未选中序列时禁用） */
    @FXML private Button translateButton;
    @FXML private Button gcButton;
    @FXML private Button alignButton;
    @FXML private Button treeButton;

    /* ==================== 「工作台」改版新增节点（2026-11-27） ==================== */

    /** 顶部品牌条：应用图标与全局搜索框（Ctrl+K 聚焦） */
    @FXML private ImageView brandLogo;
    @FXML private TextField brandSearchField;

    /**
     * 底部结果 dock。
     *
     * <p>与主编辑区 {@code analysisTabPane} 的分工：编辑器放"过程"（序列文本、
     * 翻译/比对等文本结果），dock 放"产出"（统计图表、进化树）。两者分开后，
     * 图表能横着铺满下半屏，序列视图也不会被图表标签挤走。</p>
     */
    @FXML private TabPane resultTabPane;
    
    @FXML private Button dockExportButton;

    /** 右侧属性面板：当前序列信息（P1-1） */
    @FXML private Label infoNameLabel;
    @FXML private Label infoTypeLabel;
    @FXML private Label infoLengthLabel;
    @FXML private Label infoGcLabel;
    @FXML private Label infoSourceLabel;

    // 右栏的「碱基组成」「操作提示」两张卡已删：前者与 dock 里的组成图完全重复，
    // 后者是三条常驻说明书——占着一屏里最贵的位置讲废话。

    /* ============ 第五轮改版：汉堡菜单 / 侧边栏 / 锚点 / 玻璃（2026-11-27） ============ */

    /** 品牌条上的汉堡菜单按钮与侧边栏折叠按钮 */
    @FXML private Button hamburgerButton;
    @FXML private Button sidebarToggleButton;
    @FXML private javafx.scene.shape.SVGPath sidebarToggleIcon;

    /** 视图菜单里的两个开关（与汉堡菜单同一份状态，双向同步） */

    /** 左栏（可折叠）与其折叠后的窄轨道 */
    @FXML private javafx.scene.control.TitledPane sidebarPane;

    /** 三栏 SplitPane（折叠侧边栏时要换第 0 项）与右栏内容容器（锚点滚动要算高度） */
    @FXML private javafx.scene.control.SplitPane mainSplit;
    @FXML private VBox rightPanel;

    /** 右栏（只剩「当前序列」一张卡，不再需要锚点导航——一条纵向信息不需要目录） */
    @FXML private ScrollPane rightScroll;
    @FXML private VBox cardSequence;

    /** 汉堡菜单浮层（懒建：没点过就不占资源） */
    private GlassPopover menuPopover;

    /** 侧边栏折叠后的窄轨道（懒建） */
    private Node sidebarRail;

    /** 侧边栏是否已折叠 */
    private boolean sidebarCollapsed;

    /** 折叠前的分隔线位置，展开时还原（用户拖过的宽度不能丢） */
    private double[] savedDividers = {0.15, 0.79};

    /** 液态玻璃是否开启（默认开：这是本轮要的观感） */
    private boolean glassEnabled = true;

    /* ==================== 应用状态 ==================== */

    /**
     * 序列仓库：资源树叶子节点的显示标签 → 领域对象。
     * LinkedHashMap 保持导入顺序；后续可升级为 ObservableList + 监听刷新。
     */
    private final Map<String, BioSequence> sequenceStore = new LinkedHashMap<>();

    /** 双序列比对后台服务（一次一个，运行中禁止重复启动） */
    private AlignmentService alignmentService;

    /** 进化树构建后台服务（一次一个，运行中禁止重复启动） */
    private PhylogenyService phylogenyService;

    /** 多序列比对后台服务（一次一个，运行中禁止重复启动） */
    private MsaService msaService;

    /**
     * 统计图表的 JavaFX 承载控件（JFreeChart-FX）。
     * 只创建一次并复用：切换图表类型时调 {@code setChart()} 换内容，
     * 而不是重建节点——避免频繁创建 ChartCanvas 造成内存抖动。
     */
    private final ChartViewer chartViewer = new ChartViewer();

    /** 碱基组成的新画法（占比条 / 多序列矩阵），与 chartViewer 互斥占用 chartContainer */
    private final CompositionView compositionView = new CompositionView();

    /** 统计图表当前对应的序列（null 表示尚未选择，图表区显示占位提示） */
    private BioSequence chartSequence;

    /** 最近一次建树的 Newick 字符串（未建树时为 null，导出菜单据此提示） */
    private String lastNewick;

    /**
     * 可导出结果：动态标签页把自己的"导出载荷"挂在 {@code Tab.setUserData()} 上，
     * 于是"导出当前分析结果"只需读当前选中标签的 userData——
     * 界面层不必维护"哪个标签对应哪种导出逻辑"的映射表，
     * 新增结果类型时只要多挂一次载荷（开闭原则）。
     *
     * @param title     导出对话框标题（如 "多序列比对结果"）
     * @param baseName  建议文件名（不含扩展名）
     * @param extension 扩展名（含点）
     * @param content   要写入的文本
     */
    private record ExportableResult(String title, String baseName,
                                    String extension, String content) {

        /** 建议的完整文件名（自动补扩展名） */
        String suggestedFileName() {
            return ResultExporter.suggestFileName(baseName, extension);
        }
    }

    /* ============ 图表类型（界面下拉项与构建逻辑的映射） ============ */

    /**
     * 可用图表类型。用枚举而不是裸字符串，好处是"选项 → 构建逻辑"
     * 的映射集中在 switch 里，新增图表只改枚举与一处 case。
     */
    public enum ChartType {

        /** 单个序列的 A/T/G/C/N 组成柱状图 */
        BASE_COMPOSITION("碱基组成（占比条 / 矩阵）"),

        /** 单个序列的 GC 含量滑窗分布折线图（GC profile） */
        GC_WINDOW("GC 滑窗分布（折线图）"),

        /** 单个序列翻译产物的氨基酸组成柱状图 */
        AMINO_ACID("氨基酸组成（翻译产物）"),

        /** 所有已导入序列的 GC 含量对比柱状图 */
        PROJECT_GC("全项目 GC 含量对比");

        private final String label;

        ChartType(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }

        /** 由界面显示文本反查枚举（下拉框存的是 label） */
        public static ChartType fromLabel(String label) {
            for (ChartType type : values()) {
                if (type.label.equals(label)) {
                    return type;
                }
            }
            return BASE_COMPOSITION;
        }

        /** 该图表是否需要 DNA 序列（氨基酸组成需要翻译，故要求 DNA） */
        public boolean requiresDna() {
            return this == GC_WINDOW || this == AMINO_ACID;
        }
    }

    /* ==================== 初始化 ==================== */

    /** 全局样式表路径：弹窗（独立 Scene）与主界面共用同一套设计系统 */
    private static final String APP_CSS =
            MainController.class.getResource("/org/bioseqstudio/view/style.css")
                    .toExternalForm();

    /**
     * FXMLLoader 注入完成后自动回调：
     * 初始化空资源树、绑定按钮禁用状态、挂树选中监听、注册动效。
     */
    @Override
    public void initialize(URL location, ResourceBundle resources) {
        // 1. 空资源树（导入后动态挂载：文件节点 → 序列叶子）
        TreeItem<String> root = new TreeItem<>("项目资源");
        root.setExpanded(true);
        sequenceTreeView.setRoot(root);

        // 2. 资源树支持多选：比对 / 多序列比对 / 建树直接吃"树上选中的序列"，
        //    不再弹一个"请再勾选一遍"的对话框（Ctrl 点选、Shift 连选均可用）
        // 树上只印名字：节点 value 是"名称  60 bp"（同时充当仓库 key，不能改），
        // 但每一行都拖一个长度后缀只是噪音——长度在右栏和序列头都写着。
        sequenceTreeView.setCellFactory(view -> new javafx.scene.control.TreeCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null
                        : item.replaceAll("\\s+\\d+\\s+(bp|aa)$", ""));
            }
        });
        sequenceTreeView.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        var selection = sequenceTreeView.getSelectionModel().getSelectedItems();

        // 3. 按钮禁用绑定（MVVM 思想）：按"选中条数够不够"分别置灰——
        //    选中 1 条时"建树"是灰的，本身就是对"这里还需要多选"的提示
        translateButton.disableProperty().bind(Bindings.createBooleanBinding(
                () -> selectedSequences().isEmpty(), selection));
        gcButton.disableProperty().bind(Bindings.createBooleanBinding(
                () -> selectedSequences().isEmpty(), selection));
        alignButton.disableProperty().bind(Bindings.createBooleanBinding(
                () -> selectedSequences().size() < 2, selection));
        treeButton.disableProperty().bind(Bindings.createBooleanBinding(
                () -> selectedSequences().size() < 3, selection));

        // 4. 树选中监听：选中"序列叶子"则回显到序列文本区，并刷新统计图表
        sequenceTreeView.getSelectionModel().selectedItemProperty()
                .addListener((obs, oldItem, newItem) -> {
                    if (newItem == null) {
                        return;
                    }
                    BioSequence selected = sequenceStore.get(newItem.getValue());
                    if (selected != null) {
                        showSequence(selected);
                        // 图表跟随选中序列刷新（与序列文本区同一数据源，天然一致）
                        chartSequence = selected;
                        refreshChart();
                    } else {
                        // 选中的是文件/根节点：多选场景下可能同时还选着序列，
                        // 此时保持第一条序列的显示，不要把视图清空
                        List<BioSequence> picked = selectedSequences();
                        if (picked.isEmpty()) {
                            sequenceTextView.clear();
                            setStatus("当前选中：" + newItem.getValue() + "（请展开选择具体序列）");
                        } else {
                            showSequence(picked.get(0));
                            chartSequence = picked.get(0);
                            refreshChart();
                        }
                    }
                    updateSelectionStatus();
                });

        // 统计图表：填充图表类型下拉框，切换时重建图表
        for (ChartType type : ChartType.values()) {
            chartTypeCombo.getItems().add(type.getLabel());
        }
        chartTypeCombo.getSelectionModel().select(ChartType.BASE_COMPOSITION.getLabel());
        chartTypeCombo.getSelectionModel().selectedItemProperty()
                .addListener((obs, oldValue, newValue) -> {
                    if (newValue != null) {
                        refreshChart();
                    }
                });

        // 单页签时折叠页签条：只有一个"序列文本"时，那条 40px 的页签头不提供任何
        // 选择，纯粹是顶部多出来的一层装饰。加了分析结果（翻译/比对）就自动展开。
        applySoloTabState();
        analysisTabPane.getTabs().addListener(
                (javafx.collections.ListChangeListener<Tab>) c -> applySoloTabState());
        // 序列查找（Ctrl+F）：输入即搜（支持 IUPAC 简并码），Enter/▼ 下一个，
        // Esc 关闭。挂在 rootPane 的事件过滤器上，全局生效（过滤阶段先于子控件处理）。
        searchField.textProperty().addListener((obs, oldValue, newValue) -> runSearch());
        rootPane.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (!e.isControlDown()) {
                if (e.getCode() == KeyCode.ESCAPE && searchBar.isVisible()) {
                    onSearchClose();
                    e.consume();
                }
                return;
            }
            switch (e.getCode()) {
                case F -> {
                    openSearchBar();
                    e.consume();
                }
                case K -> {
                    // 聚焦品牌条里的全局搜索（输完回车即按 motif 搜索当前序列）
                    brandSearchField.requestFocus();
                    brandSearchField.selectAll();
                    e.consume();
                }
                case D -> {
                    if (e.isShiftDown()) {
                        // 答辩演示时不必再去找数据文件
                        handleLoadDemo();
                        e.consume();
                    }
                }
                // 以下四条原来由 MenuBar 的 accelerator 提供。菜单栏收进汉堡之后，
                // MenuItem 不在场景里，accelerator 不再注册——必须在这里重新绑定，
                // 否则 Ctrl+O / Ctrl+T / Ctrl+S / Ctrl+Q 会静默失效。
                case O -> {
                    handleImportFasta();
                    e.consume();
                }
                case T -> {
                    handleTranslate();
                    e.consume();
                }
                case S -> {
                    handleExportCurrentResult();
                    e.consume();
                }
                case Q -> {
                    handleExit();
                    e.consume();
                }
                case L -> {
                    setLogVisible(!logPane.isVisible());
                    e.consume();
                }
                default -> {
                    // 其余组合键交给控件自己处理
                }
            }
        });

        refreshCount();
        updateWelcomeState();

        // 品牌条 logo：从 classpath 注入（FXML 里的相对路径打包成 jar 后不稳）
        URL logo = MainController.class.getResource("/org/bioseqstudio/app/icon.png");
        if (logo != null) {
            brandLogo.setImage(new Image(logo.toExternalForm(), 20, 20, true, true));
        }

        // 进度条只在任务运行时占位。以前 progress=0 的进度条常驻状态栏，
        // 视觉上就是底栏多画了一条横线；现在跟着 progress 属性自动显隐，
        // 六个 bind/unbind 调用点一行都不用改。
        progressBar.progressProperty().addListener((obs, oldValue, newValue) -> {
            boolean running = newValue != null
                    && (newValue.doubleValue() < 0 || newValue.doubleValue() > 0);
            progressBar.setVisible(running);
            progressBar.setManaged(running);
        });

        // 资源树右键菜单：重命名 / 导出此序列 / 移除（以前树是只读的，导入错了删不掉）
        attachSequenceContextMenu();

        // 图表右键菜单补一条"带标题的导出"：原生 Export As 导的是屏幕这块画布，
        // 而标题现在归 JavaFX 卡头管，画布里没有——两条路各管一件事，摆在菜单里让人自选
        if (chartViewer.getContextMenu() != null) {
            MenuItem exportChartItem = new MenuItem("导出 PNG（含标题）…");
            exportChartItem.setOnAction(event -> exportChartPng());
            chartViewer.getContextMenu().getItems().add(0, exportChartItem);
        }

        // 日志条标题是 HBox（不是 Button），默认不进 Tab 焦点链；显式打开，
        // 让不用鼠标的人也能用 Enter / 空格展开收起。

        // 「液态玻璃 / 汉堡菜单 / 侧边栏 / 锚点 / 卡片微交互」（2026-11-27 第五轮）
        // 启动时 dock 里没有图：卡头行先收起（页签已经写着"统计图表"，
        // 卡头再写一遍是同一句话说两次）。第一次出图时 showChart 会把它打开。
        chartToolbar.setVisible(false);
        chartToolbar.setManaged(false);

        initGlassLook();
        initSidebarToggle();
        initCardMicroInteractions();
        initPressFeedback();

        setStatus("就绪");
        appendLog("BioSeqStudio 初始化完成，序列仓库为空");

        // 演示模式：启动参数带 -Dbioseq.demo=1（或 =true）时自动载入内置示例数据。
        // 答辩/录屏场景省掉"先点一下载入示例"这一步；正常启动完全不受影响。
        // 注意 Boolean.getBoolean 只认 "true"，"1" 会被当成 false —— 这里两种都收。
        String demoFlag = System.getProperty("bioseq.demo", "");
        if ("true".equalsIgnoreCase(demoFlag) || "1".equals(demoFlag)) {
            javafx.application.Platform.runLater(this::handleLoadDemo);
        }

        // 5. 动效注册：initialize 时节点还没进 Scene，挂 scene 监听，
        //    窗口真正显示的那一刻播放入场淡入（一次性，不循环）
        rootPane.sceneProperty().addListener((obs, oldScene, newScene) -> {
            if (newScene != null) {
                playStartupFade();
            }
        });

        // 6. 动效注册：切换标签页时内容轻淡入，给"页面已就位"的即时反馈
        analysisTabPane.getSelectionModel().selectedItemProperty()
                .addListener((obs, oldTab, newTab) -> {
                    if (newTab != null && newTab.getContent() != null) {
                        playContentFade(newTab.getContent());
                    }
                });
    }

    /* ==================== 动效（克制使用，只回答用户动作） ==================== */

    /**
     * 启动淡入：窗口显示时整棵场景树从透明到不透明。
     * 只播一次（scene 只会设置一次），280ms，不位移不缩放。
     */
    private void playStartupFade() {
        rootPane.setOpacity(0);
        FadeTransition fade = new FadeTransition(Duration.millis(280), rootPane);
        fade.setFromValue(0);
        fade.setToValue(1);
        fade.play();
    }

    /**
     * 标签页切换反馈：内容从 35% 透明度淡入（130ms）。
     * 刻意不做位移——切换是高频操作，动效只确认"已就位"，不抢注意力。
     */
    private void playContentFade(Node content) {
        FadeTransition fade = new FadeTransition(Duration.millis(130), content);
        fade.setFromValue(0.35);
        fade.setToValue(1);
        fade.play();
    }

    /**
     * 新分析结果标签页的浮现：淡入 + 8px 上移（180ms，ease-out）。
     * 回答的动作是"结果算完了、新页面出现了"，比普通切换更醒目一档。
     * 动效失败不该牺牲功能：包 try/catch，异常时内容照常显示。
     */
    private void playResultReveal(Tab tab) {
        Node content = tab.getContent();
        if (content == null) {
            return;
        }
        try {
            content.setOpacity(0);
            content.setTranslateY(8);
            FadeTransition fade = new FadeTransition(Duration.millis(180), content);
            fade.setFromValue(0);
            fade.setToValue(1);
            TranslateTransition slide = new TranslateTransition(Duration.millis(180), content);
            slide.setFromY(8);
            slide.setToY(0);
            ParallelTransition reveal = new ParallelTransition(fade, slide);
            reveal.setInterpolator(Interpolator.EASE_OUT);
            reveal.play();
        } catch (Exception ex) {
            content.setOpacity(1);
            content.setTranslateY(0);
        }
    }

    /**
     * 进化树"生长"揭示（本应用的标志性动效）：
     * 用一个从 0 宽度展开到全宽的矩形裁剪，让树从树干向叶子
     * 沿谱系图的横向"长"出来，与建树的时间/距离方向一致。
     * 展开完成后移除裁剪；任何异常都直接还原为完整显示。
     */
    private void playTreeGrow(TreeCanvas canvas) {
        try {
            Rectangle reveal = new Rectangle(0, canvas.getHeight());
            canvas.setClip(reveal);
            Timeline grow = new Timeline(new KeyFrame(Duration.millis(650),
                    new KeyValue(reveal.widthProperty(), canvas.getWidth(),
                            Interpolator.EASE_OUT)));
            grow.setOnFinished(e -> canvas.setClip(null));
            grow.play();
        } catch (Exception ex) {
            canvas.setClip(null);
        }
    }

    /** 给弹窗挂上全局样式（Dialog 是独立 Scene，不会自动继承主窗口样式表） */
    private void styleDialog(Dialog<?> dialog) {
        dialog.getDialogPane().getStylesheets().add(APP_CSS);
    }

    /* ==================== 文件菜单 ==================== */

    /** 文件 → 导入 FASTA：选择文件 → 解析 → 挂资源树 */
    @FXML
    private void handleImportFasta() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("导入 FASTA 文件");
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("FASTA 序列文件", "*.fasta", "*.fa", "*.fna"));
        importFile(chooser, "fasta");
    }

    /** 文件 → 导入 GenBank：选择文件 → 解析 → 挂资源树 */
    @FXML
    private void handleImportGenbank() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("导入 GenBank 文件");
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("GenBank 序列文件", "*.gb", "*.gbk", "*.genbank"));
        importFile(chooser, "genbank");
    }

    /**
     * 导入流程的公共实现：选文件 → 调 IO 层解析 → 更新树/仓库/状态栏。
     * 两种格式只有"解析入口"和"文件过滤器"不同，抽成一个私有方法避免重复。
     */
    private void importFile(FileChooser chooser, String format) {
        File file = chooser.showOpenDialog(getStage());
        if (file == null) {
            return; // 用户取消选择
        }

        try {
            // IO 层：BioJava 解析为领域模型
            List<BioSequence> sequences = "genbank".equals(format)
                    ? SequenceImporter.importGenbank(file.toPath())
                    : SequenceImporter.importFasta(file.toPath());

            if (sequences.isEmpty()) {
                showWarning("导入结果为空", "文件中未解析到任何序列：" + file.getName());
                return;
            }

            // 挂资源树：文件节点 → 序列叶子（标签 = 名称 + 长度单位）
            TreeItem<String> fileNode = addSequenceGroup(file.getName(), sequences);
            if (fileNode == null) {
                return;
            }

            // 若当前看的是"全项目 GC 对比"，导入后图表随之更新
            if (ChartType.fromLabel(chartTypeCombo.getValue()) == ChartType.PROJECT_GC) {
                refreshChart();
            }

            setStatus(String.format("已导入 %s：%d 条序列（%s）",
                    file.getName(), sequences.size(),
                    sequences.get(0).getType().getLabel()));
            appendLog("导入成功：" + file.getAbsolutePath() + "，共 " + sequences.size() + " 条序列");

        } catch (Exception e) {
            // IO 层任何异常统一在这里兜底：提示用户 + 写日志，不让程序崩溃
            appendLog("导入失败：" + file.getName() + " — " + e);
            showError("导入失败", "解析文件时出错：\n\n" + e.getMessage());
            setStatus("导入失败：" + file.getName());
        }
    }

    /**
     * 把一组序列挂到资源树：文件/数据集节点 → 序列叶子。
     *
     * <p>导入文件与载入示例共用这一段——两者的差别只在"序列从哪来"，
     * 挂树、入仓库、刷新计数、切换空态的逻辑完全相同，抽出来避免两处漂移。</p>
     *
     * @param groupName 树上显示的父节点名（文件名 / "内置示例"）
     * @param sequences 已解析好的序列
     * @return 新建的父节点（序列全为空时返回 null）
     */
    private TreeItem<String> addSequenceGroup(String groupName, List<BioSequence> sequences) {
        if (sequences == null || sequences.isEmpty()) {
            return null;
        }
        TreeItem<String> groupNode = new TreeItem<>(groupName);
        for (BioSequence seq : sequences) {
            String label = seq.getDisplayLabel();
            sequenceStore.put(label, seq);
            groupNode.getChildren().add(new TreeItem<>(label));
        }
        groupNode.setExpanded(true);
        sequenceTreeView.getRoot().getChildren().add(groupNode);
        refreshCount();
        updateWelcomeState();
        return groupNode;
    }

    /**
     * 空态引导卡 → 载入内置示例数据（{@code resources/org/bioseqstudio/samples/demo.fasta}）。
     *
     * <p>答辩/首次使用的场景：评委不想先去找一个 FASTA 文件，只想看看这软件能干什么。
     * 示例含 5 条 60bp 同源序列（可直接演示 MSA 与建树）和 1 条 720bp 序列
     * （GC 从低到高的三段结构，用于演示滑窗曲线）。</p>
     */
    @FXML
    private void handleLoadDemo() {
        try (InputStream in = getClass().getResourceAsStream(
                "/org/bioseqstudio/samples/demo.fasta")) {
            if (in == null) {
                showError("示例数据缺失",
                        "安装包中没有找到内置示例（demo.fasta）。\n请改用「导入 FASTA 文件」加载自己的数据。");
                return;
            }
            List<BioSequence> sequences = SequenceImporter.importFasta(
                    new InputStreamReader(in, StandardCharsets.UTF_8), "内置示例 demo.fasta");
            TreeItem<String> group = addSequenceGroup("内置示例", sequences);
            if (group == null) {
                showWarning("示例数据为空", "内置示例中没有解析到序列。");
                return;
            }

            // 直接选中第一条并回显：用户按下按钮就能看到四色序列，不需要再点一次树。
            // 必须延后一帧：树刚挂上新节点时，"选中项 → 展开后的行号"映射还没重建，
            // 立刻 select 会落到别的行（实测会跳到最后一组序列上）。
            TreeItem<String> first = group.getChildren().get(0);
            javafx.application.Platform.runLater(
                    () -> sequenceTreeView.getSelectionModel().select(first));

            setStatus(String.format("已载入 %d 条示例序列",
                    sequences.size()));
            appendLog("已载入内置示例：" + sequences.size() + " 条序列（demo.fasta）");

        } catch (Exception e) {
            appendLog("载入示例失败 — " + e);
            showError("载入示例失败", "读取内置示例时出错：\n\n" + e.getMessage());
        }
    }

    /** 展开 / 收起底部日志条（点击标题条或按 Enter 触发；展开时滚到最新一行） */
    @FXML
    private void toggleLog() {
        setLogVisible(!logPane.isVisible());
    }


    /**
     * 日志条显隐的唯一出口：标题条与菜单项两个入口共用，
     * 顺手同步菜单勾选状态与箭头方向，避免"菜单勾上了但日志还是收起的"。
     */
    private void setLogVisible(boolean show) {
        logPane.setVisible(show);
        logPane.setManaged(show);
        if (logToggleButton != null) {
            if (show) {
                if (!logToggleButton.getStyleClass().contains("active")) {
                    logToggleButton.getStyleClass().add("active");
                }
            } else {
                logToggleButton.getStyleClass().remove("active");
            }
        }
        if (show) {
            logArea.setScrollTop(Double.MAX_VALUE);
        }
    }

    /**
     * 视图 → 色盲友好配色。
     *
     * <p>做法是给根节点加一个 styleClass，由 style.css 里的
     * {@code .root-pane.colorblind-safe} 覆盖 -base-* 查表色——
     * 序列视图与工具栏图例都会自动重绘，不必逐个节点改颜色。
     * 统计图表用的是 AWT Color（CSS 管不到），所以同步 BioChartBuilder 的开关后重绘一次。</p>
     */
    @FXML
    private void toggleColorblindSafe() {
        boolean on = !colorblindSafe;
        colorblindSafe = on;
        rootPane.getStyleClass().remove("colorblind-safe");
        if (on) {
            rootPane.getStyleClass().add("colorblind-safe");
        }
        BioChartBuilder.setColorblindSafe(on);
        if (chartSequence != null) {
            refreshChart();
        }
        appendLog(on
                ? "已切换到色盲友好配色（A 天蓝 / T 橙 / G 蓝绿 / C 紫红）"
                : "已恢复默认碱基配色（A 绿 / T 红 / G 蓝 / C 黄）");
    }

    /** 空态与数据态的切换：仓库为空才显示欢迎卡片 */
    private void updateWelcomeState() {
        boolean empty = sequenceStore.isEmpty();
        welcomePane.setVisible(empty);
        welcomePane.setManaged(empty);
        if (empty) {
            // 序列全部移除后，右栏不能还留着上一条序列的统计（那是过期数据）
            clearSequenceInfo();
        }
    }

    /** 文件 → 退出 */
    @FXML
    private void handleExit() {
        appendLog("用户退出程序");
        javafx.application.Platform.exit();
    }

    /* ==================== 文件 → 导出 ==================== */

    /**
     * 导出当前标签页的分析结果（翻译 / 双序列比对 / 多序列比对 / 进化树）。
     *
     * <p>实现要点：结果内容早在生成时就随标签页挂好了（见
     * {@link #attachExportResult}），这里只负责"取载荷 → 选路径 → 写文件"，
     * 因此新增一种分析结果无需改动本方法。</p>
     */
    @FXML
    private void handleExportCurrentResult() {
        exportTab(analysisTabPane.getSelectionModel().getSelectedItem());
    }

    /** 结果 dock 的「导出」按钮：图表 → PNG（含标题），其余 → 文本结果 */
    @FXML
    private void handleExportDockResult() {
        Tab tab = resultTabPane.getSelectionModel().getSelectedItem();
        if (tab == chartTab) {
            exportChartPng();
            return;
        }
        exportTab(tab);
    }

    /**
     * 导出统计图表为 PNG（1600×900，约等于 2 倍图，插进文档不虚）。
     *
     * <p>屏幕上的标题是 JavaFX 卡头渲染的，图里本来没有标题——所以导出前把
     * 标题/副标题按深色样式装回图表对象，写完立刻再摘掉（{@code finally}），
     * 否则屏幕上会冒出"双标题"。图片一旦离开界面就没有卡头了，必须自带说明。</p>
     */
    private void exportChartPng() {
        // 组成图是 JavaFX 节点（不是 JFreeChart），走节点快照导出
        if (chartContainer.getChildren().contains(compositionView)) {
            exportCompositionPng();
            return;
        }
        if (displayedChart == null) {
            showWarning("暂无可导出的图表",
                    "请先在左侧序列库中选择一条序列，让统计图表显示出内容后再导出。");
            return;
        }
        Path target = chooseSaveTarget("导出统计图表（PNG）",
                ResultExporter.suggestFileName("chart", ".png"), "PNG 图片", "*.png");
        if (target == null) {
            return; // 用户取消
        }
        try {
            BioChartBuilder.applyHeader(displayedChart, chartHeader);
            java.awt.image.BufferedImage image = displayedChart.createBufferedImage(1600, 900);
            javax.imageio.ImageIO.write(image, "png", target.toFile());
            setStatus("已导出图表：" + target.getFileName());
            appendLog("导出图表成功（1600×900 PNG）：" + target.toAbsolutePath());
        } catch (IOException e) {
            appendLog("导出图表失败：" + target + " — " + e);
            showError("导出失败", "写入 PNG 时出错：\n\n" + e.getMessage());
        } finally {
            // 回到"屏幕上只有卡头"的状态
            BioChartBuilder.stripHeader(displayedChart);
        }
    }

    /**
     * 导出一个标签页挂在 userData 上的结果载荷。
     *
     * <p>编辑器与结果 dock 两个入口共用本方法——只要标签页挂了
     * {@link ExportableResult}，导出流程完全一致；这也让"新增一种结果"
     * 只需要在生成时多挂一次载荷。</p>
     */
    private void exportTab(Tab tab) {
        Object payload = tab == null ? null : tab.getUserData();
        if (!(payload instanceof ExportableResult result)) {
            showWarning("无可导出结果",
                    "当前标签页没有可导出的文本结果。\n\n"
                            + "· 请先执行一次分析（DNA 翻译 / 比对 / 多序列比对 / 建树），"
                            + "再切到含结果的标签页导出；\n"
                            + "· 若想导出统计图表，请在图表上点右键 → Export As → PNG；\n"
                            + "· 序列与进化树也可用 文件 → 导出 中的专门菜单项。");
            return;
        }

        Path target = chooseSaveTarget(result.title(), result.suggestedFileName(),
                "文本文件", "*.txt");
        if (target == null) {
            return; // 用户取消
        }
        try {
            ResultExporter.writeText(target, result.content());
            setStatus("已导出：" + target.getFileName());
            appendLog("导出成功（" + result.title() + "）：" + target.toAbsolutePath());
        } catch (IOException e) {
            appendLog("导出失败：" + target + " — " + e);
            showError("导出失败", "写入文件时出错：\n\n" + e.getMessage());
        }
    }

    /**
     * 导出进化树为 Newick 文件。
     *
     * <p>注意：文件中<strong>只写 Newick 字符串本身</strong>，不加任何说明性头行——
     * 头部注释对 iTOL / MEGA / FigTree 等工具的解析器来说是非法输入，
     * 会导致整个文件读不进去。要带上下文就写到日志或另存文本。</p>
     */
    @FXML
    private void handleExportNewick() {
        if (lastNewick == null) {
            showWarning("尚无进化树", "请先执行 分析 → 构建进化树（UPGMA）生成树。");
            return;
        }
        Path target = chooseSaveTarget("导出进化树（Newick）",
                ResultExporter.suggestFileName("tree-newick", ".nwk"),
                "Newick 树文件", "*.nwk", "*.tree", "*.txt");
        if (target == null) {
            return;
        }
        try {
            ResultExporter.writeText(target, lastNewick);
            setStatus("已导出进化树：" + target.getFileName());
            appendLog("导出进化树成功：" + target.toAbsolutePath()
                    + "（Newick，可直接导入 iTOL / MEGA / FigTree）");
        } catch (IOException e) {
            appendLog("导出进化树失败：" + e);
            showError("导出失败", "写入文件时出错：\n\n" + e.getMessage());
        }
    }

    /** 导出当前项目中的全部序列为 FASTA（可用于回填、交付或外部工具复算） */
    @FXML
    private void handleExportFasta() {
        if (sequenceStore.isEmpty()) {
            showWarning("暂无可导出的序列", "请先通过 文件 → 导入 FASTA...（Ctrl+O）加载序列。");
            return;
        }
        List<BioSequence> sequences = List.copyOf(sequenceStore.values());
        Path target = chooseSaveTarget("导出全部序列（FASTA）",
                "bioseqstudio-sequences.fasta", "FASTA 序列文件",
                "*.fasta", "*.fa", "*.fna", "*.txt");
        if (target == null) {
            return;
        }
        try {
            ResultExporter.writeFasta(target, sequences);
            setStatus(String.format("已导出 %d 条序列：%s", sequences.size(), target.getFileName()));
            appendLog(String.format("导出序列成功：%d 条 → %s",
                    sequences.size(), target.toAbsolutePath()));
        } catch (IOException e) {
            appendLog("导出序列失败：" + e);
            showError("导出失败", "写入文件时出错：\n\n" + e.getMessage());
        }
    }

    /** 给标签页挂上导出载荷（内容在生成时一次性准备好，导出时零计算） */
    private void attachExportResult(Tab tab, String title, String baseName,
                                    String extension, String content) {
        tab.setUserData(new ExportableResult(title, baseName, extension, content));
    }

    /**
     * 弹出"另存为"对话框，返回用户选择的路径（取消返回 null）。
     *
     * <p>两个容易踩的点：FileChooser 不会自动补扩展名（用户把文件名
     * 敲成 "tree" 就会得到无扩展名文件），也不会替用户创建目标目录——
     * 前者在这里补，后者由 {@link ResultExporter} 写文件时兜底。</p>
     */
    private Path chooseSaveTarget(String title, String defaultFileName,
                                  String filterDescription, String... patterns) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(title);
        chooser.setInitialFileName(defaultFileName);
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter(filterDescription, patterns));

        File file = chooser.showSaveDialog(getStage());
        if (file == null) {
            return null;
        }
        return ensureExtension(file, patterns[0]).toPath();
    }

    /** 用户没写扩展名时，按第一个过滤器补上（"*.txt" → ".txt"） */
    private static File ensureExtension(File file, String pattern) {
        if (file.getName().contains(".")) {
            return file;
        }
        String extension = pattern.replace("*", "");
        return new File(file.getParentFile(), file.getName() + extension);
    }

    /* ==================== 分析菜单 ==================== */

    /** 分析 → GC 含量统计：调算法层计算，弹窗展示报告 */
    @FXML
    private void handleGcContent() {
        BioSequence seq = getSelectedSequence();
        if (seq == null) {
            return; // 按钮禁用绑定已兜底，这里仅防御
        }
        if (!seq.isDna()) {
            showWarning("不支持的序列类型", "当前选中的是蛋白质序列，GC 含量只对 DNA 有意义。");
            return;
        }

        // 算法层：纯函数计算
        BaseComposition composition = GcCalculator.compute(seq.getSequence());

        // 展示：弹窗报告 + 同步刷新图表区（碱基组成柱状图）
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle("GC 含量与碱基组成");
        alert.setHeaderText(seq.getName() + "（" + seq.getLength() + " bp，来源 " + seq.getSourceFile() + "）");
        alert.setContentText(composition.toReport());

        // 增加"查看图表"按钮：直接跳到统计图表页，图文互相印证
        ButtonType chartButton = new ButtonType("查看图表", ButtonBar.ButtonData.OK_DONE);
        alert.getButtonTypes().add(chartButton);
        styleDialog(alert);

        chartSequence = seq;
        chartTypeCombo.getSelectionModel().select(ChartType.BASE_COMPOSITION.getLabel());
        refreshChart();

        if (alert.showAndWait().orElse(ButtonType.OK) == chartButton) {
            selectDockTab(chartTab);
        }

        setStatus(String.format("GC 含量：%.2f%%（%s）", composition.gcPercent(), seq.getName()));
        appendLog(String.format("GC 统计完成：%s → GC %.2f%%，A/T/G/C = %d/%d/%d/%d，N = %d",
                seq.getName(), composition.gcPercent(),
                composition.a(), composition.t(), composition.g(), composition.c(),
                composition.other()));
    }

    /** 分析 → DNA 翻译：调算法层翻译，结果挂到新的动态标签页 */
    @FXML
    private void handleTranslate() {
        BioSequence seq = getSelectedSequence();
        if (seq == null) {
            return;
        }
        if (!seq.isDna()) {
            showWarning("不支持的序列类型", "当前选中的是蛋白质序列，无需再翻译。");
            return;
        }

        try {
            // 算法层：DNA → mRNA → 蛋白质（标准密码子表）
            String protein = Translator.translate(seq.getSequence());

            // 终止符统计的正确口径（实测得到，别想当然）：
            // BioJava 会裁掉"末尾"终止密码子，所以结果里的 '*' 只代表内部终止密码子；
            // 想知道这条序列是不是完整 CDS，必须直接看原始碱基的结尾。
            long internalStops = protein.chars().filter(ch -> ch == '*').count();
            boolean completeCds = Translator.endsWithStopCodon(seq.getSequence());

            // 结果挂动态标签页（Tab 默认可关闭，三个固定标签页不受影响）
            TextArea area = new TextArea(formatSequence(protein, 60));
            area.setEditable(false);
            Tab tab = new Tab("翻译：" + seq.getName(), area);

            // 挂导出载荷：导出文件带上上下文头，脱离软件也能看懂
            attachExportResult(tab, "翻译结果", "translation-" + seq.getName(), ".txt",
                    String.format("BioSeqStudio 翻译结果%n"
                                    + "序列：%s（%d bp，来源 %s）%n"
                                    + "读框：1    密码子表：标准（NCBI 表 1）%n"
                                    + "产物长度：%d aa%n"
                                    + "内部终止密码子（'*'）：%d 个%n"
                                    + "末尾以终止密码子结束（完整 CDS 特征）：%s%n"
                                    + "说明：BioJava 会裁掉末尾终止密码子，故结果末尾不出现 '*'%n%n%s",
                            seq.getName(), seq.getLength(), seq.getSourceFile(),
                            protein.length(), internalStops,
                            completeCds ? "是" : "否", formatSequence(protein, 60)));

            analysisTabPane.getTabs().add(tab);
            analysisTabPane.getSelectionModel().select(tab);
            playResultReveal(tab);

            setStatus(String.format("翻译完成：%s → %d aa（内部终止符 %d 个%s）",
                    seq.getName(), protein.length(), internalStops,
                    completeCds ? "，末尾为终止密码子" : ""));
            appendLog(String.format("翻译完成：%s（%d bp）→ %d aa，读框 1，标准密码子表；"
                            + "内部终止符 %d 个，完整 CDS：%s",
                    seq.getName(), seq.getLength(), protein.length(),
                    internalStops, completeCds ? "是" : "否"));

        } catch (Exception e) {
            appendLog("翻译失败：" + seq.getName() + " — " + e);
            showError("翻译失败", "序列可能含非法字符（如 DNA 字母表之外的字母）：\n\n" + e.getMessage());
        }
    }

    /**
     * 分析 → 双序列比对：
     * 选择两条序列 → AlignmentService 后台执行（UI 不冻结、进度条走动）
     * → 完成后把比对结果挂到动态标签页。
     */
    @FXML
    private void handlePairwiseAlignment() {
        // ---- 前置检查 ----
        if (sequenceStore.size() < 2) {
            showWarning("序列不足", "双序列比对需要至少导入两条序列。");
            return;
        }
        if (alignmentService != null && alignmentService.isRunning()) {
            showWarning("任务进行中", "已有比对任务在执行，请等待其完成。");
            return;
        }
        BioSequence[] pair = selectTwoSequences();
        if (pair == null) {
            return; // 用户取消对话框
        }
        BioSequence seqA = pair[0];
        BioSequence seqB = pair[1];
        if (seqA.isDna() != seqB.isDna()) {
            showWarning("类型不一致", "请选择两条同类型序列（同为 DNA 或同为蛋白质）。");
            return;
        }

        // ---- 启动后台服务 ----
        alignmentService = new AlignmentService(seqA, seqB);

        // 进度条绑定：Service 的 progress 已做线程封送，后台线程的
        // updateProgress 会安全地驱动 FX 线程上的进度条
        progressBar.progressProperty().bind(alignmentService.progressProperty());
        setStatus(String.format("正在比对：%s × %s ...", seqA.getName(), seqB.getName()));

        // 成功：解除绑定、展示结果
        alignmentService.setOnSucceeded(event -> {
            progressBar.progressProperty().unbind();
            progressBar.setProgress(0);
            AlignmentResult result = alignmentService.getValue();

            showAlignmentResult(seqA, seqB, result);
            setStatus(String.format("比对完成：%s × %s（得分 %d，一致度 %.2f%%）",
                    seqA.getName(), seqB.getName(), result.score(), result.identityPercent()));
            appendLog(String.format("比对完成：%s × %s → 得分 %d，一致度 %.2f%%，空位 %d",
                    seqA.getName(), seqB.getName(),
                    result.score(), result.identityPercent(), result.gaps()));
        });

        // 失败：解除绑定、弹错误（如序列超长触发矩阵上限）
        alignmentService.setOnFailed(event -> {
            progressBar.progressProperty().unbind();
            progressBar.setProgress(0);
            Throwable error = alignmentService.getException();
            appendLog("比对失败：" + error);
            setStatus("比对失败");
            showError("比对失败",
                    error.getMessage() == null ? error.toString() : error.getMessage());
        });

        alignmentService.start();
    }

    /**
     * 弹出序列选择对话框（两个下拉框），返回 [序列A, 序列B]；
     * 用户取消或选择重复时返回 null。
     */
    private BioSequence[] selectTwoSequences() {
        // 优先用资源树上的多选结果：Ctrl 点两条是最快的路径
        List<BioSequence> picked = selectedSequences();
        if (picked.size() == 2) {
            return new BioSequence[]{picked.get(0), picked.get(1)};
        }
        if (picked.size() > 2) {
            showWarning("选中过多", "双序列比对只需要 2 条序列，当前在资源树中选中了 "
                    + picked.size() + " 条。\n请按住 Ctrl 只选两条后重试。");
            return null;
        }

        // 树上没选够 → 退回对话框：给"只想临时换两条、不想动树"的用户留个入口
        Dialog<BioSequence[]> dialog = new Dialog<>();
        dialog.setTitle("双序列比对");
        dialog.setHeaderText("选择两条要比对的序列");
        styleDialog(dialog);

        // 两个下拉框共享同一份序列标签列表
        ComboBox<String> firstCombo =
                new ComboBox<>(FXCollections.observableArrayList(sequenceStore.keySet()));
        ComboBox<String> secondCombo =
                new ComboBox<>(FXCollections.observableArrayList(sequenceStore.keySet()));
        firstCombo.setMaxWidth(Double.MAX_VALUE);
        secondCombo.setMaxWidth(Double.MAX_VALUE);
        firstCombo.getSelectionModel().selectFirst();
        secondCombo.getSelectionModel().select(1);

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(12);
        grid.add(new Label("序列 A："), 0, 0);
        grid.add(firstCombo, 1, 0);
        grid.add(new Label("序列 B："), 0, 1);
        grid.add(secondCombo, 1, 1);
        dialog.getDialogPane().setContent(grid);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        // OK 时把下拉框选项翻译回领域对象
        dialog.setResultConverter(button -> {
            if (button != ButtonType.OK
                    || firstCombo.getValue() == null || secondCombo.getValue() == null) {
                return null;
            }
            return new BioSequence[]{
                    sequenceStore.get(firstCombo.getValue()),
                    sequenceStore.get(secondCombo.getValue())};
        });

        BioSequence[] pair = dialog.showAndWait().orElse(null);
        if (pair != null && pair[0] == pair[1]) {
            showWarning("无效选择", "两条序列不能相同，请重新选择。");
            return null;
        }
        return pair;
    }

    /** 比对结果展示：动态可关闭标签页，含得分/一致度摘要与块状比对视图 */
    private void showAlignmentResult(BioSequence seqA, BioSequence seqB,
                                      AlignmentResult result) {
        String report = result.toFormatted(seqA.getName(), seqB.getName(), 60);
        TextArea area = new TextArea(report);
        area.setEditable(false);
        Tab tab = new Tab(
                String.format("比对：%s × %s", seqA.getName(), seqB.getName()), area);

        attachExportResult(tab, "双序列比对结果",
                String.format("alignment-%s-vs-%s", seqA.getName(), seqB.getName()),
                ".txt", report);

        analysisTabPane.getTabs().add(tab);
        analysisTabPane.getSelectionModel().select(tab);
        playResultReveal(tab);
    }

    /** 分析 → 多序列比对：选择 ≥3 条同类型序列 → MsaService 后台执行
     *  （渐进式：两两比对 → UPGMA 引导树 → 沿树合并剖面）
     *  → 结果挂动态标签页（块状比对视图 + 统计摘要 + 引导树）。 */
    @FXML
    private void handleMsa() {
        if (sequenceStore.size() < 3) {
            showWarning("序列不足", "多序列比对需要至少导入 3 条序列。");
            return;
        }
        if (msaService != null && msaService.isRunning()) {
            showWarning("任务进行中", "已有多序列比对任务在执行，请等待其完成。");
            return;
        }

        List<BioSequence> selected = selectSequences("多序列比对（渐进式）",
                "选择参与比对的序列（3 条以上，默认全选）", 3);
        if (selected == null) {
            return;
        }
        if (selected.size() < 3) {
            showWarning("序列不足", "请至少勾选 3 条序列（当前 " + selected.size() + " 条）。");
            return;
        }
        boolean allDna = selected.stream().allMatch(BioSequence::isDna);
        boolean allProtein = selected.stream().noneMatch(BioSequence::isDna);
        if (!allDna && !allProtein) {
            showWarning("类型不一致", "多序列比对要求所有序列同为 DNA 或同为蛋白质。");
            return;
        }

        msaService = new MsaService(selected);
        progressBar.progressProperty().bind(msaService.progressProperty());
        setStatus(String.format("正在进行多序列比对：%d 条序列（两两比对 → 引导树 → 剖面合并）...",
                selected.size()));

        msaService.setOnSucceeded(event -> {
            progressBar.progressProperty().unbind();
            progressBar.setProgress(0);
            MsaResult result = msaService.getValue();

            showMsaResult(result);
            setStatus(String.format("多序列比对完成：%d 条序列 × %d 列，空位率 %.2f%%，保守列 %d",
                    result.rowCount(), result.columnCount(),
                    result.gapPercent(), result.conservedColumns()));
            appendLog(String.format("多序列比对完成：%d 条 × %d 列，SP 得分 %d，空位率 %.2f%%；引导树 %s",
                    result.rowCount(), result.columnCount(), result.score(),
                    result.gapPercent(), result.guideTreeNewick()));
        });

        msaService.setOnFailed(event -> {
            progressBar.progressProperty().unbind();
            progressBar.setProgress(0);
            Throwable error = msaService.getException();
            appendLog("多序列比对失败：" + error);
            setStatus("多序列比对失败");
            showError("多序列比对失败",
                    error.getMessage() == null ? error.toString() : error.getMessage());
        });

        msaService.start();
    }

    /**
     * 多序列比对结果展示：动态标签页 = 摘要头（含引导树）+ 块状比对视图。
     * 视图宽度足够时用 80 列一块，便于横向对比保守位点。
     */
    private void showMsaResult(MsaResult result) {
        TextArea area = new TextArea(result.toFormatted(80));
        area.setEditable(false);
        Tab tab = new Tab("多序列比对（" + result.rowCount() + " 条）", area);

        // 导出内容 = 统计报告（含策略与引导树）+ 块状比对视图
        attachExportResult(tab, "多序列比对结果",
                "msa-" + result.rowCount() + "seqs", ".txt",
                result.toReport() + "\n" + result.toFormatted(80));

        analysisTabPane.getTabs().add(tab);
        analysisTabPane.getSelectionModel().select(tab);
        playResultReveal(tab);
    }

    /**
     * 分析 → 构建进化树：
     * 多选序列（≥3 条，默认全选）→ PhylogenyService 后台执行
     * （两两比对 → p-distance 矩阵 → UPGMA 聚类）
     * → 完成后 TreeCanvas 渲染到固定标签页"进化树"，同时输出 Newick。
     */
    @FXML
    private void handlePhylogeny() {
        // ---- 前置检查 ----
        if (sequenceStore.size() < 3) {
            showWarning("序列不足", "构建进化树需要至少导入 3 条序列。");
            return;
        }
        if (phylogenyService != null && phylogenyService.isRunning()) {
            showWarning("任务进行中", "已有建树任务在执行，请等待其完成。");
            return;
        }

        List<BioSequence> selected = selectSequences("构建进化树（UPGMA）",
                "选择参与建树的序列（3 条以上，默认全选）", 3);
        if (selected == null) {
            return; // 用户取消对话框
        }
        if (selected.size() < 3) {
            showWarning("序列不足", "请至少勾选 3 条序列（当前 " + selected.size() + " 条）。");
            return;
        }
        boolean allDna = selected.stream().allMatch(BioSequence::isDna);
        boolean allProtein = selected.stream().noneMatch(BioSequence::isDna);
        if (!allDna && !allProtein) {
            showWarning("类型不一致", "进化树要求所有序列同为 DNA 或同为蛋白质。");
            return;
        }

        // ---- 启动后台服务（进度按"已完成比对对数 / 总对数"走动）----
        phylogenyService = new PhylogenyService(selected);
        progressBar.progressProperty().bind(phylogenyService.progressProperty());
        setStatus(String.format("正在建树：%d 条序列，两两比对中（%d 对）...",
                selected.size(), selected.size() * (selected.size() - 1) / 2));

        phylogenyService.setOnSucceeded(event -> {
            progressBar.progressProperty().unbind();
            progressBar.setProgress(0);
            PhyloTree tree = phylogenyService.getValue();

            showTreeResult(tree, selected.size());
            setStatus(String.format("建树完成：UPGMA，%d 条序列，%d 个内部节点，Newick 已输出",
                    selected.size(), tree.leafCount() - 1));
            appendLog("建树完成（UPGMA）：" + tree.toNewick());
        });

        phylogenyService.setOnFailed(event -> {
            progressBar.progressProperty().unbind();
            progressBar.setProgress(0);
            Throwable error = phylogenyService.getException();
            appendLog("建树失败：" + error);
            setStatus("建树失败");
            showError("建树失败",
                    error.getMessage() == null ? error.toString() : error.getMessage());
        });

        phylogenyService.start();
    }

    /**
     * 弹出多选对话框（ListView 多选模式，默认全选），返回选中的序列列表；
     * 用户取消返回 null。建树与多序列比对共用此对话框，只有标题/提示不同。
     *
     * @param title  对话框标题
     * @param header 对话框提示语
     */
    private List<BioSequence> selectSequences(String title, String header, int minimum) {
        // 树上已经选够了就直接用——这是多选改造的主路径
        List<BioSequence> picked = selectedSequences();
        if (picked.size() >= minimum) {
            return picked;
        }

        Dialog<List<String>> dialog = new Dialog<>();
        dialog.setTitle(title);
        dialog.setHeaderText(header);
        styleDialog(dialog);

        List<String> candidates = new ArrayList<>(sequenceStore.keySet());
        ListView<String> listView = new ListView<>(FXCollections.observableArrayList(candidates));
        listView.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        // 默认选中"树上已选的"（用户在心里已经挑过一次了），一条都没选时才全选
        if (picked.isEmpty()) {
            listView.getSelectionModel().selectAll();
        } else {
            for (BioSequence seq : picked) {
                int index = candidates.indexOf(seq.getDisplayLabel());
                if (index >= 0) {
                    listView.getSelectionModel().select(index);
                }
            }
        }
        listView.setPrefHeight(240);

        dialog.getDialogPane().setContent(listView);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        dialog.setResultConverter(button ->
                button == ButtonType.OK
                        ? new java.util.ArrayList<>(listView.getSelectionModel().getSelectedItems())
                        : null);

        List<String> labels = dialog.showAndWait().orElse(null);
        if (labels == null) {
            return null;
        }
        return labels.stream().map(sequenceStore::get).toList();
    }

    /**
     * 建树结果展示：进化树固定标签页填入
     * "Canvas 谱系图（滚动查看）+ Newick 文本"两段式布局。
     */
    private void showTreeResult(PhyloTree tree, int sequenceCount) {
        // 上：矩形谱系图（Canvas 立即模式绘制，ScrollPane 提供滚动）
        TreeCanvas canvas = new TreeCanvas(tree);
        ScrollPane scroll = new ScrollPane(canvas);
        scroll.setFitToWidth(false);
        // 深色主题下不能用默认白底：ScrollPane 的 viewport 和本体都要压暗
        scroll.getStyleClass().add("tree-scroll");

        // 下：Newick 文本（可直接复制给 iTOL / MEGA / FigTree 使用）
        TextArea newickArea = new TextArea(tree.toNewick());
        newickArea.setEditable(false);
        newickArea.setPrefHeight(64);
        newickArea.getStyleClass().add("log-area");

        Label newickLabel = new Label("Newick 格式（" + sequenceCount + " 条序列，枝长保留 5 位小数）：");
        newickLabel.setStyle("-fx-padding: 4 0 0 0;");

        VBox box = new VBox(6, scroll, newickLabel, newickArea);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        box.setStyle("-fx-padding: 8;");

        // 替换占位内容并切换到"进化树"标签页；树用"生长"揭示动画展开
        treeContainer.getChildren().setAll(box);
        selectDockTab(treeTab);
        playTreeGrow(canvas);

        // 记录 Newick 供导出；固定标签页也挂上导出载荷，
        // 于是"导出当前结果"在进化树页同样可用
        lastNewick = tree.toNewick();
        attachExportResult(treeTab, "进化树（Newick）", "tree-newick", ".nwk",
                String.format("BioSeqStudio 进化树（UPGMA）%n"
                                + "序列数：%d%n%n%s%n",
                        sequenceCount, lastNewick));
    }

    /* ==================== 统计图表 ==================== */

    /** 工具栏 → 图表：切到结果 dock 的统计图表并按当前选中序列刷新（无选中则保持占位提示） */
    @FXML
    private void handleShowCharts() {
        selectDockTab(chartTab);
        refreshChart();
    }

    /**
     * 刷新统计图表区：按当前图表类型 + 当前选中序列生成图表并贴进容器。
     *
     * <p>数据流：算法层（GcCalculator / GcWindowCalculator / AminoAcidComposition）
     * → {@link BioChartBuilder}（纯 JFreeChart 对象）→ ChartViewer（JavaFX 承载）。
     * Controller 只做"选择类型 + 调用"，不做任何计算与绘制。</p>
     */
    private void refreshChart() {
        ChartType type = ChartType.fromLabel(chartTypeCombo.getValue());

        // 图表 4 例外：它看的是整个项目，与当前选中序列无关
        if (type == ChartType.PROJECT_GC) {
            refreshProjectGcChart();
            return;
        }

        if (chartSequence == null) {
            showChartPlaceholder("请先在左侧资源树中选择一条序列，再查看统计图表。");
            return;
        }
        if (type.requiresDna() && !chartSequence.isDna()) {
            showChartPlaceholder(String.format(
                    "「%s」需要 DNA 序列，当前选中的是蛋白质序列「%s」。%n"
                            + "（蛋白质请先用 分析 → DNA 翻译 得到产物后再看氨基酸组成）",
                    type.getLabel(), chartSequence.getName()));
            return;
        }

        String name = chartSequence.getName();
        String sequence = chartSequence.getSequence();

        // 碱基组成改用手绘组件（方案 A 单条占比条 / 方案 D 多序列矩阵）：
        // 4 个数据点不值得占用一整块 JFreeChart 画布，也读不出百分比
        if (type == ChartType.BASE_COMPOSITION) {
            refreshCompositionChart();
            return;
        }

        try {
            JFreeChart chart = switch (type) {
                case BASE_COMPOSITION -> throw new IllegalStateException("碱基组成已改走 CompositionView");
                case GC_WINDOW -> {
                    // 窗口/步长按序列长度自适应：短序列用小窗口，超长序列自动抽稀
                    int window = GcWindowCalculator.autoWindowSize(sequence.length());
                    int step = GcWindowCalculator.autoStep(sequence.length(), window);
                    GcWindowProfile profile = GcWindowCalculator.compute(sequence, window, step);
                    yield BioChartBuilder.gcWindowLine(profile, name);
                }
                case AMINO_ACID ->
                        BioChartBuilder.aminoAcidBar(
                                AminoAcidComposition.of(Translator.translate(sequence)), name);
                case PROJECT_GC -> throw new IllegalStateException("全项目对比已在前面分支处理");
            };
            showChart(chart);
            appendLog(String.format("生成图表：%s（%s）", type.getLabel(), name));

        } catch (Exception e) {
            // 翻译遇到非法字符、序列为空等情况：图表区显示原因，不弹窗打断
            showChartPlaceholder("图表生成失败：" + e.getMessage());
            appendLog("图表生成失败（" + type.getLabel() + "）：" + e);
        }
    }

    /** 图表 4：全项目 GC 含量对比（只统计 DNA 序列，蛋白质序列自动跳过） */
    private void refreshProjectGcChart() {
        if (sequenceStore.isEmpty()) {
            showChartPlaceholder("尚未导入任何序列。请通过 文件 → 导入 FASTA...（Ctrl+O）加载数据。");
            return;
        }
        Map<String, Double> gcBySequence = new LinkedHashMap<>();
        for (BioSequence seq : sequenceStore.values()) {
            if (seq.isDna()) {
                gcBySequence.put(seq.getName(), GcCalculator.compute(seq.getSequence()).gcPercent());
            }
        }
        if (gcBySequence.isEmpty()) {
            showChartPlaceholder("当前导入的都是蛋白质序列，无法计算 GC 含量。");
            return;
        }
        showChart(BioChartBuilder.projectGcBar(gcBySequence));
        setStatus(String.format("全项目 GC 含量对比：%d 条 DNA 序列", gcBySequence.size()));
    }

    /**
     * 碱基组成：单条走占比条（方案 A），选中多条走矩阵（方案 D）。
     * 两种形态同一个组件，靠选中条数切换——用户不用去记"要点哪个图"。
     */
    private void refreshCompositionChart() {
        List<BioSequence> picked = selectedSequences();
        CompositionView.Summary summary = compositionView.render(chartSequence, picked);

        displayedChart = null;
        chartHeader = null;
        chartToolbar.setVisible(true);
        chartToolbar.setManaged(true);
        chartCardTitle.setText(summary.title());
        String subtitle = summary.subtitle();
        chartCardSubtitle.setText(subtitle);
        chartCardSubtitle.setVisible(!subtitle.isBlank());
        chartCardSubtitle.setManaged(!subtitle.isBlank());

        if (chartContainer.getChildren().size() != 1
                || chartContainer.getChildren().get(0) != compositionView) {
            chartContainer.getChildren().setAll(compositionView);
        }
        appendLog(String.format("生成图表：碱基组成（%s，%s）",
                chartSequence == null ? "-" : chartSequence.getName(),
                summary.matrix() ? "多序列矩阵" : "占比条"));
    }

    /**
     * 导出组成图为 PNG。JFreeChart 那条路是 {@code createBufferedImage}，
     * 这条是节点快照：2 倍缩放保证导出的图在 Word/PPT 里不虚。
     */
    private void exportCompositionPng() {
        Path target = chooseSaveTarget("导出组成图（PNG）",
                ResultExporter.suggestFileName("composition", ".png"), "PNG 图片", "*.png");
        if (target == null) {
            return;
        }
        try {
            javafx.scene.SnapshotParameters params = new javafx.scene.SnapshotParameters();
            params.setFill(javafx.scene.paint.Color.TRANSPARENT);
            params.setTransform(new javafx.scene.transform.Scale(2, 2));
            javafx.scene.image.WritableImage image = compositionView.snapshot(params, null);
            javax.imageio.ImageIO.write(
                    javafx.embed.swing.SwingFXUtils.fromFXImage(image, null), "png", target.toFile());
            setStatus("已导出组成图：" + target.getFileName());
            appendLog(String.format("导出组成图成功（%d×%d PNG）：%s",
                    (int) image.getWidth(), (int) image.getHeight(), target.toAbsolutePath()));
        } catch (Exception e) {
            appendLog("导出组成图失败：" + target + " — " + e);
            showError("导出失败", "写入 PNG 时出错：\n\n" + e.getMessage());
        }
    }
    /** 把图表贴到容器（复用同一个 ChartViewer 节点） */
    private void showChart(JFreeChart chart) {
        displayedChart = chart;
        // P1-6 卡头化：标题/副标题从图里摘出来交给 JavaFX 渲染。
        // 好处有三：字号跟 UI 同一套 token、左对齐与卡片头一致、绘图区多出约 40px 高度。
        chartHeader = BioChartBuilder.stripHeader(chart);
        applyChartHeader(chartHeader);

        chartToolbar.setVisible(true);
        chartToolbar.setManaged(true);
        chartViewer.setChart(chart);
        if (chartContainer.getChildren().size() != 1
                || chartContainer.getChildren().get(0) != chartViewer) {
            chartContainer.getChildren().setAll(chartViewer);
        }
        // 提示文字跟着"有没有图"走，否则第一次出图后 dock 头顶还在说"去选序列"
    }

    /** 把标题/副标题写进卡片头（空文案自动隐藏副标题，避免留一条空白） */
    private void applyChartHeader(BioChartBuilder.ChartHeader header) {
        String title = header == null || header.title() == null ? "统计图表" : header.title();
        // 副标题原本是图内多行排版，几段之间靠多个空格拉开；搬到单行卡头后
        // 换成" · "更符合界面上的分隔习惯（间距不再由空格撑开）
        String subtitle = header == null || header.subtitle() == null
                ? ""
                : header.subtitle().trim().replaceAll("\\s{2,}", " · ");
        chartCardTitle.setText(title);
        chartCardSubtitle.setText(subtitle);
        chartCardSubtitle.setVisible(!subtitle.isBlank());
        chartCardSubtitle.setManaged(!subtitle.isBlank());
    }

    /** 无图可画时显示提示文字（占位 Label 常驻，切换即可） */
    private void showChartPlaceholder(String message) {
        displayedChart = null;
        chartHeader = null;
        applyChartHeader(null);
        // 空态收起整条卡头：页签已经写着"统计图表"，卡头再写一遍是同一句话说两次；
        // 类型下拉与导出在没有图的时候也没有意义
        chartToolbar.setVisible(false);
        chartToolbar.setManaged(false);
        chartPlaceholder.setText(message);
        if (chartContainer.getChildren().size() != 1
                || chartContainer.getChildren().get(0) != chartPlaceholder) {
            chartContainer.getChildren().setAll(chartPlaceholder);
        }
    }

    /* ==================== 帮助菜单 ==================== */

    /** 帮助 → 关于 */
    @FXML
    private void handleAbout() {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle("关于 BioSeqStudio");
        alert.setHeaderText("BioSeqStudio v0.1.0-SNAPSHOT");
        alert.setContentText("跨平台桌面生物序列分析软件（大学选修课项目）\n"
                + "技术栈：Java 17 + JavaFX 21 + BioJava");
        styleDialog(alert);
        alert.showAndWait();
    }

    /* ==================== 结果 dock（P1-4） ==================== */

    /**
     * 切到结果 dock 的某个标签页。
     *
     * <p>dock 的标签是固定两张（统计图表 / 进化树），不参与"动态结果标签"的增删，
     * 所以这里只需保证标签存在 + 同步提示文字。</p>
     */
    private void selectDockTab(Tab tab) {
        if (tab == null || !resultTabPane.getTabs().contains(tab)) {
            return;
        }
        resultTabPane.getSelectionModel().select(tab);
    }

    /* ==================== 顶部全局搜索（Ctrl+K） ==================== */

    /**
     * 品牌条搜索框回车：把关键词交给序列查找栏。
     *
     * <p>不另写一套搜索逻辑——{@code searchField} 已经连着
     * {@link MotifSearcher}（IUPAC 简并码、重叠命中），这里只做"把词递过去
     * 并把界面切到能看见命中高亮的地方"。</p>
     */
    @FXML
    private void handleBrandSearch() {
        String text = brandSearchField.getText() == null
                ? "" : brandSearchField.getText().trim();
        if (text.isEmpty()) {
            openSearchBar();
            return;
        }
        if (getSelectedSequence() == null) {
            showWarning("未选择序列", "请先在左侧序列库中选择一条序列，再搜索 motif。");
            return;
        }
        analysisTabPane.getSelectionModel().select(0);
        searchBar.setVisible(true);
        searchBar.setManaged(true);
        searchField.setText(text);
        runSearch();
        searchField.requestFocus();
        appendLog("搜索 motif：" + text + "，命中 " + searchHits.size() + " 处");
    }

    /** 编辑 → 查找序列片段（Ctrl+F）：与快捷键同一入口，解决"功能只有快捷键、菜单里找不到" */
    @FXML
    private void handleOpenSearch() {
        openSearchBar();
    }

    /* ==================== 右侧属性面板（P1-1） ==================== */

    /**
     * 刷新右栏。只剩一组事实：类型 / 长度 / GC / 来源。
     *
     * <p>以前这里还画一遍碱基组成（四色堆叠条 + 四行明细），而 dock 里的组成图
     * 说的是同一组数字——同一屏里把 A=15 讲两遍，读者不会觉得"信息丰富"，
     * 只会觉得"吵"。组成归 dock，右栏只负责"这是哪条序列"。</p>
     */
    private void refreshSequenceInfo(BioSequence seq) {
        if (seq == null) {
            clearSequenceInfo();
            return;
        }
        infoNameLabel.setText(seq.getName());
        infoTypeLabel.setText(seq.isDna() ? "DNA" : "Protein");
        infoLengthLabel.setText(seq.getLength() + (seq.isDna() ? " bp" : " aa"));
        infoSourceLabel.setText(seq.getSourceFile());

        if (seq.isDna()) {
            infoGcLabel.setText(String.format("%.2f%%",
                    GcCalculator.compute(seq.getSequence()).gcPercent()));
        } else {
            infoGcLabel.setText(AminoAcidComposition.of(seq.getSequence()).totalResidues() + " 残基");
        }
    }

    /** 右栏回到"未选择"状态 */
    private void clearSequenceInfo() {
        infoNameLabel.setText("未选择序列");
        infoTypeLabel.setText("—");
        infoLengthLabel.setText("—");
        infoGcLabel.setText("—");
        infoSourceLabel.setText("—");
    }
    /* ==================== 资源树右键菜单 ==================== */

    /**
     * 给资源树挂右键菜单：重命名 / 导出此序列 / 从项目移除。
     *
     * <p>以前资源树是只读的——导错了文件只能重启程序。这三个操作是"桌面软件"
     * 的最低完备集，也是"这棵树是活的"最直接的证据。</p>
     */
    private void attachSequenceContextMenu() {
        MenuItem rename = new MenuItem("重命名…");
        rename.setOnAction(e -> renameSelectedSequence());

        MenuItem exportOne = new MenuItem("导出此序列（FASTA）…");
        exportOne.setOnAction(e -> exportSelectedSequence());

        MenuItem remove = new MenuItem("从项目移除");
        remove.setOnAction(e -> removeSelectedSequence());

        ContextMenu menu = new ContextMenu(rename, exportOne,
                new SeparatorMenuItem(), remove);

        // 只在选中序列叶子时可用（文件/根节点上三项都该是灰的）
        menu.setOnShowing(e -> {
            boolean hasSequence = getSelectedSequence() != null;
            rename.setDisable(!hasSequence);
            exportOne.setDisable(!hasSequence);
            remove.setDisable(!hasSequence);
        });

        sequenceTreeView.setContextMenu(menu);
    }

    /** 右键 → 重命名：只改项目内的名字（不碰源文件），重名会被拒绝 */
    private void renameSelectedSequence() {
        TreeItem<String> item = sequenceTreeView.getSelectionModel().getSelectedItem();
        if (item == null) {
            return;
        }
        BioSequence seq = sequenceStore.get(item.getValue());
        if (seq == null) {
            return;
        }

        TextInputDialog dialog = new TextInputDialog(seq.getName());
        dialog.setTitle("重命名序列");
        dialog.setHeaderText("修改序列名（只影响本项目内的显示与导出）");
        dialog.setContentText("序列名：");
        styleDialog(dialog);

        dialog.showAndWait().ifPresent(raw -> {
            String name = raw == null ? "" : raw.trim();
            if (name.isEmpty() || name.equals(seq.getName())) {
                return;
            }
            if (sequenceStore.containsKey(name)) {
                showWarning("名称重复", "项目里已经有名为「" + name + "」的序列，请换一个。");
                return;
            }
            // BioSequence 是不可变对象：改名等于换一个新实例，其余字段原样带走
            BioSequence renamed = new BioSequence(name, seq.getDescription(),
                    seq.getSequence(), seq.getType(), seq.getSourceFile());

            sequenceStore.remove(item.getValue());
            sequenceStore.put(renamed.getDisplayLabel(), renamed);
            item.setValue(renamed.getDisplayLabel());

            // 树标签变了，键也跟着变：正在看/正在画图的那条要指向新实例
            if (chartSequence == seq) {
                chartSequence = renamed;
            }
            if (sequenceTreeView.getSelectionModel().getSelectedItem() == item) {
                showSequence(renamed);
                refreshChart();
            }
            appendLog("重命名序列：" + seq.getName() + " → " + name);
            setStatus("已重命名：" + name);
        });
    }

    /** 右键 → 导出此序列（FASTA，单条） */
    private void exportSelectedSequence() {
        BioSequence seq = getSelectedSequence();
        if (seq == null) {
            return;
        }
        Path target = chooseSaveTarget("导出序列（FASTA）",
                ResultExporter.suggestFileName(seq.getName(), ".fasta"),
                "FASTA 序列文件", "*.fasta", "*.fa", "*.txt");
        if (target == null) {
            return;
        }
        try {
            ResultExporter.writeFasta(target, List.of(seq));
            setStatus("已导出序列：" + target.getFileName());
            appendLog("导出单条序列：" + seq.getName() + " → " + target.toAbsolutePath());
        } catch (IOException e) {
            appendLog("导出序列失败：" + e);
            showError("导出失败", "写入文件时出错：\n\n" + e.getMessage());
        }
    }

    /** 右键 → 从项目移除：清仓库、拆树节点、空组节点一并删掉，并把视图切回空态 */
    private void removeSelectedSequence() {
        TreeItem<String> item = sequenceTreeView.getSelectionModel().getSelectedItem();
        if (item == null) {
            return;
        }
        BioSequence seq = sequenceStore.get(item.getValue());
        if (seq == null) {
            return;
        }

        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
        confirm.setTitle("从项目移除");
        confirm.setHeaderText("确定要从项目中移除「" + seq.getName() + "」吗？");
        confirm.setContentText("这只影响当前项目的序列列表，不会删除磁盘上的源文件。");
        styleDialog(confirm);
        if (confirm.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) {
            return;
        }

        sequenceStore.remove(item.getValue());
        TreeItem<String> parent = item.getParent();
        if (parent != null) {
            parent.getChildren().remove(item);
            // 文件里最后一条序列被删掉后，文件节点留着就是个空壳
            if (parent.getChildren().isEmpty() && parent != sequenceTreeView.getRoot()) {
                sequenceTreeView.getRoot().getChildren().remove(parent);
            }
        }

        if (chartSequence == seq) {
            chartSequence = null;
        }
        if (sequenceStore.isEmpty()) {
            sequenceTextView.clear();
            showChartPlaceholder("统计图表区 — 请在左侧序列库中选择一条序列");
        }
        refreshCount();
        updateWelcomeState();
        appendLog("已从项目移除：" + seq.getName());
        setStatus("已移除：" + seq.getName());
    }

    /* ==================== 私有辅助方法 ==================== */

    /** 从资源树当前选中项解析出对应的序列对象（叶子才有，否则 null） */
    private BioSequence getSelectedSequence() {
        TreeItem<String> item = sequenceTreeView.getSelectionModel().getSelectedItem();
        return item == null ? null : sequenceStore.get(item.getValue());
    }

    /**
     * 取出资源树中当前选中的<strong>全部</strong>序列（多选支持）。
     *
     * <p>按"树的显示顺序"收集而不是"用户点选顺序"：多序列比对与建树的输出行序、
     * 叶子顺序都依赖这个顺序，跟界面上看到的顺序一致才不让人困惑。
     * 文件节点与根节点会被自然跳过（它们不在 sequenceStore 里）。</p>
     *
     * @return 选中序列列表（可能为空；不含重复项）
     */
    private List<BioSequence> selectedSequences() {
        TreeItem<String> root = sequenceTreeView.getRoot();
        if (root == null) {
            return List.of();
        }
        var selectedItems = sequenceTreeView.getSelectionModel().getSelectedItems();
        List<BioSequence> picked = new ArrayList<>();
        for (TreeItem<String> fileNode : root.getChildren()) {
            for (TreeItem<String> leaf : fileNode.getChildren()) {
                if (!selectedItems.contains(leaf)) {
                    continue;
                }
                BioSequence seq = sequenceStore.get(leaf.getValue());
                if (seq != null) {
                    picked.add(seq);
                }
            }
        }
        return picked;
    }

    /**
     * 多选时把"已选 N 条"写到状态栏。
     * 单选不覆盖——那时 {@code showSequence} 已经写入了"当前查看：xxx"，
     * 更有信息量，不需要再重复一句。
     */
    private void updateSelectionStatus() {
        int count = selectedSequences().size();
        if (count >= 2) {
            setStatus(String.format("已选中 %d 条序列（可执行双序列比对 / 多序列比对 / 建树）", count));
        }
    }

    /** 把序列对象回显到中央四色视图（头信息/元信息在此拼装，着色渲染交给 SequenceTextView） */
    private void showSequence(BioSequence seq) {
        // 头行只放 FASTA 描述（名称 + 注释）。长度不再缀在括号里：
        // 右栏「长度」、列标尺、状态下标都在说这件事。
        String header = "> " + seq.getName();
        if (!seq.getDescription().isBlank()) {
            header += " " + seq.getDescription()
                    .replaceAll("[（(]\\s*\\d+\\s*(bp|aa)\\s*[)）]", "").trim();
        }
        // DNA 才做 ATGC 四色；蛋白质序列统一灰色（避免 A/G/C 氨基酸被误染色）
        // 元信息行（类型 / 长度 / 来源）不再画在序列上方：右栏「当前序列」写的是
        // 同一组事实，两处并排只让人多读一遍。序列区只留 FASTA 描述行。
        sequenceTextView.setSequence(header, "", seq.getSequence(), seq.isDna());
        // 右栏属性面板跟随：序列信息 + 组成占比（DNA 走四色堆叠条，蛋白质走氨基酸计数）
        refreshSequenceInfo(seq);
        // 换了序列：旧命中全部失效（视图内部也会清高亮），重置搜索状态。
        // 搜索栏保持打开，用户按 ▼/Enter 即可对新序列重搜。
        searchHits = List.of();
        searchCursor = -1;
        searchCountLabel.setText("");

    }

    /** 通用序列格式化：每 width 个字符换一行（DNA 70 / 蛋白质 60） */
    private String formatSequence(String sequence, int width) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < sequence.length(); i += width) {
            sb.append(sequence, i, Math.min(i + width, sequence.length())).append('\n');
        }
        return sb.toString();
    }

    /** 更新底部状态栏文本 */
    private void setStatus(String message) {
        statusLabel.setText(message);
    }

    /* ==================== 序列查找（Ctrl+F） ==================== */

    /** 呼出搜索栏（Ctrl+F）：切到序列文本页并聚焦选中原关键词，方便直接改写 */
    private void openSearchBar() {
        analysisTabPane.getSelectionModel().select(0);
        searchBar.setVisible(true);
        searchBar.setManaged(true);
        searchField.requestFocus();
        searchField.selectAll();
    }

    /** 关闭搜索栏（✕ 按钮 / Esc）：清空输入、命中与高亮 */
    @FXML
    private void onSearchClose() {
        searchBar.setVisible(false);
        searchBar.setManaged(false);
        searchField.clear(); // 触发 textProperty 监听 → runSearch 会因输入为空而清态
        searchHits = List.of();
        searchCursor = -1;
        sequenceTextView.setHighlights(List.of());
        searchCountLabel.setText("");
    }

    /**
     * 输入变化 → 重新搜索并高亮全部命中。
     * 查找逻辑在 {@link MotifSearcher}（算法层，可单测）；这里只做状态维护与跳转。
     */
    private void runSearch() {
        BioSequence seq = getSelectedSequence();
        String motif = searchField.getText() == null ? "" : searchField.getText().trim();
        if (seq == null) {
            searchHits = List.of();
            sequenceTextView.setHighlights(List.of());
            searchCountLabel.setText("未选择序列");
            return;
        }
        if (motif.isEmpty()) {
            searchHits = List.of();
            sequenceTextView.setHighlights(List.of());
            searchCountLabel.setText("");
            return;
        }
        searchHits = MotifSearcher.find(seq.getSequence(), motif);
        sequenceTextView.setHighlights(searchHits);
        if (searchHits.isEmpty()) {
            searchCursor = -1;
            searchCountLabel.setText("无匹配");
        } else {
            jumpToMatch(0); // 直接跳到第一个命中
        }
    }

    /** 导航到第 index 个命中（循环取模），滚动定位并设为当前选区 */
    private void jumpToMatch(int index) {
        if (searchHits.isEmpty()) {
            return;
        }
        int n = searchHits.size();
        searchCursor = ((index % n) + n) % n;
        int[] hit = searchHits.get(searchCursor);
        sequenceTextView.reveal(hit[0]);
        sequenceTextView.setSelection(hit[0], hit[1]);
        searchCountLabel.setText(String.format("%d / %d", searchCursor + 1, n));
    }

    /** ▼ / Enter：下一个命中（无命中时先触发一次搜索） */
    @FXML
    private void onSearchNext() {
        if (searchHits.isEmpty()) {
            runSearch();
            return;
        }
        jumpToMatch(searchCursor + 1);
    }

    /** ▲：上一个命中 */
    @FXML
    private void onSearchPrev() {
        if (searchHits.isEmpty()) {
            runSearch();
            return;
        }
        jumpToMatch(searchCursor - 1);
    }

    /** 追加一行带时间戳的日志，滚动到底部，并同步折叠条上的单行摘要 */
    private void appendLog(String message) {
        String stamp = java.time.LocalTime.now().withNano(0).toString();
        logArea.appendText("[" + stamp + "] " + message + "\n");
        logArea.setScrollTop(Double.MAX_VALUE);
        // 折叠状态下用户仍需要知道"刚发生了什么"：把最后一条挂在标题条上
    }

    /** 刷新状态栏右侧的序列计数（以仓库实际数量为准） */
    private void refreshCount() {
        seqCountLabel.setText("序列: " + sequenceStore.size());
    }

    /** 错误弹窗 */
    private void showError(String title, String content) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle(title);
        alert.setHeaderText(title);
        alert.setContentText(content);
        styleDialog(alert);
        alert.showAndWait();
    }

    /** 警告弹窗 */
    private void showWarning(String title, String content) {
        Alert alert = new Alert(Alert.AlertType.WARNING);
        alert.setTitle(title);
        alert.setHeaderText(title);
        alert.setContentText(content);
        styleDialog(alert);
        alert.showAndWait();
    }

    /** 获取主窗口 Stage（用于居中弹出对话框） */
    private Stage getStage() {
        return (Stage) statusLabel.getScene().getWindow();
    }

    /* ================================================================
     * 第五轮：汉堡菜单 / 可折叠侧边栏 / 锚点导航 / 卡片微交互 / 液态玻璃
     * ================================================================ */

    /* ---------------- 液态玻璃 ---------------- */

    private void initGlassLook() {
        setGlassEnabled(glassEnabled);
    }



    /**
     * 开关玻璃质感：切的是根节点上的 {@code glass} 样式类，
     * 具体哪些表面变半透明、加高光与柔影全在 style.css 的
     * {@code .root-pane.glass ...} 里，这里不做任何逐节点着色。
     */
    private void setGlassEnabled(boolean enabled) {
        glassEnabled = enabled;
        if (enabled) {
            if (!rootPane.getStyleClass().contains("glass")) {
                rootPane.getStyleClass().add("glass");
            }
        } else {
            rootPane.getStyleClass().remove("glass");
        }
        appendLog(enabled ? "已开启液态玻璃质感" : "已关闭液态玻璃质感（实心深色）");
    }

    /* ---------------- 可折叠侧边栏 ---------------- */

    private void initSidebarToggle() {
        sidebarCollapsed = false;
        syncSidebarUi();
    }

    /** 品牌条上的折叠按钮 */
    @FXML
    private void handleToggleSidebar() {
        setSidebarCollapsed(!sidebarCollapsed);
    }


    /**
     * 折叠 / 展开侧边栏。
     *
     * <p>做法是把 SplitPane 的第 0 项直接换成一条窄轨道（而不是
     * {@code setVisible(false)}——SplitPane 不看 visible，藏了照样占位）。
     * 折叠前记住分隔线位置，展开时还原，用户拖过的宽度不会丢。</p>
     */
    private void setSidebarCollapsed(boolean collapsed) {
        if (collapsed == sidebarCollapsed) {
            syncSidebarUi();
            return;
        }
        var items = mainSplit.getItems();
        if (items.isEmpty()) {
            return;
        }
        if (collapsed) {
            savedDividers = mainSplit.getDividerPositions();
            if (sidebarRail == null) {
                sidebarRail = buildSidebarRail();
            }
            items.set(0, sidebarRail);
        } else {
            items.set(0, sidebarPane);
        }
        sidebarCollapsed = collapsed;
        // 分隔线要等 SplitPane 重排后再设，否则会被当次布局覆盖
        javafx.application.Platform.runLater(() -> {
            if (sidebarCollapsed) {
                mainSplit.setDividerPositions(0.028,
                        savedDividers.length > 1 ? savedDividers[1] : 0.79);
            } else {
                mainSplit.setDividerPositions(
                        savedDividers.length > 0 ? savedDividers[0] : 0.15,
                        savedDividers.length > 1 ? savedDividers[1] : 0.79);
            }
        });
        syncSidebarUi();
        appendLog(collapsed ? "已折叠序列库侧边栏（左轨可重新展开）" : "已展开序列库侧边栏");
    }

    /** 折叠态的窄轨道：一个展开把手 + 竖排"序列库" + 当前条目数 */
    private Node buildSidebarRail() {
        VBox rail = new VBox(10);
        rail.getStyleClass().add("sidebar-rail");
        rail.setPrefWidth(46);
        rail.setMinWidth(46);
        rail.setMaxWidth(46);

        Button expand = new Button();
        expand.getStyleClass().add("brand-icon-btn");
        javafx.scene.shape.SVGPath chevron = new javafx.scene.shape.SVGPath();
        chevron.setContent("M6 3.2 L10.8 8 L6 12.8");
        chevron.getStyleClass().add("icon");
        expand.setGraphic(chevron);
        expand.setOnAction(e -> setSidebarCollapsed(false));
        javafx.scene.control.Tooltip.install(expand, new javafx.scene.control.Tooltip("展开序列库"));
        rail.getChildren().add(expand);

        for (String glyph : new String[]{"序", "列", "库"}) {
            Label label = new Label(glyph);
            label.getStyleClass().add("rail-glyph");
            rail.getChildren().add(label);
        }
        Label count = new Label(String.valueOf(sequenceStore.size()));
        count.getStyleClass().add("rail-count");
        rail.getChildren().add(count);
        return rail;
    }

    /** 侧边栏按钮图标 / 菜单勾选 / 轨道计数三处状态对齐 */
    private void syncSidebarUi() {
        boolean shown = !sidebarCollapsed;
        if (sidebarToggleIcon != null) {
            // 展开态：箭头朝左 + 左侧竖线（"收起"）；折叠态：箭头朝右（"展开"）
            // 展开态箭头朝左（收起），折叠态朝右（展开）——单箭头比箭头+竖线更干净
            sidebarToggleIcon.setContent(shown ? "M10 3.4 L5.6 8 L10 12.6" : "M6 3.4 L10.4 8 L6 12.6");
        }
        if (sidebarRail instanceof VBox rail) {
            rail.getChildren().stream()
                    .filter(n -> n.getStyleClass().contains("rail-count"))
                    .findFirst()
                    .ifPresent(n -> ((Label) n).setText(String.valueOf(sequenceStore.size())));
        }
        if (sidebarToggleButton != null) {
            javafx.scene.control.Tooltip.install(sidebarToggleButton,
                    new javafx.scene.control.Tooltip(shown ? "折叠序列库侧边栏" : "展开序列库侧边栏"));
        }
    }

    /* ---------------- 汉堡菜单（液态玻璃浮层） ---------------- */

    @FXML
    private void handleHamburger() {
        if (menuPopover == null) {
            menuPopover = new GlassPopover();
        }
        if (menuPopover.isShowing()) {
            menuPopover.hide();
            return;
        }
        buildMenuItems();
        menuPopover.show(hamburgerButton);
    }

    /**
     * 每次打开重建条目：勾选状态、序列条数都是实时的。
     *
     * <p>菜单栏移除后，这里就是应用菜单的唯一出口，所以它得把原来分散在
     * MenuBar 里的命令全部接过来（文件 / 编辑 / 分析 / 视图 / 帮助）。
     * 快捷键印在条目右侧而不是只靠 hidden accelerator——看不到的能力等于没有。</p>
     */
    /** 汉堡菜单「全局搜索」：把焦点送到品牌条搜索框并全选已有内容 */
    private void focusBrandSearch() {
        brandSearchField.requestFocus();
        brandSearchField.selectAll();
    }
    private void buildMenuItems() {
        var box = menuPopover.menu();
        box.getChildren().clear();

        box.getChildren().add(menuSection("文件"));
        box.getChildren().add(menuItem("导入 FASTA…", "Ctrl+O", this::handleImportFasta));
        box.getChildren().add(menuItem("导入 GenBank…", null, this::handleImportGenbank));
        box.getChildren().add(menuItem("导出当前分析结果…", "Ctrl+S", this::handleExportCurrentResult));
        box.getChildren().add(menuItem("导出进化树（Newick）…", null, this::handleExportNewick));
        box.getChildren().add(menuItem("导出全部序列（FASTA）…", null, this::handleExportFasta));
        box.getChildren().add(menuItem("载入示例数据", "Ctrl+Shift+D", this::handleLoadDemo));
        box.getChildren().add(menuItem("退出", "Ctrl+Q", this::handleExit));

        box.getChildren().add(menuSeparator());

        box.getChildren().add(menuSection("编辑与查找"));
        box.getChildren().add(menuItem("查找片段 / motif…", "Ctrl+F", this::handleOpenSearch));
        box.getChildren().add(menuItem("全局搜索", "Ctrl+K", this::focusBrandSearch));

        box.getChildren().add(menuSeparator());

        box.getChildren().add(menuSection("分析"));
        box.getChildren().add(menuItem("DNA 翻译（读框 1）", "Ctrl+T", this::handleTranslate));
        box.getChildren().add(menuItem("GC 含量统计", null, this::handleGcContent));
        box.getChildren().add(menuItem("双序列比对（NW）", null, this::handlePairwiseAlignment));
        box.getChildren().add(menuItem("多序列比对（渐进式）", null, this::handleMsa));
        box.getChildren().add(menuItem("构建进化树（UPGMA）", null, this::handlePhylogeny));

        box.getChildren().add(menuSeparator());

        box.getChildren().add(menuSection("视图"));
        box.getChildren().add(toggleItem("液态玻璃质感", glassEnabled, () -> setGlassEnabled(!glassEnabled)));
        box.getChildren().add(toggleItem("显示序列库侧边栏", !sidebarCollapsed,
                () -> setSidebarCollapsed(!sidebarCollapsed)));
        box.getChildren().add(toggleItem("色盲友好配色", colorblindSafe, this::toggleColorblindSafe));
        box.getChildren().add(toggleItem("显示运行日志", logPane.isVisible(),
                () -> setLogVisible(!logPane.isVisible())));

        box.getChildren().add(menuSeparator());
        box.getChildren().add(menuItem("关于 BioSeqStudio", null, this::handleAbout));
    }

    /** 分组标题 */
    private Label menuSection(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("popover-section");
        return label;
    }

    private Region menuSeparator() {
        Region sep = new Region();
        sep.getStyleClass().add("popover-sep");
        return sep;
    }

    /** 普通条目：左侧一个小圆点占位（与锚点条目视觉对齐），右侧显示快捷键 */
    private Button menuItem(String text, String accelerator, Runnable action) {
        Button item = new Button();
        item.getStyleClass().add("popover-item");
        item.setMaxWidth(Double.MAX_VALUE);

        // 快捷键印在条目右侧（原来只放在 tooltip 里）：菜单栏收进汉堡之后，
        // 这是用户唯一能看到快捷键的地方——看不见的能力等于不存在。
        Label label = new Label(text);
        label.getStyleClass().add("popover-item-label");
        HBox content = new HBox(10, dot(false), label);
        content.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        if (accelerator != null) {
            Label key = new Label(accelerator);
            key.getStyleClass().add("popover-key");
            Region spring = new Region();
            HBox.setHgrow(spring, Priority.ALWAYS);
            content.getChildren().addAll(spring, key);
        }
        item.setGraphic(content);
        item.setContentDisplay(javafx.scene.control.ContentDisplay.GRAPHIC_ONLY);
        content.prefWidthProperty().bind(item.widthProperty().subtract(26));
        content.setMouseTransparent(true);

        item.setOnAction(e -> {
            menuPopover.hide();
            action.run();
        });
        PressBounce.install(item, 0.97);
        return item;
    }

    /** 锚点条目：用实心圆点强调"这是一次跳转" */
    private Button anchorItem(String text, Runnable action) {
        Button item = new Button(text);
        item.getStyleClass().add("popover-item");
        item.setMaxWidth(Double.MAX_VALUE);
        item.setGraphic(dot(true));
        item.setOnAction(e -> {
            menuPopover.hide();
            action.run();
        });
        return item;
    }

    /** 带勾选态的条目：勾上时圆点填强调色 */
    private Button toggleItem(String text, boolean active, Runnable action) {
        Button item = anchorItem(text, action);
        item.setGraphic(dot(active));
        item.getStyleClass().add(active ? "popover-item-on" : "popover-item-off");
        return item;
    }

    private javafx.scene.shape.Circle dot(boolean filled) {
        javafx.scene.shape.Circle circle = new javafx.scene.shape.Circle(filled ? 3.6 : 2.6);
        circle.getStyleClass().add(filled ? "anchor-dot-on" : "anchor-dot");
        return circle;
    }

    /* ---------------- 卡片微交互 ---------------- */

    /**
     * 卡面微交互：hover 轻微上浮 + 光晕（光晕在 CSS 的 {@code .card:hover}），
     * 按下时轻微内缩。位移只有 3px，是"有反应"而不是"在跳舞"。
     *
     * <p>第七轮改版（降密度）后右栏只剩一张卡，"卡片微交互"已经没有批量安装的
     * 意义——hover 抬起交给 CSS 的 {@code .card:hover} 光晕，按压交给
     * {@link PressBounce}，这里只留右栏那张卡与图表卡的按压手感。</p>
     */
    private void initCardMicroInteractions() {
        PressBounce.install(cardSequence, 0.994);
        if (chartContainer.getParent() != null) {
            PressBounce.install(chartContainer.getParent(), 0.998);
        }
    }

    /**
     * 全量按压回弹：把所有 Button 都装上（工具栏、欢迎卡、dock 导出、
     * 锚点药丸、品牌条图标按钮一次覆盖）。
     *
     * <p>动态创建的菜单条目不在初始化时的节点树里，在 {@code menuItem()} /
     * {@code anchorItem()} 里单独装。</p>
     */
    private void initPressFeedback() {
        for (Node node : rootPane.lookupAll(".button")) {
            PressBounce.install(node);
        }
        // 轨道开关与读框是 ToggleButton（样式类不是 .button），一起给上
        for (Node node : rootPane.lookupAll(".toggle-button")) {
            PressBounce.install(node, 0.97);
        }
    }
    /** 分析区只有一页时给 TabPane 加 solo 类（CSS 把页签条压到 0 高） */
    private void applySoloTabState() {
        boolean solo = analysisTabPane.getTabs().size() <= 1;
        if (solo) {
            if (!analysisTabPane.getStyleClass().contains("solo")) {
                analysisTabPane.getStyleClass().add("solo");
            }
        } else {
            analysisTabPane.getStyleClass().remove("solo");
        }
    }
}
