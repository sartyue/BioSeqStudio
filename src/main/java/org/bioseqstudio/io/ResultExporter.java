package org.bioseqstudio.io;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.bioseqstudio.model.BioSequence;

/**
 * 结果导出器：把分析结果（文本报告、比对视图、Newick、序列集）写到磁盘。
 *
 * <p>与 {@link SequenceImporter} 对称——那个类负责"文件 → 领域对象"，
 * 本类负责"领域对象 / 结果文本 → 文件"。IO 边界统一收敛在 io 包，
 * 界面层只管选路径，不碰文件内容格式。</p>
 *
 * <p><strong>编码坑（Windows 必读）</strong>：全部显式使用
 * {@link StandardCharsets#UTF_8}。若用平台默认编码（Windows 中文环境为 GBK），
 * 含中文描述或中文注释的结果文件在 Linux/Mac 上打开会乱码，
 * 而本项目的分析结果恰好带中文摘要头。</p>
 *
 * @author yuesart
 */
public final class ResultExporter {

    /** FASTA 序列行宽（与 NCBI 惯例一致：60~80，取 70） */
    private static final int FASTA_LINE_WIDTH = 70;

    /** 工具类：禁止实例化 */
    private ResultExporter() {
    }

    /**
     * 写出文本结果（比对视图、翻译产物、统计报告、Newick 等）。
     * 内容若非以换行结尾会自动补齐（多数编辑器/工具对无尾换行的文件不友好）。
     *
     * @param target  目标文件路径
     * @param content 文本内容
     * @throws IOException 写入失败（父目录会自动创建）
     */
    public static void writeText(Path target, String content) throws IOException {
        String text = content.endsWith("\n") ? content : content + "\n";
        writeString(target, text);
    }

    /**
     * 写出 FASTA 文件（可含多条序列）。
     *
     * @param target    目标文件路径
     * @param sequences 待导出的序列列表
     * @throws IOException 写入失败
     */
    public static void writeFasta(Path target, List<BioSequence> sequences) throws IOException {
        writeString(target, buildFastaText(sequences));
    }

    /**
     * 生成 FASTA 文本（与写文件分离：便于界面预览、复制到剪贴板或将来上传云端）。
     *
     * <p>格式：头行 {@code >名称 描述}，序列按 {@value #FASTA_LINE_WIDTH}
     * 字符折行。描述为空时头行只写名称，不留尾随空格。</p>
     */
    public static String buildFastaText(List<BioSequence> sequences) {
        StringBuilder sb = new StringBuilder();
        for (BioSequence sequence : sequences) {
            sb.append('>').append(sequence.getName());
            if (!sequence.getDescription().isBlank()) {
                sb.append(' ').append(sequence.getDescription());
            }
            sb.append('\n');

            String residues = sequence.getSequence();
            for (int i = 0; i < residues.length(); i += FASTA_LINE_WIDTH) {
                sb.append(residues, i, Math.min(i + FASTA_LINE_WIDTH, residues.length()))
                        .append('\n');
            }
        }
        return sb.toString();
    }

    /**
     * 导出文件名的建议值：在基础名上补扩展名（已有扩展名则不重复添加）。
     *
     * @param baseName  基础名（不含扩展名，可含目录分隔符之外的安全字符）
     * @param extension 扩展名（含点，如 ".fasta"）
     */
    public static String suggestFileName(String baseName, String extension) {
        return baseName.toLowerCase().endsWith(extension.toLowerCase())
                ? baseName
                : baseName + extension;
    }

    /* ==================== 私有工具 ==================== */

    /**
     * 统一的写文件实现：自动建父目录 + UTF-8 编码。
     * 用户通过"另存为"选择深层新目录时，FileChooser 不会替我们创建。
     */
    private static void writeString(Path target, String text) throws IOException {
        Path parent = target.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.writeString(target, text, StandardCharsets.UTF_8);
    }
}
