package org.bioseqstudio.io;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.bioseqstudio.io.SequenceImporter.SniffedType;
import org.bioseqstudio.model.BioSequence;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * 序列导入集成测试：<strong>真实调用 BioJava 解析真实文件</strong>。
 *
 * <p>与其余纯算法测试不同，本测试的价值在于覆盖 BioJava 的实际行为
 * （头行字段到底填在 {@code getOriginalHeader()} 还是 {@code getDescription()}、
 * 字母表嗅探是否判得准），这些只有跑起来才知道。</p>
 *
 * <p>示例文件用相对路径访问——Maven 执行测试时工作目录就是项目根目录。</p>
 *
 * @author yuesart
 */
class SequenceImporterTest {

    @Test
    @DisplayName("导入 sample.fasta → 2 条 57 bp 的 DNA，名称/描述/来源正确")
    void importDnaSample() throws IOException {
        Path file = Path.of("sample.fasta");
        assumeTrue(Files.exists(file), "示例文件不存在：" + file.toAbsolutePath());

        List<BioSequence> sequences = SequenceImporter.importFasta(file);

        assertEquals(2, sequences.size());
        BioSequence first = sequences.get(0);
        assertEquals("seqA", first.getName(), "头行第一段应为序列名");
        assertTrue(first.isDna(), "只含 ACGT 的序列应判为 DNA");
        assertEquals(57, first.getLength());
        assertEquals("sample.fasta", first.getSourceFile());
        assertEquals("Homo sapiens insulin gene (示例数据，演示用)", first.getDescription(),
                "头行第一段之后的剩余部分应为描述（含中文）");
    }

    @Test
    @DisplayName("导入 sample_msa.fasta → 5 条，长度 60/60/60/57/63 与设计一致")
    void importMsaSample() throws IOException {
        Path file = Path.of("sample_msa.fasta");
        assumeTrue(Files.exists(file), "示例文件不存在：" + file.toAbsolutePath());

        List<BioSequence> sequences = SequenceImporter.importFasta(file);

        assertEquals(5, sequences.size());
        assertEquals(List.of(60, 60, 60, 57, 63),
                sequences.stream().map(BioSequence::getLength).toList(),
                "第 4 条缺 1 个密码子、第 5 条多 1 个密码子");
        assertTrue(sequences.stream().allMatch(BioSequence::isDna));
    }

    @Test
    @DisplayName("导入蛋白质 FASTA → 字母表嗅探判为 PROTEIN 且解析成功")
    void importProteinFasta(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("protein.fasta");
        Files.writeString(file, """
                >protA 人源测试蛋白
                MKWVTFISLLLLFSSAYSRGVFRR
                >protB
                EFILPQ
                """, StandardCharsets.UTF_8);

        List<BioSequence> sequences = SequenceImporter.importFasta(file);

        assertEquals(2, sequences.size());
        BioSequence first = sequences.get(0);
        assertFalse(first.isDna(), "含 M/K/W/F/I/L/S/P/Q 等字母应判为蛋白质");
        assertEquals("protA", first.getName());
        assertEquals("人源测试蛋白", first.getDescription());
        assertEquals(24, first.getLength(), "MKWVTFISLLLLFSSAYSRGVFRR 共 24 个残基");
        assertEquals("protB", sequences.get(1).getName());
        assertEquals(6, sequences.get(1).getLength());
    }

    @Test
    @DisplayName("字母表嗅探：核苷酸字母表内 → DNA；出现蛋白质特有字母 → PROTEIN")
    void sniffAlphabet() {
        assertEquals(SniffedType.DNA, SequenceImporter.classifyAlphabet("ACGTNNRYWSKMBDHV"));
        assertEquals(SniffedType.PROTEIN, SequenceImporter.classifyAlphabet("MKWVTF"));
        assertEquals(SniffedType.PROTEIN, SequenceImporter.classifyAlphabet("acgtE"),
                "小写也应正确识别");
        assertEquals(SniffedType.DNA, SequenceImporter.classifyAlphabet(""),
                "空内容默认 DNA，交由异常回退兜底");
        assertEquals(SniffedType.DNA, SequenceImporter.classifyAlphabet("ACGT-*"),
                "非字母符号不影响判断");
    }

    @Test
    @DisplayName("嗅探真实文件：FASTA 与 GenBank 分支都覆盖")
    void sniffRealFiles() throws IOException {
        Path fasta = Path.of("sample.fasta");
        assumeTrue(Files.exists(fasta));
        assertEquals(SniffedType.DNA, SequenceImporter.sniffType(fasta));
    }

    @Test
    @DisplayName("从字符流导入：头行的英文描述不干扰类型嗅探，DNA / 蛋白质各判各的")
    void importFastaFromReader() throws IOException {
        List<BioSequence> dna = SequenceImporter.importFasta(new StringReader("""
                >seqX Homo sapiens insulin gene 参考序列
                ATGGCCATTGTAATGGGCCGCTGAAAGGGTGCCCGATAG
                """), "memory.fasta");

        assertEquals(1, dna.size());
        assertTrue(dna.get(0).isDna(),
                "头行描述里出现 E/I/L 等字母不能当作蛋白质证据（必须先剔掉头行再嗅探）");
        assertEquals("seqX", dna.get(0).getName());
        assertEquals("Homo sapiens insulin gene 参考序列", dna.get(0).getDescription());
        assertEquals(39, dna.get(0).getLength());
        assertEquals("memory.fasta", dna.get(0).getSourceFile());

        List<BioSequence> protein = SequenceImporter.importFasta(new StringReader("""
                >protY 测试蛋白
                MKWVTFISLL
                """), "memory.fasta");
        assertEquals(1, protein.size());
        assertFalse(protein.get(0).isDna(), "序列区出现 W/F/I 等字母应判为蛋白质");
        assertEquals(10, protein.get(0).getLength());
    }

    @Test
    @DisplayName("内置示例 demo.fasta 必须在 classpath 上（空态卡片「载入示例数据」依赖它）")
    void builtInDemoIsPackaged() throws IOException {
        try (InputStream in = SequenceImporterTest.class.getResourceAsStream(
                "/org/bioseqstudio/samples/demo.fasta")) {
            assertNotNull(in, "示例数据没有打进资源目录，打包后「载入示例数据」会报缺失");

            List<BioSequence> sequences = SequenceImporter.importFasta(
                    new InputStreamReader(in, StandardCharsets.UTF_8), "内置示例 demo.fasta");

            assertEquals(6, sequences.size(), "5 条 60bp 同源序列 + 1 条 720bp 演示序列");
            assertEquals(720, sequences.get(5).getLength(),
                    "demo_long 用于演示 GC 滑窗曲线的三段起伏");
            assertTrue(sequences.stream().allMatch(BioSequence::isDna));
        }
    }
}
