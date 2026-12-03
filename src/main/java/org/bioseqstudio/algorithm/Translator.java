package org.bioseqstudio.algorithm;

import java.util.List;

import org.biojava.nbio.core.exceptions.CompoundNotFoundException;
import org.biojava.nbio.core.sequence.DNASequence;
import org.biojava.nbio.core.sequence.ProteinSequence;
import org.biojava.nbio.core.sequence.RNASequence;
import org.biojava.nbio.core.sequence.compound.NucleotideCompound;
import org.biojava.nbio.core.sequence.template.SequenceView;

/**
 * DNA → 蛋白质翻译器（基于 BioJava 标准密码子表）。
 *
 * <p>翻译流程遵循中心法则：DNA（前导链 5'→3'）→ mRNA（转录）→ 蛋白质（翻译）。
 * BioJava 的 TranscriptionEngine 默认使用标准遗传密码（NCBI 表 1）。</p>
 *
 * <h3>终止密码子的真实语义（实测结论，不是想当然）</h3>
 * <p>下面这张表是实际跑 BioJava 7.1.1 得到的（并对比过
 * {@code trimStop(false)} / {@code stopAtStopCodons(false)} 的配置，结果完全一致）：</p>
 * <pre>
 * DNA             默认引擎    说明
 * ATGTAA       →  M         末尾终止密码子被裁剪，不输出 '*'
 * ATGTAAATGGCG →  M*MA      内部终止密码子译为 '*'，且翻译继续
 * ATGTGATAA    →  M*        TGA 译 '*'，末尾 TAA 仍被裁剪
 * ATGNNNTAA    →  MX        N 密码子译为 X（未知残基）
 * ATGG         →  M         末尾不足 3 碱基的密码子被截断忽略
 * </pre>
 * <p>三个必须写清楚的结论：
 * <ol>
 *   <li>末尾的终止密码子会被<strong>裁掉</strong>，所以一条正常的 CDS
 *       （...TAA 结尾）翻译结果里往往一个 '*' 都没有——这不是 bug；</li>
 *   <li>内部终止密码子译成 '*' 且<strong>继续翻译</strong>（不做提前终止），
 *       因此全读框翻译可用于找 ORF；</li>
 *   <li>含 N 的密码子译为 X。</li>
 * </ol>
 * 界面若要判断"这条序列是不是完整的 CDS"，请看
 * {@link #endsWithStopCodon(String)}，而不是数 '*' 的个数。</p>
 *
 * <p>可扩展方向（论文亮点）：六框翻译 —— 对前导链 0/1/2 三个读框 +
 * 反向互补链三个读框分别调用 translate()，用
 * {@link #translateReverseComplement(String)} 即得反向互补链的结果。</p>
 *
 * @author yuesart
 */
public final class Translator {

    /** 三种终止密码子（DNA 形式） */
    private static final List<String> STOP_CODONS = List.of("TAA", "TAG", "TGA");

    /** 工具类：禁止实例化 */
    private Translator() {
    }

    /**
     * 将 DNA 序列按读框 1（从第一个碱基开始）翻译为蛋白质序列。
     *
     * @param dnaSequence DNA 序列（大小写均可）
     * @return 蛋白质序列字符串，终止密码子记为 '*'；空序列返回空串
     * @throws CompoundNotFoundException 序列含 DNA 字母表之外的非法字符
     */
    public static String translate(String dnaSequence) throws CompoundNotFoundException {
        String dna = dnaSequence == null ? "" : dnaSequence.toUpperCase().replaceAll("\\s", "");

        // 截掉末尾不足一个完整密码子（3 nt）的部分
        int usableLength = dna.length() - dna.length() % 3;
        if (usableLength == 0) {
            return "";
        }

        // 1. DNA → mRNA（转录：T 替换为 U）
        DNASequence coding = new DNASequence(dna.substring(0, usableLength));
        RNASequence mrna = coding.getRNASequence();

        // 2. mRNA → 蛋白质（翻译：标准密码子表，遇终止密码子输出 '*'）
        ProteinSequence protein = mrna.getProteinSequence();

        return protein.getSequenceAsString();
    }

    /**
     * 反向互补链翻译（读框 1）。用于查看另一条链上的开放阅读框，
     * 也是六框翻译的基础组件。
     *
     * @param dnaSequence DNA 序列（大小写均可）
     * @return 反向互补链按读框 1 翻译的蛋白质序列
     * @throws CompoundNotFoundException 序列含非法字符
     */
    public static String translateReverseComplement(String dnaSequence)
            throws CompoundNotFoundException {
        String dna = dnaSequence == null ? "" : dnaSequence.toUpperCase().replaceAll("\\s", "");
        if (dna.isEmpty()) {
            return "";
        }
        // BioJava 的 getReverseComplement()：互补并反向（5'↔3'）。
        // 注意返回类型是 SequenceView<NucleotideCompound>（序列的"视图"），
        // 不是 DNASequence —— 视图同样支持 getSequenceAsString()，取字符串即可。
        SequenceView<NucleotideCompound> reverse = new DNASequence(dna).getReverseComplement();
        return translate(reverse.getSequenceAsString());
    }

    /**
     * 计算指定读框下序列的有效翻译长度（即可整除 3 的部分）。
     * 供六框翻译时计算偏移后的可用长度。
     *
     * @param sequence 原始序列
     * @param frame    读框（1、2、3，表示跳过前 frame-1 个碱基）
     * @return 该读框下可翻译的碱基数
     */
    public static int usableLength(String sequence, int frame) {
        int offset = Math.max(0, Math.min(2, frame - 1));
        int len = sequence.length() - offset;
        return Math.max(0, len - len % 3);
    }

    /**
     * 判断序列是否以终止密码子结尾（TAA / TAG / TGA）。
     *
     * <p>用途：界面要回答"这条序列是不是完整的编码序列"。
     * 由于 BioJava 会裁掉末尾终止密码子（见类注释的实测表），
     * 数翻译结果里 '*' 的个数是判断不出来的，必须直接看原始碱基。</p>
     *
     * @param dnaSequence DNA 序列（大小写均可）
     * @return 长度是 3 的倍数且最后 3 个碱基为终止密码子时返回 true
     */
    public static boolean endsWithStopCodon(String dnaSequence) {
        if (dnaSequence == null) {
            return false;
        }
        String dna = dnaSequence.toUpperCase().replaceAll("\\s", "");
        if (dna.length() < 3 || dna.length() % 3 != 0) {
            return false;
        }
        return STOP_CODONS.contains(dna.substring(dna.length() - 3));
    }
}
