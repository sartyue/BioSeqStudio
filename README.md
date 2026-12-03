# BioSeqStudio · 生物序列分析工作台

一个跨平台的桌面端生物序列分析工具：把 FASTA / GenBank 读进来，在同一个界面里完成
**四色序列查看 → motif 检索 → 翻译 → 组成统计 → 比对 → 建树** 的完整流程，并把结果导出成
PNG / Newick / FASTA / 文本。

界面基于 JavaFX，采用自建的暗色设计系统「碱基荧光」：序列区是唯一的主视觉，
其余信息按「产出 > 辅助」两级退让，不做装饰性堆砌。

![主界面](docs/images/main-window.png)

---

## 功能

### 序列查看
- **四色碱基渲染**：A 绿 / T 红 / G 蓝 / C 黄，等宽字体保证列对齐
- **列标尺**：`1 11 21 31 …` 每 10 bp 一个刻度，长序列滚动时标尺固定在顶部
- **氨基酸轨道**：在每个碱基行下方按密码子显示单字母氨基酸，读框 1/2/3 可切换，`*` 表示终止密码子
- **motif 检索**：支持 IUPAC 简并码（如 `CTGN{2}TC`），重叠命中不遗漏，命中处高亮并可逐个跳转
- **右键菜单**：重命名 / 导出单条序列 / 复制选中片段

### 分析
| 功能 | 说明 |
|---|---|
| DNA 翻译 | 标准密码子表，报告内部终止密码子与是否为完整 CDS |
| GC 含量 | 总 GC%、有效碱基口径（不含 N） |
| GC 滑窗分布 | 可调窗口与步长的 GC 曲线，叠加 50% 基准线 |
| 碱基 / 氨基酸组成 | 单序列占比条 + GC 甜区判定；≥2 条时切多序列矩阵 |
| 双序列比对 | Needleman-Wunsch 全局比对（可调打分方案） |
| 多序列比对 | 渐进式（指导树 + profile-profile 比对） |
| 进化树 | UPGMA，距离矩阵 → Newick + 树形渲染 |

### 结果与导出
- 底部结果区（统计图表 / 进化树两个页签）可拖拽改高
- 导出当前结果（文本）、进化树（Newick）、全部序列（FASTA）、图表（PNG）

### 界面
- **汉堡菜单**：全部命令集中在左上角，条目右侧标注快捷键
- **可折叠侧边栏**：折叠成窄轨道，保留项目符号与序列计数
- **运行日志**：默认收起，`Ctrl+L` 展开带时间戳的运行记录
- **色盲友好配色**：一键切到 Okabe-Ito 色板（A 天蓝 / T 橙 / G 蓝绿 / C 紫红）
- **液态玻璃质感**：可切换的半透明高光表面（JavaFX 无 backdrop-filter，用双层渐变模拟）

---

## 界面一览

| 空态 | 汉堡菜单 |
|---|---|
| ![空态](docs/images/empty-state.png) | ![汉堡菜单](docs/images/hamburger-menu.png) |

| 翻译轨道 | 多序列组成矩阵 |
|---|---|
| ![翻译](docs/images/translation-track.png) | ![矩阵](docs/images/composition-matrix.png) |

运行日志（`Ctrl+L`）：

![日志](docs/images/log-panel.png)

---

## 快速开始

### 环境要求
- **JDK 17** 或更高（编译目标为 Java 17 字节码）
- **Maven 3.8+**
- JavaFX **21.0.4** 由 Maven 自动拉取，无需单独安装

### 运行

```bash
git clone https://github.com/sartyue/BioSeqStudio.git
cd BioSeqStudio
mvn javafx:run
```

首次启动为空态，可以点「载入示例数据」用内置的 6 条示例序列走一遍完整流程，
也可以直接导入自己的 FASTA / GenBank 文件。

### 打包成免安装 exe（Windows）

```bash
mvn package -Dmaven.test.skip=true
mvn dependency:copy-dependencies -DoutputDirectory=target/app -DincludeScope=runtime
cp target/bioseqstudio-0.1.0-SNAPSHOT.jar target/app/

jpackage --type app-image --name BioSeqStudio \
         --input target/app \
         --main-jar bioseqstudio-0.1.0-SNAPSHOT.jar \
         --main-class org.bioseqstudio.app.Launcher \
         --java-options "-Dfile.encoding=UTF-8" \
         --icon packaging/icon.ico \
         --dest dist
```

