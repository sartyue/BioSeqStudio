package org.bioseqstudio.algorithm;

/**
 * 比对计分方案（简单线性计分）。
 *
 * <p>参数含义：碱基/氨基酸相同记 match 分；不同记 mismatch 分；
 * 引入一个空位记 gap 分（线性空位罚分，即仿射罚分的简化形式）。</p>
 *
 * <p>DNA 默认值 (2, -1, -2)：比对结果与 BLAST 系工具的直觉一致
 * （两个错配 ≈ 一个空位的代价）。蛋白质的默认值是简化的恒等计分，
 * 论文对比时可升级为 BLOSUM62 替换矩阵（BioJava 已内置），
 * 接口不变，只需替换打分函数。</p>
 *
 * @param match    相同字符得分
 * @param mismatch 不同字符得分
 * @param gap      每个空位得分（负数）
 */
public record ScoringScheme(int match, int mismatch, int gap) {

    /** DNA 默认计分方案：match +2 / mismatch -1 / gap -2 */
    public static final ScoringScheme DNA_DEFAULT = new ScoringScheme(2, -1, -2);

    /** 蛋白质默认计分方案（简化恒等计分，后续可换 BLOSUM62） */
    public static final ScoringScheme PROTEIN_DEFAULT = new ScoringScheme(2, -1, -2);
}
