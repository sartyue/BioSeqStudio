package org.bioseqstudio.io;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.biojava.nbio.core.sequence.DNASequence;
import org.biojava.nbio.core.sequence.ProteinSequence;
import org.biojava.nbio.core.sequence.io.GenbankReaderHelper;
import org.bioseqstudio.model.BioSequence;

/**
 * 序列文件导入器：把 FASTA / GenBank 文件解析为领域模型列表。
 *
 * <p>IO 边界约定：本类是 BioJava 在"读取"场景的唯一入口，
 * 输出统一为纯 Java 的 {@link BioSequence}，下游不感知 BioJava。</p>
 *
 * <h3>格式识别策略：先嗅探字母表，再决定解析方式</h3>
 * <p>最初的设计是"先按 DNA 解析，抛异常就回退蛋白质"，但实测发现
 * BioJava 的 {@code FastaReaderHelper.readFastaDNASequence(File)} <strong>只声明
 * IOException</strong>——文件里出现非核苷酸字符时它并不会抛出可用于判断的
 * 受检异常（要么静默处理、要么抛未受检异常），靠异常类型分发并不可靠。</p>
 *
 * <p>因此改为<strong>先嗅探后解析</strong>：
 * <ul>
 *   <li>FASTA：收集序列区的字母，出现 IUPAC 核苷酸字母表
 *       （A/C/G/T/U/N/R/Y/S/W/K/M/B/D/H/V）之外的字母即判定为蛋白质；</li>
 *   <li>GenBank：读 LOCUS 行的分子类型（" aa " → 蛋白质，" bp " → DNA）；</li>
 *   <li>嗅探不出来（如全是 A/C/G/T 的蛋白质）默认按 DNA。</li>
 * </ul>
 * 嗅探的已知局限：只含 A/C/G/T/W/K/M/R/Y/S/H/D/B/N/V 这类"双关字母"的
 * 蛋白质文件会被误判为 DNA——真实数据里极少出现（蛋白质总含 E/F/I/L/P/Q 之一），
 * 论文"局限"一节已记录该点。</p>
 *
 * <h3>另一条实测教训：编码要自己说了算</h3>
 * <p>FASTA 最终<strong>改为自己解析</strong>（{@link #importFasta}），原因是
 * BioJava 的 {@code FastaReader} 只接受 {@code InputStream}，内部按平台默认编码解码：
 * 同样一份 UTF-8 的 FASTA，在 JDK 25（默认 UTF-8）下正常，搬到 JDK 17 + 中文 Windows
 * （默认 GBK）后中文描述直接变乱码。FASTA 语法极简单，显式 UTF-8 自解析更可控。
 * GenBank 仍走 BioJava（格式复杂、且基本是 ASCII）。</p>
 *
 * @author yuesart
 */
public final class SequenceImporter {

    /** IUPAC 核苷酸字母表（含简并码与 U）：此集合之外的字母 → 判为蛋白质 */
    private static final String NUCLEOTIDE_ALPHABET = "ACGTUNRYSWKMBDHV";

    /** 嗅探时最多读取的序列字符数（大文件不必全读） */
    private static final int SNIFF_CHAR_LIMIT = 20_000;

    /** 工具类：禁止实例化 */
    private SequenceImporter() {
    }

    /** 嗅探得到的序列类型 */
    public enum SniffedType {
        /** 核苷酸（DNA/RNA） */
        DNA,
        /** 蛋白质 */
        PROTEIN
    }

    /* ==================== FASTA ==================== */

