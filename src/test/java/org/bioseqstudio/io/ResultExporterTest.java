package org.bioseqstudio.io;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.bioseqstudio.model.BioSequence;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 结果导出器单元测试（IO 层纯 Java，用 JUnit 的 @TempDir 写真实临时文件）。
 *
 * @author yuesart
 */
class ResultExporterTest {

    private static BioSequence dna(String name, String description, String sequence) {
        return new BioSequence(name, description, sequence, BioSequence.Type.DNA, "test.fasta");
    }

    /** 文本导出：UTF-8 编码 + 自动补尾换行 + 自动建父目录 */
    @Test
    @DisplayName("writeText → UTF-8 中文往返、尾换行、自动创建目录")
    void writeTextWithUtf8AndMissingDirectory(@TempDir Path tempDir) throws IOException {
        // 故意写到两级不存在的子目录里
        Path target = tempDir.resolve("a/b/结果.txt");
        ResultExporter.writeText(target, "序列 test 的 GC 含量：54.17%");

        assertTrue(Files.exists(target), "父目录应被自动创建");
        String content = Files.readString(target, StandardCharsets.UTF_8);
        assertTrue(content.contains("GC 含量：54.17%"), "中文与百分号应原样往返");
        assertTrue(content.endsWith("\n"), "应自动补尾换行");
    }

    /** 已有尾换行时不重复追加 */
    @Test
    @DisplayName("writeText → 不重复追加尾换行")
    void writeTextKeepsSingleTrailingNewline(@TempDir Path tempDir) throws IOException {
        Path target = tempDir.resolve("report.txt");
        ResultExporter.writeText(target, "line1\nline2\n");

        assertEquals("line1\nline2\n", Files.readString(target, StandardCharsets.UTF_8));
    }

    /** FASTA 文本：头行格式、70 字符折行、空描述不留尾随空格 */
    @Test
    @DisplayName("buildFastaText → 头行格式与 70 字符折行")
    void buildFastaText() {
        String longSequence = "ACGT".repeat(40);   // 160 bp，应折成 3 行（70/70/20）
        String text = ResultExporter.buildFastaText(List.of(
                dna("seqA", "first sequence", longSequence),
                dna("seqB", "", "ACGT")));

        String[] lines = text.split("\n");
        assertEquals(">seqA first sequence", lines[0], "头行 = >名称 空格 描述");
        assertEquals(70, lines[1].length(), "第一行满 70 字符");
        assertEquals(70, lines[2].length());
        assertEquals(20, lines[3].length(), "余下 20 字符");
        assertEquals(">seqB", lines[4], "空描述不留尾随空格");
        assertEquals("ACGT", lines[5]);
        assertFalse(text.contains(" \n"), "不应出现行尾空格");
    }

    /** FASTA 往返自检：导出后再导入，序列内容应完全一致 */
    @Test
    @DisplayName("buildFastaText → 折行不丢字符（长度守恒）")
    void fastaRoundTripLength() {
        String original = "ATGC".repeat(53);   // 212 bp
        String text = ResultExporter.buildFastaText(List.of(dna("s", "d", original)));

        String body = text.lines()
                .filter(line -> !line.startsWith(">"))
                .reduce("", String::concat);
        assertEquals(original, body, "折行只是排版，内容必须逐字符还原");
    }

    /** 写 FASTA 文件：默认使用平台行分隔符之外的显式 '\n'，且能按 UTF-8 读回 */
    @Test
    @DisplayName("writeFasta → 落盘内容可被 UTF-8 完整读回")
    void writeFastaFile(@TempDir Path tempDir) throws IOException {
        Path target = tempDir.resolve("out.fasta");
        ResultExporter.writeFasta(target, List.of(
                dna("基因1", "中文描述", "ACGTACGT"),
                dna("gene2", "", "TTTT")));

        String content = Files.readString(target, StandardCharsets.UTF_8);
        assertTrue(content.startsWith(">基因1 中文描述\n"), "中文名与描述应正常写入");
        assertTrue(content.contains(">gene2\nTTTT"), "第二条序列应完整");
    }

    /** 文件名建议：缺扩展名则补，已有则不重复补 */
    @Test
    @DisplayName("suggestFileName → 智能补扩展名")
    void suggestFileName() {
        assertEquals("tree-newick.nwk", ResultExporter.suggestFileName("tree-newick", ".nwk"));
        assertEquals("tree-newick.nwk", ResultExporter.suggestFileName("tree-newick.nwk", ".nwk"),
                "已有扩展名不应重复追加");
        assertEquals("msa-5seqs.TXT", ResultExporter.suggestFileName("msa-5seqs", ".TXT"));
    }
}
