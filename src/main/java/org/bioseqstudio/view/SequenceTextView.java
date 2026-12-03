package org.bioseqstudio.view;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import org.bioseqstudio.algorithm.Translator;

import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Bounds;
import javafx.geometry.Point2D;
import javafx.geometry.VPos;
import javafx.scene.Node;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.TextAlignment;

/**
 * 序列四色视图（Tab 1「序列文本」的新主角）。
 *
 * <p>取代旧的单色 TextArea：逐碱基 ATGC 着色（A 荧光绿 / T 荧光红 /
 * G 荧光蓝 / C 荧光黄，N 与其他字符灰蓝，颜色与 style.css 的
 * {@code -base-*} 变量同源），行首右对齐行号，深色编辑器底，
 * 与设计稿「碱基荧光」观感一致。</p>
 *
 * <p><b>性能设计（可撑 MB 级序列）：</b></p>
 * <ul>
 *   <li>序列按固定宽度（50 字符/行）切片，交给 {@link ListView} 渲染，
 *       天然获得行级虚拟化——只有可视区内的行会真正构建节点；</li>
 *   <li>每行先做 run-length 合并（连续相同碱基并成一段）再建 {@link Label}，
 *       避免逐字符建节点导致节点数爆炸；</li>
 *   <li>拖拽选区时只对当前选区做差量判断，仍用 {@link ListView#refresh()}
 *       重绘可视行（可视行数量固定在 ~30 行，代价可控）。</li>
 * </ul>
 *
 * <p><b>交互：</b>鼠标按下/拖拽设定选区 [start,end)（按序列原始偏移计，
 * 与碱基无关），Ctrl+C 复制选中文本（按显示行在行间补 '\n'，
 * 与旧 TextArea 的复制行为一致），Ctrl+A 全选。</p>
 *
 * <p><b>三段结构（自上而下）：</b>粘性头信息（FASTA 头 + 元信息）→ 列标尺
 * （1/11/21/31/41 + 每 10bp 刻度）→ 序列行。头信息与标尺不随内容滚动，
 * 长序列滚到第 300 行时仍然知道"这一列是第几个碱基"，这是编辑器该有的手感。</p>
 *
 * <p>本控件是"哑渲染器"：头信息/元信息的拼装留在 {@link MainController}。</p>
 *
 * @author yuesart
 */
public class SequenceTextView extends VBox {

    /** 每行碱基数（与设计稿/Web 演示版一致） */
    private static final int LINE_WIDTH = 50;

    /** 行号列固定宽度：行号与列标尺共用同一值，保证碱基列的 x 起点永远一致 */
    private static final double ROW_NUM_WIDTH = 60;

    /** 行号列与碱基列之间的间距，必须与 {@code .seq-line} 的 HBox spacing 相同 */
    private static final double ROW_GAP = 8;

    /** 列标尺刻度线高度 */
    private static final double TICK_HEIGHT = 5;

    /** 翻译轨道高度（像素）：等宽小字一行 + 上下留白 */
    private static final double TRACK_HEIGHT = 16;

    /** 翻译轨道字号 */
    private static final double TRACK_FONT_SIZE = 12;

    /** 轨道行的样式类（加在 ListView 上，切换固定行高 30 ↔ 46） */
    private static final String TRACK_CLASS = "tracked";

    /** 轨道残基配色：普通残基浅灰、终止密码子暖红（一眼能看出 ORF 断点） */
    private static final Color AA_COLOR = Color.web("#94A1B5");
    private static final Color AA_STOP_COLOR = Color.web("#F77070");

    /** 行数据：info 行（头信息/元信息，不参与选区）与序列行 */
    private record SeqRow(boolean info, String text, int offset) {}

    /** 行列表（ListView 虚拟化渲染） */
    private final ListView<SeqRow> rows = new ListView<>();

    /** 粘性头信息区（FASTA 头 + "; 类型：…"）：不随序列滚动 */
    private final VBox headerBox = new VBox();

    /** 列标尺的数字行：等宽文本画 1/11/21/31/41，靠等宽保证与碱基一列对一列 */
    private final Label rulerNumbers = new Label();

    /** 列标尺的刻度线（每 10 个碱基一根） */
    private final Canvas rulerTicks = new Canvas();