    /**
     * 解析 FASTA 格式文件（支持多序列）。
     *
     * <p><strong>为什么自己解析而不用 BioJava：</strong>
     * BioJava 的 {@code FastaReader} 只接受 {@code InputStream}，内部用
     * {@code new InputStreamReader(is)} 按<strong>平台默认编码</strong>解码。
     * 在 JDK 17 + 中文 Windows 上默认编码是 GBK，UTF-8 编码的 FASTA
     * （头行带中文描述）会被解成乱码——这是实测踩到的坑：
     * 同样一份文件在 JDK 25（默认 UTF-8）下正常，换到 JDK 17 就变成
     * "äººæº..."。FASTA 格式本身极简单，自己按 UTF-8 读反而更可控。</p>
     *
     * <p>兼容性说明：支持多序列、头行描述、序列行内空白、';' 注释行，
     * 以及 Windows/Linux 两种换行。类型判定仍走 {@link #sniffType}。</p>
     *
     * @param file FASTA 文件路径
     * @return 解析出的序列列表（无序列时为空列表）
     * @throws IOException 文件读取失败
     */
    public static List<BioSequence> importFasta(Path file) throws IOException {
        String fileName = file.getFileName().toString();
        BioSequence.Type type = sniffType(file) == SniffedType.PROTEIN
                ? BioSequence.Type.PROTEIN
                : BioSequence.Type.DNA;

        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            return parseFasta(reader, fileName, type);
        }
    }

    /**
     * 从任意字符流解析 FASTA——供<strong>内置资源</strong>（classpath 里的示例数据）
     * 或测试用例使用，避免为了读一段字符串先在磁盘上落一个临时文件。
     *
     * <p>与 {@link #importFasta(Path)} 的唯一差别是类型判定的来源：
     * 文件版本读磁盘嗅探，本方法直接把已读入的文本交给
     * {@code classifyAlphabet}，两者共用同一张 IUPAC 字母表，结论一致。</p>
     *
     * @param source     字符流（UTF-8 语义由调用方保证；本方法不关闭它）
     * @param sourceName 记入序列模型的来源名（如 "demo.fasta"）
     * @return 解析出的序列列表（无序列时为空列表）
     * @throws IOException 读取失败或格式错误
     */
    public static List<BioSequence> importFasta(Reader source, String sourceName) throws IOException {
        String content = readAll(source);
        BioSequence.Type type = classifyAlphabet(collectFastaLetters(content)) == SniffedType.PROTEIN
                ? BioSequence.Type.PROTEIN
                : BioSequence.Type.DNA;

        try (BufferedReader reader = new BufferedReader(new StringReader(content))) {
            return parseFasta(reader, sourceName, type);
        }
    }

    /**
     * FASTA 正文解析（两个入口共用的唯一实现）。
     *
     * @param reader   已定位到文件开头的读取器
     * @param fileName 来源名（写入领域对象，错误信息里也用）
     * @param type     已经判定好的序列类型
     */
    private static List<BioSequence> parseFasta(BufferedReader reader, String fileName,
                                                BioSequence.Type type) throws IOException {
        List<BioSequence> result = new ArrayList<>();
        String header = null;
        StringBuilder residues = new StringBuilder();

        String line;
        while ((line = reader.readLine()) != null) {
            String text = line.trim();
            if (text.isEmpty() || text.startsWith(";")) {
                continue;   // 空行与注释行
            }
            if (text.startsWith(">")) {
                // 遇到新头行：先把上一条收尾
                if (header != null) {
                    result.add(toSequence(header, residues, type, fileName));
                }
                header = text.substring(1).trim();
                residues.setLength(0);
            } else if (header == null) {
                throw new IOException("FASTA 格式错误：序列数据出现在首个 '>' 头行之前（"
                        + fileName + "）");
            } else {
                residues.append(text.replaceAll("\\s", ""));
            }
        }
        if (header != null) {
            result.add(toSequence(header, residues, type, fileName));
        }
        return result;
    }

    /** 一次性读入字符流（内置示例只有几 KB；不负责关闭流，由调用方 try-with-resources 管） */
    private static String readAll(Reader source) throws IOException {
        StringBuilder sb = new StringBuilder();
        char[] buf = new char[4096];
        int n;
        while ((n = source.read(buf)) != -1) {
            sb.append(buf, 0, n);
        }
        return sb.toString();
    }

    /**
     * 从整段 FASTA 文本里提取"序列区字母"，供字母表嗅探使用。
     * 跳过 {@code >} 头行与 {@code ;} 注释行——否则头行里的英文描述
     * （"Homo sapiens insulin gene"）会把任何序列都误判成蛋白质。
     */
    private static String collectFastaLetters(String content) {
        StringBuilder letters = new StringBuilder();
        for (String rawLine : content.split("\\R")) {
            String line = rawLine.trim();
            if (line.isEmpty() || line.startsWith(">") || line.startsWith(";")) {
                continue;
            }
            letters.append(line.replaceAll("\\s", ""));
            if (letters.length() >= SNIFF_CHAR_LIMIT) {
                break;
            }
        }
        return letters.toString();
    }

    /** 用头行 + 累积的序列字符构造领域对象（头行名/描述拆分沿用原有规则） */
    private static BioSequence toSequence(String header, StringBuilder residues,
                                          BioSequence.Type type, String sourceFile) {
        return new BioSequence(
                headerName(header, "(未命名序列)"),
                headerDescription(header),
                residues.toString(),
                type,
                sourceFile);
    }

    /* ==================== GenBank ==================== */

    /**
     * 解析 GenBank 格式文件（支持多序列）。识别策略与 FASTA 相同。
     *
     * @param file GenBank 文件路径（.gb / .gbk）
     * @return 解析出的序列列表
     * @throws IOException 文件读取失败，或两种类型都解析失败
     */
    public static List<BioSequence> importGenbank(Path file) throws IOException {
        String fileName = file.getFileName().toString();

        if (sniffType(file) == SniffedType.PROTEIN) {
            return mapFromProtein(readGenbankProtein(file), fileName);
        }
        try {
            // GenbankReaderHelper 声明的是宽泛的 throws Exception，必须整体捕获
            return mapFromDna(
                    new GenbankReaderHelper().readGenbankDNASequence(file.toFile()), fileName);
        } catch (Exception dnaFailure) {
            try {
                return mapFromProtein(readGenbankProtein(file), fileName);
            } catch (Exception proteinFailure) {
                throw new IOException("GenBank 文件解析失败（既不是合法 DNA 也不是合法蛋白质）："
                        + fileName, proteinFailure);
            }
        }
    }

    /** GenBank 蛋白质解析的异常收敛（把宽泛的 Exception 收敛为 IOException） */
    private static LinkedHashMap<String, ProteinSequence> readGenbankProtein(Path file)
            throws IOException {
        try {
            return new GenbankReaderHelper().readGenbankProteinSequence(file.toFile());
        } catch (Exception e) {
            throw new IOException("GenBank 蛋白质序列解析失败：" + file.getFileName(), e);
        }
    }

    /* ==================== 类型嗅探 ==================== */

    /**
     * 嗅探序列文件的类型（FASTA 看字母表、GenBank 看 LOCUS 分子类型）。
     *
     * @param file 序列文件
     * @return 嗅探结果（默认 DNA，交由异常回退兜底）
     * @throws IOException 文件读取失败
     */
    static SniffedType sniffType(Path file) throws IOException {
        StringBuilder letters = new StringBuilder();
        boolean genbankSequenceStarted = false;

        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                String trimmed = line.trim();
                if (trimmed.isEmpty()) {
                    continue;
                }

                // GenBank：先看 LOCUS 行给出的分子类型（最权威）
                if (!genbankSequenceStarted && trimmed.startsWith("LOCUS")) {
                    String lower = trimmed.toLowerCase();
                    if (lower.contains(" aa ")) {
                        return SniffedType.PROTEIN;
                    }
                    if (lower.contains(" bp ")) {
                        return SniffedType.DNA;
                    }
                    continue;
                }
                // GenBank：序列区从 ORIGIN 行开始，格式为 "   1 atgcgc..."
                if (trimmed.startsWith("ORIGIN")) {
                    genbankSequenceStarted = true;
                    continue;
                }
                if (genbankSequenceStarted) {
                    letters.append(trimmed.replaceAll("[0-9\\s]", ""));
                } else if (!trimmed.startsWith(">") && !trimmed.startsWith(";")
                        && !trimmed.startsWith("//")) {
                    // FASTA：跳过头行与注释行，收集序列字母
                    letters.append(trimmed.replaceAll("\\s", ""));
                }

                if (letters.length() >= SNIFF_CHAR_LIMIT) {
                    break;
                }
            }
        }
        return classifyAlphabet(letters.toString());
    }

    /**
     * 按字母表分类：出现核苷酸字母表之外的字母即判为蛋白质。
     * 空内容或全是核苷酸字母时按 DNA（后续异常回退兜底）。
     */
    static SniffedType classifyAlphabet(String letters) {
        for (char raw : letters.toCharArray()) {
            char ch = Character.toUpperCase(raw);
            if (!Character.isLetter(ch)) {
                continue; // 忽略 '*'、'-' 等非字母符号
            }
            if (NUCLEOTIDE_ALPHABET.indexOf(ch) < 0) {
                return SniffedType.PROTEIN;
            }
        }
        return SniffedType.DNA;
    }

    /* ==================== 私有映射辅助 ==================== */

    /** 把 BioJava 的 DNA 序列表转换成领域模型列表 */
    private static List<BioSequence> mapFromDna(Map<String, DNASequence> dnaMap,
                                                String sourceFile) {
        List<BioSequence> result = new ArrayList<>();
        for (Map.Entry<String, DNASequence> entry : dnaMap.entrySet()) {
            DNASequence dna = entry.getValue();
            String header = headerOf(dna.getOriginalHeader(), dna.getDescription());
            // 头行第一段为序列名；头行全空时用 Map 的 key（accession）兜底
            result.add(new BioSequence(
                    headerName(header, entry.getKey()),
                    headerDescription(header),
                    dna.getSequenceAsString(),
                    BioSequence.Type.DNA,
                    sourceFile));
        }
        return result;
    }

    /** 把 BioJava 的蛋白质序列表转换成领域模型列表 */
    private static List<BioSequence> mapFromProtein(Map<String, ProteinSequence> proteinMap,
                                                    String sourceFile) {
        List<BioSequence> result = new ArrayList<>();
        for (Map.Entry<String, ProteinSequence> entry : proteinMap.entrySet()) {
            ProteinSequence protein = entry.getValue();
            String header = headerOf(protein.getOriginalHeader(), protein.getDescription());
            result.add(new BioSequence(
                    headerName(header, entry.getKey()),
                    headerDescription(header),
                    protein.getSequenceAsString(),
                    BioSequence.Type.PROTEIN,
                    sourceFile));
        }
        return result;
    }

    /**
     * 取序列的头行文本。
     *
     * <p>BioJava 里有两个候选字段，不同读入路径填的未必是同一个：
     * {@code getOriginalHeader()} 是原始头行（FASTA 的 '&gt;' 之后那串），
     * {@code getDescription()} 是描述字段。这里优先用原始头行，
     * 为空再退到描述——两个都空时调用方用 accession 兜底，
     * 保证界面上永远有名字可显示。</p>
     */
    private static String headerOf(String originalHeader, String description) {
        if (originalHeader != null && !originalHeader.isBlank()) {
            return originalHeader;
        }
        return description == null ? "" : description;
    }

    /**
     * 从 FASTA/GenBank 头行提取序列名（第一个空格前的部分）。
     * 例如 ">seqA Homo sapiens insulin" → "seqA"。
     */
    private static String headerName(String header, String fallbackId) {
        if (header == null || header.isBlank()) {
            return fallbackId;
        }
        header = header.trim();
        int space = header.indexOf(' ');
        return space > 0 ? header.substring(0, space) : header;
    }

    /** 从头行提取描述（第一个空格后的剩余部分，可为空串） */
    private static String headerDescription(String header) {
        if (header == null) {
            return "";
        }
        int space = header.trim().indexOf(' ');
        return space > 0 ? header.trim().substring(space + 1) : "";
    }
}
