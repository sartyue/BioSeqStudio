package org.bioseqstudio.algorithm;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Motif 查找器：在序列中定位模式串的全部出现位置。
 *
 * <p>特性：</p>
 * <ul>
 *   <li><b>IUPAC 简并码</b>：模式串可使用 R/Y/S/W/K/M/B/D/H/V/N 等简并码
 *       （如 TATAWAA、CAYNG），N 匹配任意碱基；普通字符只精确匹配自身；</li>
 *   <li><b>忽略大小写</b>：序列与模式串均按大写比较，用户输入 aTg 也能命中 AtG；</li>
 *   <li><b>重叠匹配</b>：命中后仅前进 1 位继续找（"AA" 在 "AAAA" 中报 3 处），
 *       生物学上重叠位点同样有分析价值；</li>
 *   <li><b>单链语义</b>：只查给定单链；如需查反义链，调用方先取反向互补串再调用。</li>
 * </ul>
 *
 * <p>纯静态工具类，无状态，方便单元测试与未来移植到其他视图。</p>
 *
 * @author yuesart
 */
public final class MotifSearcher {

    /** IUPAC 简并码 → 匹配的碱基集合（含 U，兼容 RNA 序列） */
    private static final Map<Character, String> IUPAC = Map.ofEntries(
            Map.entry('A', "A"), Map.entry('C', "C"), Map.entry('G', "G"),
            Map.entry('T', "T"), Map.entry('U', "T"),
            Map.entry('R', "AG"),            // 嘌呤
            Map.entry('Y', "CT"),            // 嘧啶
            Map.entry('S', "CG"),            // 强（3 氢键）
            Map.entry('W', "AT"),            // 弱（2 氢键）
            Map.entry('K', "GT"),            // 酮基
            Map.entry('M', "AC"),            // 氨基
            Map.entry('B', "CGT"),           // 非 A
            Map.entry('D', "AGT"),           // 非 C
            Map.entry('H', "ACT"),           // 非 G
            Map.entry('V', "ACG"),           // 非 T
            Map.entry('N', "ACGTU"));        // 任意

    private MotifSearcher() {
        // 工具类禁止实例化
    }

    /**
     * 查找 motif 的全部出现位置（重叠计入，忽略大小写，支持 IUPAC）。
     *
     * @param sequence 目标序列（原样使用，不做清洗）
     * @param motif    模式串，支持 IUPAC 简并码；空串/null 返回空列表
     * @return 命中区间列表，每个元素为 {@code [start, end)}，按位置升序
     */
    public static List<int[]> find(String sequence, String motif) {
        List<int[]> hits = new ArrayList<>();
        if (sequence == null || motif == null || motif.isEmpty()
                || motif.length() > sequence.length()) {
            return hits;
        }
        String seq = sequence.toUpperCase();
        String pat = motif.toUpperCase();

        outer:
        for (int i = 0; i <= seq.length() - pat.length(); i++) {
            for (int j = 0; j < pat.length(); j++) {
                if (!matches(seq.charAt(i + j), pat.charAt(j))) {
                    continue outer;
                }
            }
            hits.add(new int[]{i, i + pat.length()});
        }
        return hits;
    }

    /**
     * 单字符匹配判断：IUPAC 简并码要求目标碱基在允许集合内（N 匹配任意碱基）；
     * 非 IUPAC 字符退化为精确匹配（保持对蛋白质序列/任意 motif 的兼容）。
     */
    private static boolean matches(char base, char patChar) {
        String allowed = IUPAC.get(patChar);
        if (allowed == null) {
            return base == patChar;
        }
        return allowed.indexOf(base) >= 0;
    }
}