    /** 标尺整行：复用 {@code .seq-line} 的左右内边距，天然与序列行左对齐 */
    private final HBox rulerBar = new HBox(ROW_GAP);

    /** 翻译轨道控制条：开关 + 读框 1/2/3（仅 DNA 序列显示） */
    private final HBox trackBar = new HBox(8);
    private final ToggleButton trackToggle = new ToggleButton("氨基酸轨道");
    private final ToggleButton[] frameButtons = new ToggleButton[3];

    /** 是否显示翻译轨道（默认开：这是这块视图最想让人看见的能力） */
    private boolean showTrack = true;

    /** 当前读框：0/1/2 分别对应读框 1/2/3（= 从第 1/2/3 个碱基起算） */
    private int readingFrame = 0;

    /**
     * 各读框的翻译结果缓存。翻译一次 O(n)，切读框只换缓存键，
     * 否则每次滚动重建行都会把整条序列重译一遍。
     */
    private final Map<Integer, String> proteinCache = new HashMap<>();

    /** 原始序列文本（不含头信息行） */
    private String sequence = "";

    /** 是否按 DNA 着色：蛋白质序列统一灰色，避免 A/G/C 氨基酸被误染色 */
    private boolean colorBases = false;

    /** 选区 [selStart, selEnd)，以序列原始偏移计；空选区两者相等 */
    private int selStart = 0;
    private int selEnd = 0;

    /** 搜索高亮区间列表（元素为 [start,end)，序列原始偏移）。与选区独立，仅影响视觉。 */
    private List<int[]> highlightRanges = List.of();

    /** 拖拽起点锚（序列原始偏移），-1 表示未在拖拽中 */
    private int dragAnchor = -1;

    /** 空态提示文案（对外可改） */
    private final StringProperty placeholderText = new SimpleStringProperty(
            "在左侧资源树中选择一条序列后，序列内容将显示在这里...");