产物在 `dist/BioSeqStudio/BioSeqStudio.exe`，自带 JRE，双击即可运行。

### 启动参数

| 参数 | 作用 |
|---|---|
| `-Dbioseq.demo=1` | 启动后自动载入内置示例数据（演示 / 录屏用） |
| `-Dbioseq.shot=<png 路径>` | 首帧渲染后把窗口快照写成 PNG 再退出（自动出图用） |

---

## 快捷键

| 快捷键 | 功能 |
|---|---|
| `Ctrl+O` | 导入 FASTA |
| `Ctrl+S` | 导出当前分析结果 |
| `Ctrl+T` | DNA 翻译（读框 1） |
| `Ctrl+F` | 在序列中查找片段 / motif |
| `Ctrl+K` | 聚焦全局搜索框 |
| `Ctrl+L` | 显示 / 隐藏运行日志 |
| `Ctrl+Shift+D` | 载入内置示例数据 |
| `Ctrl+Q` | 退出 |
| `Esc` | 关闭查找栏 |

---

## 项目结构

```
BioSeqStudio/
├── pom.xml
├── packaging/icon.ico
├── src/main/java/org/bioseqstudio/
│   ├── app/          Main / Launcher / DarkTitleBar（Windows 深色标题栏）
│   ├── model/        BioSequence、PhyloTree
│   ├── io/           SequenceImporter（FASTA / GenBank）、ResultExporter
│   ├── algorithm/    GC、motif、翻译、NW 比对、渐进式 MSA、UPGMA、距离矩阵
│   ├── service/      AlignmentService / MsaService / PhylogenyService（后台线程 + 进度回调）
│   └── view/         MainController、SequenceTextView、CompositionView、
│                     BioChartBuilder、TreeCanvas、PressBounce、GlassPopover
├── src/main/resources/org/bioseqstudio/
│   ├── view/MainWindow.fxml      单窗口布局
│   ├── view/style.css            设计系统（色彩 token + 组件样式）
│   ├── app/icon.png
│   └── samples/demo.fasta        内置示例数据
└── src/test/java/                算法层与 IO 层单元测试
```

**分层约定**：`algorithm` 是纯 Java，不依赖 JavaFX，可以脱离界面直接单元测试；
`service` 负责线程与进度；`view` 只做渲染与交互。界面样式一律走 `style.css` 的
CSS 变量（`-bg-panel` / `-text-main` / `-accent` / `-base-a` …），不在 Java 里硬编码颜色。

---

## 测试

```bash
mvn test
```

```
Tests run: 66, Failures: 0, Errors: 0, Skipped: 3
```

覆盖 GC 计算、滑窗、motif 检索（含 IUPAC 简并码与重叠命中）、翻译（终止密码子口径）、
NW 比对、渐进式 MSA、UPGMA、距离矩阵、FASTA / GenBank 解析、结果导出。

---

## 设计说明

几个刻意为之的选择：

- **序列区不画卡片**。整屏只有结果区和右栏是卡片，序列文本直接浮在页面上——
  三块都套边框时读者不知道该先看哪儿。
- **同一组事实只说一次**。类型 / 长度 / 来源只出现在右栏，序列上方不再重复；
  状态栏不重复右栏的内容。
- **字号只用 5 档**（11 / 12 / 13 / 15 / 22），等宽字族统一走 `-fx-font-mono`。
- **单页签自动折叠页签条**：只有「序列文本」一页时，40px 的页签头不提供任何选择。
- **菜单收进汉堡**：菜单栏去掉后，快捷键改在 `rootPane` 的事件过滤器里重新绑定，
  并印在菜单条目右侧——看不见的能力等于不存在。

---

## 已知限制

- 多序列比对为教学用渐进式实现（非 MAFFT / MUSCLE 级别），序列条数多时耗时明显
- UPGMA 只做距离法建树，不提供最大似然 / 贝叶斯
- 液态玻璃质感为渐变模拟（JavaFX 不支持 `backdrop-filter`）
- 深色标题栏依赖 Windows `dwmapi`，其他平台自动跳过

---

## 许可

课程项目，仅供学习与交流使用。