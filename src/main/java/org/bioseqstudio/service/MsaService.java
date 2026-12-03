package org.bioseqstudio.service;

import java.util.List;

import org.bioseqstudio.algorithm.MsaResult;
import org.bioseqstudio.algorithm.MsaStrategy;
import org.bioseqstudio.algorithm.ProgressiveMsa;
import org.bioseqstudio.model.BioSequence;

import javafx.concurrent.Service;
import javafx.concurrent.Task;

/**
 * 多序列比对后台服务（Service 层第三个成员）。
 *
 * <p>策略通过构造注入——默认 {@link ProgressiveMsa}，将来换成
 * "调用 MAFFT 命令行"的 {@code ExternalEngineMsa} 时，本类与
 * Controller 都无需改动（Strategy 模式的价值所在）。</p>
 *
 * <p>进度：算法层把"两两比对 + 剖面合并"折算成统一刻度上报，
 * 直接桥接到 Task 的 updateProgress（跨线程安全）。</p>
 *
 * @author yuesart
 */
public class MsaService extends Service<MsaResult> {

    /** 参与比对的序列（界面层已校验数量与类型） */
    private final List<BioSequence> sequences;

    /** 比对策略 */
    private final MsaStrategy strategy;

    /** 便捷构造：使用默认的渐进式比对策略 */
    public MsaService(List<BioSequence> sequences) {
        this(sequences, new ProgressiveMsa());
    }

    /** 完整构造：注入自定义策略（对比实验 / 外部引擎） */
    public MsaService(List<BioSequence> sequences, MsaStrategy strategy) {
        this.sequences = List.copyOf(sequences);
        this.strategy = strategy;
    }

    @Override
    protected Task<MsaResult> createTask() {
        return new Task<>() {
            @Override
            protected MsaResult call() {
                updateMessage("渐进式多序列比对...");
                return strategy.align(sequences, (done, total) -> updateProgress(done, total));
            }
        };
    }
}