    public SequenceTextView() {
        getStyleClass().add("seq-view");

        rows.getStyleClass().add("seq-list");
        // 占位提示：items 为空时 ListView 自动显示 placeholder
        Label hint = new Label();
        hint.textProperty().bind(placeholderText);
        hint.getStyleClass().add("seq-hint");
        hint.setWrapText(true);
        rows.setPlaceholder(hint);

        rows.setCellFactory(v -> new SeqRowCell());
        // 点到列表空白处（非行内容）清除选区
        rows.addEventFilter(MouseEvent.MOUSE_PRESSED, e -> {
            if (e.getTarget() == rows) {
                clearSelection();
            }
        });

        headerBox.getStyleClass().add("seq-header");

        // 标尺的列宽完全由等宽文本自己推出来：50 个字符的总宽 / 50 = 单字符步进。
        // 不用 Font 度量 API，也不用去 lookup 已渲染的碱基 Label——换字体、换字号都跟着走。
        rulerNumbers.getStyleClass().add("seq-ruler-text");
        rulerTicks.setHeight(TICK_HEIGHT);
        rulerNumbers.widthProperty().addListener(
                (obs, oldWidth, newWidth) -> drawRulerTicks(newWidth.doubleValue()));

        // 行号列的空位：与序列行行号列同宽，标尺数字才能压在第一列碱基上
        Region numGutter = new Region();
        numGutter.setMinWidth(ROW_NUM_WIDTH);
        numGutter.setPrefWidth(ROW_NUM_WIDTH);
        numGutter.setMaxWidth(ROW_NUM_WIDTH);
        VBox rulerStack = new VBox(1, rulerNumbers, rulerTicks);
        rulerStack.setMinWidth(0);
        HBox.setHgrow(rulerStack, Priority.ALWAYS);

        rulerBar.getStyleClass().addAll("seq-line", "seq-ruler");
        rulerBar.getChildren().addAll(numGutter, rulerStack);
        rulerBar.setVisible(false);
        rulerBar.setManaged(false);

        buildTrackBar();

        VBox.setVgrow(rows, Priority.ALWAYS);
        getChildren().addAll(trackBar, headerBox, rulerBar, rows);

        // 键盘快捷键：Ctrl+C 复制 / Ctrl+A 全选（EventFilter 先于 ListView 内部处理）
        addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (e.isControlDown() && e.getCode() == KeyCode.C) {
                String text = getSelectedText();
                if (text != null) {
                    ClipboardContent content = new ClipboardContent();
                    content.putString(text);
                    Clipboard.getSystemClipboard().setContent(content);
                    e.consume();
                }
            } else if (e.isControlDown() && e.getCode() == KeyCode.A) {
                if (!sequence.isEmpty()) {
                    setSelection(0, sequence.length());
                    e.consume();
                }
            }
        });
    }

    /* ==================== 公开 API ==================== */

    /** 设置要显示的序列。头信息/元信息由调用方拼好传入（哑渲染器约定）。 */
    public void setSequence(String headerLine, String metaLine, String sequence, boolean dna) {
        this.sequence = sequence == null ? "" : sequence;
        this.colorBases = dna;
        this.selStart = this.selEnd = 0;
        this.dragAnchor = -1;
        this.highlightRanges = List.of();
        // 换了序列，翻译缓存必须作废（否则轨道会画上一条序列的氨基酸）
        this.proteinCache.clear();

        // 头/元信息改为粘性区：以前塞在 ListView 里，会跟着序列一起滚走，
        // 而且列标尺只能挂在它们上面，一条数字浮在文件头上面很怪。
        headerBox.getChildren().clear();
        addHeaderLine(headerLine);
        addHeaderLine(metaLine);
        headerBox.setVisible(!headerBox.getChildren().isEmpty());
        headerBox.setManaged(headerBox.isVisible());

        ObservableList<SeqRow> items = FXCollections.observableArrayList();
        for (int i = 0; i < this.sequence.length(); i += LINE_WIDTH) {
            int end = Math.min(i + LINE_WIDTH, this.sequence.length());
            items.add(new SeqRow(false, this.sequence.substring(i, end), i));
        }
        rows.setItems(items);

        boolean hasSequence = !this.sequence.isEmpty();
        rulerNumbers.setText(columnRulerText());
        rulerBar.setVisible(hasSequence);
        rulerBar.setManaged(hasSequence);
        applyTrackState();
        drawRulerTicks(rulerNumbers.getWidth());
    }

    /** 追加一条头/元信息行（空串直接跳过） */
    private void addHeaderLine(String text) {
        if (text == null || text.isBlank()) {
            return;
        }
        Label line = new Label(text);
        line.getStyleClass().add("seq-info");
        headerBox.getChildren().add(line);
    }

    /* ==================== 翻译轨道 ==================== */

    /** 轨道控制条：一个开关 + 三个读框按钮（单选框语义，不允许全不选） */
    private void buildTrackBar() {
        trackBar.getStyleClass().add("track-bar");

        trackToggle.getStyleClass().add("track-btn");
        trackToggle.setSelected(showTrack);
        // 说明文字从轨道条上撤下来（常驻一行字会把注意力从序列上拽走），
        // 折进开关的 tooltip：需要解释时才出现
        javafx.scene.control.Tooltip.install(trackToggle, new javafx.scene.control.Tooltip(
                "在每个碱基行下方按密码子显示氨基酸（单字母）\n"
                        + "读框 1/2/3 = 从第 1/2/3 个碱基起算；* 表示终止密码子"));
        trackToggle.selectedProperty().addListener((obs, wasOn, isOn) -> {
            showTrack = isOn;
            applyTrackState();
            rows.refresh();
        });

        Label frameLabel = new Label("读框");
        frameLabel.getStyleClass().add("track-label");
        trackBar.getChildren().addAll(trackToggle, frameLabel);

        ToggleGroup frameGroup = new ToggleGroup();
        for (int i = 0; i < frameButtons.length; i++) {
            final int frame = i;
            ToggleButton button = new ToggleButton(String.valueOf(i + 1));
            button.setToggleGroup(frameGroup);
            button.getStyleClass().add("track-frame-btn");
            button.setSelected(i == readingFrame);
            button.setOnAction(event -> {
                // ToggleGroup 允许把唯一选中项再点掉，会变成"没有读框"的状态，这里强制留住
                button.setSelected(true);
                if (readingFrame != frame) {
                    readingFrame = frame;
                    rows.refresh();
                }
            });
            frameButtons[i] = button;
            trackBar.getChildren().add(button);
        }

        // 右侧原来挂着一句"单字母氨基酸 · * 表示终止密码子"的常驻说明：
        // 轨道条上只有三个控件，再加一行字就把注意力从序列上拽走了。
        // 说明挪进「氨基酸轨道」开关的 tooltip，需要时才看到。
        Region spring = new Region();
        HBox.setHgrow(spring, Priority.ALWAYS);
        trackBar.getChildren().add(spring);
        trackBar.setVisible(false);
        trackBar.setManaged(false);
    }

    /** 轨道能否画：开关打开 + 是 DNA + 至少一个完整密码子 */
    private boolean isTrackActive() {
        return showTrack && colorBases && sequence.length() >= 3;
    }

    /** 同步"轨道条可见性 + 列表行高样式"，setSequence / 切开关 / clear 都要走一遍 */
    private void applyTrackState() {
        boolean dna = colorBases && sequence.length() >= 3;
        trackBar.setVisible(dna);
        trackBar.setManaged(dna);
        // 行高由 CSS 决定（30 ↔ 46）：轨道多占一行画布，固定行高必须跟着换，
        // 否则 ListCell 会把轨道裁掉一半
        if (isTrackActive()) {
            if (!rows.getStyleClass().contains(TRACK_CLASS)) {
                rows.getStyleClass().add(TRACK_CLASS);
            }
        } else {
            rows.getStyleClass().remove(TRACK_CLASS);
        }
    }

    /**
     * 取某个读框的翻译结果（带缓存）。
     *
     * <p>读框 2/3 不另写翻译逻辑：把序列从第 2/3 个碱基截断，
     * 再走同一个 {@link Translator}，密码子表与终止密码子语义完全一致。
     * 注意 Translator 会<strong>裁掉末尾的终止密码子</strong>，
     * 所以残基个数可能小于"密码子个数"，绘制时按下标越界处理。</p>
     */
    private String proteinFor(int frame) {
        return proteinCache.computeIfAbsent(frame, f -> {
            if (sequence.length() <= f) {
                return "";
            }
            try {
                return Translator.translate(sequence.substring(f));
            } catch (Exception e) {
                // 含非法字符（CompoundNotFoundException 是受检异常）等情况：
                // 轨道不画，序列本体照常显示
                return "";
            }
        });
    }

    /**
     * 在一行的轨道画布上画残基。
     *
     * <p>定位规则：密码子从序列偏移 {@code readingFrame + 3k} 开始，残基就画在
     * 该密码子第一列上方——所以跨行的密码子会整颗落在"起始碱基所在的行"，
     * 行尾留白，不会出现半颗残基或重复。</p>
     */
    private void paintTrack(Canvas canvas, SeqRow row, double width) {
        if (width <= 0) {
            return;
        }
        canvas.setWidth(width);
        GraphicsContext g = canvas.getGraphicsContext2D();
        g.clearRect(0, 0, width, TRACK_HEIGHT);

        String protein = proteinFor(readingFrame);
        if (protein.isEmpty()) {
            return;
        }
        int len = row.text().length();
        double charW = width / Math.max(1, len);
        g.setFont(Font.font("Consolas", TRACK_FONT_SIZE));
        g.setTextAlign(TextAlignment.CENTER);
        g.setTextBaseline(VPos.CENTER);

        for (int column = 0; column < len; column++) {
            int abs = row.offset() + column;
            if (abs < readingFrame || (abs - readingFrame) % 3 != 0) {
                continue;
            }
            if (abs + 3 > sequence.length()) {
                continue; // 末尾不足一个密码子：不画
            }
            int index = (abs - readingFrame) / 3;
            if (index >= protein.length()) {
                continue; // 末尾终止密码子被 Translator 裁掉，残基比密码子少一个
            }
            char residue = protein.charAt(index);
            g.setFill(residue == '*' ? AA_STOP_COLOR : AA_COLOR);
            // 三联体占三列，残基居中压在这三列上
            g.fillText(String.valueOf(residue), column * charW + charW * 1.5, TRACK_HEIGHT / 2.0);
        }
    }

    /**
     * 列标尺文本：每 10 列一个编号（1 / 11 / 21 / 31 / 41），其余位置补空格。
     * 靠等宽字体"一字符一列"天然对齐，不需要算坐标。
     */
    private static String columnRulerText() {
        char[] grid = new char[LINE_WIDTH];
        Arrays.fill(grid, ' ');
        for (int pos = 0; pos < LINE_WIDTH; pos += 10) {
            String num = String.valueOf(pos + 1);
            for (int k = 0; k < num.length() && pos + k < LINE_WIDTH; k++) {
                grid[pos + k] = num.charAt(k);
            }
        }
        return new String(grid);
    }

    /** 画刻度线：每 10 个碱基一根，位置由等宽文本推出的字符步进决定 */
    private void drawRulerTicks(double textWidth) {
        if (textWidth <= 0) {
            return;
        }
        rulerTicks.setWidth(textWidth);
        double charW = textWidth / LINE_WIDTH;
        GraphicsContext g = rulerTicks.getGraphicsContext2D();
        g.clearRect(0, 0, textWidth, TICK_HEIGHT);
        g.setStroke(Color.web("#8593a6", 0.55));
        g.setLineWidth(1);
        for (int i = 0; i < LINE_WIDTH; i += 10) {
            double x = Math.floor(i * charW) + 0.5;
            g.strokeLine(x, 1, x, TICK_HEIGHT);
        }
        // 右端补一根，行尾有收口感
        double right = textWidth - 0.5;
        g.strokeLine(right, 1, right, TICK_HEIGHT);
    }

    /**
     * 设置搜索高亮区间（多段，支持重叠）。与选区独立：
     * 高亮只是视觉标记，Ctrl+C 复制仍以选区为准。
     * 传 null/空列表即清除全部高亮。
     */
    public void setHighlights(List<int[]> ranges) {
        this.highlightRanges = ranges == null ? List.of() : ranges;
        rows.refresh();
    }

    /** 把指定偏移所在的行滚入可视区（搜索定位用，偏移落到哪行由 LINE_WIDTH 决定） */
    public void reveal(int offset) {
        if (offset >= 0) {
            // 头/元信息搬出 ListView 之后，行下标与"偏移 / LINE_WIDTH"严格 1:1，
            // 以前要减掉前面两条 info 行，现在不用（那个老写法一直是偏的）。
            rows.scrollTo(offset / LINE_WIDTH);
        }
    }

    /** 清空显示（回到空态提示）。 */
    public void clear() {
        this.sequence = "";
        this.selStart = this.selEnd = 0;
        this.dragAnchor = -1;
        this.highlightRanges = List.of();
        this.proteinCache.clear();
        headerBox.getChildren().clear();
        headerBox.setVisible(false);
        headerBox.setManaged(false);
        rulerBar.setVisible(false);
        rulerBar.setManaged(false);
        rulerNumbers.setText("");
        applyTrackState();
        rows.setItems(FXCollections.emptyObservableList());
    }

    /** 空态提示文案属性（FXML/Controller 可定制） */
    public StringProperty placeholderTextProperty() {
        return placeholderText;
    }

    /**
     * 取选中文本：跨行时按显示行在行间补 '\n'，
     * 与旧 TextArea 的复制行为保持一致（验收要求"含换行"）。
     *
     * @return 选中文本；无有效选区时返回 {@code null}
     */
    public String getSelectedText() {
        if (selEnd <= selStart || sequence.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        for (SeqRow row : rows.getItems()) {
            if (row.info()) {
                continue;
            }
            int s = Math.max(row.offset(), selStart);
            int e = Math.min(row.offset() + row.text().length(), selEnd);
            if (e > s) {
                sb.append(row.text(), s - row.offset(), e - row.offset()).append('\n');
            }
        }
        int last = sb.length() - 1;
        if (last >= 0 && sb.charAt(last) == '\n') {
            sb.setLength(last);
        }
        return sb.isEmpty() ? null : sb.toString();
    }

    /* ==================== 行渲染 ==================== */

    /** 行 Cell：info 行 → 灰色整行；序列行 → 行号 + run-length 着色段 */
    private final class SeqRowCell extends ListCell<SeqRow> {

        @Override
        protected void updateItem(SeqRow row, boolean empty) {
            super.updateItem(row, empty);
            if (empty || row == null) {
                setGraphic(null);
                setText(null);
                return;
            }
            setGraphic(buildRowGraphic(row));
            setText(null);
        }

        private Node buildRowGraphic(SeqRow row) {
            HBox line = new HBox(8);
            line.getStyleClass().add("seq-line");

            Label num = new Label(row.info() ? "" : String.valueOf(row.offset() + 1));
            num.getStyleClass().add("seq-row-num");
            // 行号列固定宽 + 右对齐，保证所有行的碱基从同一 x 起步，也保证与列标尺对齐。
            // 三档都设死（而不是只设 min）：行号位数变多时不会被撑宽，碱基列不会整体右移。
            num.setMinWidth(ROW_NUM_WIDTH);
            num.setPrefWidth(ROW_NUM_WIDTH);
            num.setMaxWidth(ROW_NUM_WIDTH);
            line.getChildren().add(num);

            if (row.info()) {
                Label info = new Label(row.text());
                info.getStyleClass().add("seq-info");
                line.getChildren().add(info);
                return line;
            }

            HBox runs = new HBox();
            runs.getStyleClass().add("seq-runs");
            buildRuns(runs, row);
            attachMouseHandlers(line, runs, row);
            line.getChildren().add(runs);

            if (!isTrackActive()) {
                return line;
            }
            // 轨道行：与上面那行共用 .seq-line 的左右内边距和同一个行号列宽度，
            // 这样残基自动落在碱基列的正下方，不需要手算偏移
            Canvas track = new Canvas();
            // 画布默认 0×0，高度必须自己给：宽度跟着碱基列走（下面监听），高度固定一行
            track.setHeight(TRACK_HEIGHT);
            HBox trackLine = new HBox(ROW_GAP);
            trackLine.getStyleClass().addAll("seq-line", "seq-track-line");
            Region gutter = new Region();
            gutter.setMinWidth(ROW_NUM_WIDTH);
            gutter.setPrefWidth(ROW_NUM_WIDTH);
            gutter.setMaxWidth(ROW_NUM_WIDTH);
            trackLine.getChildren().addAll(gutter, track);

            // 画布宽度跟着碱基列走：碱基段宽由等宽 Label 决定，与画布无关，
            // 所以这条依赖是单向的，不会像占比条那样形成循环
            runs.widthProperty().addListener(
                    (obs, oldWidth, newWidth) -> paintTrack(track, row, newWidth.doubleValue()));
            paintTrack(track, row, runs.getWidth());

            VBox wrapper = new VBox(1, line, trackLine);
            wrapper.getStyleClass().add("seq-row-stack");
            return wrapper;
        }

        /**
         * run-length 合并后再按"选区 + 搜索高亮"的边界切分建 Label：
         * 每段一个着色 Label（选中段/高亮段追加对应背景类）。
         */
        private void buildRuns(HBox runs, SeqRow row) {
            String text = row.text();
            int rowStart = row.offset();
            int rowEnd = rowStart + text.length();

            // 只保留与当前行有交集的高亮区间（短 motif 可能命中数百条，避免逐段全量遍历）
            List<int[]> rowHits = new ArrayList<>();
            for (int[] h : highlightRanges) {
                if (h[0] < rowEnd && h[1] > rowStart) {
                    rowHits.add(h);
                }
            }

            int i = 0;
            while (i < text.length()) {
                char c = text.charAt(i);
                int j = i + 1;
                while (j < text.length() && text.charAt(j) == c) {
                    j++;
                }
                addSegmentRuns(runs, row, rowStart + i, rowStart + j, c, rowHits);
                i = j;
            }
        }

        /**
         * 把一个 run-length 段按选区/高亮区间的边界切成若干小段，
         * 每小段独立判断"选中 / 高亮"（两者叠加时选中的绿色背景优先）。
         * 切割点用 TreeSet 排序去重，保证小段互不重叠且无缝衔接。
         */
        private void addSegmentRuns(HBox runs, SeqRow row, int segStart, int segEnd,
                                    char c, List<int[]> rowHits) {
            TreeSet<Integer> cuts = new TreeSet<>();
            cuts.add(segStart);
            cuts.add(segEnd);
            if (selEnd > selStart) {
                cuts.add(clamp(selStart, segStart, segEnd));
                cuts.add(clamp(selEnd, segStart, segEnd));
            }
            for (int[] h : rowHits) {
                cuts.add(clamp(h[0], segStart, segEnd));
                cuts.add(clamp(h[1], segStart, segEnd));
            }
            Integer prev = null;
            for (int cut : cuts) {
                if (prev != null && cut > prev) {
                    addRun(runs, row, prev, cut, c,
                            overlapsSelection(prev, cut),
                            overlapsAny(rowHits, prev, cut));
                }
                prev = cut;
            }
        }

        private boolean overlapsSelection(int from, int to) {
            return selEnd > selStart && from < selEnd && to > selStart;
        }

        private boolean overlapsAny(List<int[]> ranges, int from, int to) {
            for (int[] r : ranges) {
                if (from < r[1] && to > r[0]) {
                    return true;
                }
            }
            return false;
        }

        private void addRun(HBox runs, SeqRow row, int fromAbs, int toAbs, char c,
                            boolean selected, boolean highlighted) {
            Label lbl = new Label(row.text().substring(fromAbs - row.offset(), toAbs - row.offset()));
            lbl.getStyleClass().addAll("seq-run", baseClass(c));
            if (selected) {
                lbl.getStyleClass().add("seq-selected");
            } else if (highlighted) {
                lbl.getStyleClass().add("seq-highlight");
            }
            runs.getChildren().add(lbl);
        }

        /** 碱基 → 样式类；非 DNA 序列统一灰色（避免氨基酸 A/G/C 误染色） */
        private String baseClass(char c) {
            if (!colorBases) {
                return "base-n";
            }
            return switch (Character.toUpperCase(c)) {
                case 'A' -> "base-a";
                case 'T', 'U' -> "base-t";
                case 'G' -> "base-g";
                case 'C' -> "base-c";
                default -> "base-n";
            };
        }

        /* ---------------- 鼠标选择（等宽字体：字符偏移可由宽度精确反算） ---------------- */

        private void attachMouseHandlers(HBox line, HBox runs, SeqRow row) {
            line.addEventFilter(MouseEvent.MOUSE_PRESSED, e -> {
                if (e.getButton() != MouseButton.PRIMARY) {
                    return;
                }
                int idx = hitTest(runs, e, row);
                dragAnchor = idx;
                setSelection(idx, idx);
                rows.requestFocus(); // 让 Ctrl+C 的键盘事件能落到本控件
                e.consume();          // 阻止 ListView 自身的行选中样式干扰
            });
            line.addEventFilter(MouseEvent.MOUSE_DRAGGED, e -> {
                if (dragAnchor < 0) {
                    return;
                }
                int idx = hitTest(runs, e, row);
                setSelection(Math.min(dragAnchor, idx), Math.max(dragAnchor, idx));
                e.consume();
            });
            line.addEventFilter(MouseEvent.MOUSE_RELEASED, e -> {
                dragAnchor = -1;
                e.consume();
            });
        }

        /**
         * 事件坐标 → 序列原始偏移：等宽字体下每段 Label 的
         * 宽度 / 字符数 即字符步进，用事件 x 反算字符下标。
         */
        private int hitTest(HBox runs, MouseEvent e, SeqRow row) {
            Point2D p = runs.sceneToLocal(e.getSceneX(), e.getSceneY());
            if (p == null) {
                return row.offset();
            }
            double x = p.getX();
            int withinRow = 0;
            for (Node child : runs.getChildren()) {
                Bounds b = child.getBoundsInParent();
                String s = ((Label) child).getText();
                int len = s == null ? 0 : s.length();
                if (x <= b.getMinX()) {
                    return row.offset() + withinRow;
                }
                if (x < b.getMaxX()) {
                    double charW = b.getWidth() / Math.max(1, len);
                    int k = (int) Math.round((x - b.getMinX()) / charW);
                    k = Math.max(0, Math.min(len, k));
                    return row.offset() + withinRow + k;
                }
                withinRow += len;
            }
            return row.offset() + withinRow;
        }
    }

    /* ==================== 选区状态 ==================== */

    /**
     * 设置选区 [start, end)（序列原始偏移）。公开：程序化高亮（如搜索定位）可复用。
     * 仅在实际变化时刷新可视行，拖拽高频调用下避免无效重绘。
     */
    public void setSelection(int start, int end) {
        start = clamp(start, 0, sequence.length());
        end = clamp(end, 0, sequence.length());
        if (start == selStart && end == selEnd) {
            return;
        }
        selStart = start;
        selEnd = end;
        rows.refresh();
    }

    private void clearSelection() {
        setSelection(0, 0);
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(v, hi));
    }
}
