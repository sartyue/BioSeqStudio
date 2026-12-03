package org.bioseqstudio.algorithm;

import java.util.List;

import org.bioseqstudio.model.BioSequence;

/**
 * 多序列比对策略（Strategy 模式）。
 *
 * <p>引入这层抽象的目的是<strong>把"算法选择"变成运行时可替换的插拔件</strong>：
 * <ul>
 *   <li>{@link ProgressiveMsa}：本项目的默认实现（纯 Java 渐进式比对）；</li>
 *   <li>将来可加 {@code ExternalEngineMsa}：用 ProcessBuilder 调
 *       MAFFT / MUSCLE / Clustal Omega 命令行，读取其输出再解析；
 *       "自研 vs 外部引擎"的精度与耗时对比正是论文里技术路线
 *       对比实验的现成素材。</li>
 * </ul>
 * 界面层只依赖本接口 + {@link MsaService}，换引擎不改一行 UI 代码——
 * 这就是开闭原则在算法层的落地。</p>
 *
 * @author yuesart
 */
public interface MsaStrategy {

    /**
     * 执行多序列比对。
     *
     * @param sequences 待比对序列（≥2 条，须同类型；界面层负责校验）
     * @param progress  进度回调（可为 null）
     * @return 比对结果（行顺序与输入顺序一致）
     */
    MsaResult align(List<BioSequence> sequences, ProgressCallback progress);

    /** 策略显示名（用于界面标题与日志） */
    String name();
}
