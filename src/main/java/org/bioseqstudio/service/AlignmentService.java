package org.bioseqstudio.service;

import org.bioseqstudio.algorithm.AlignmentResult;
import org.bioseqstudio.algorithm.PairwiseAligner;
import org.bioseqstudio.algorithm.ScoringScheme;
import org.bioseqstudio.model.BioSequence;

import javafx.concurrent.Service;
import javafx.concurrent.Task;

/**
 * 双序列比对后台服务。
 *
 * <p>这是 Service 层的第一个成员，示范了整个项目的线程模型：
 * 比对是 CPU 密集操作（O(n×m)），绝不能在 FX Application Thread
 * 上执行，否则界面冻结。javafx.concurrent.Service 的价值：
 * <ul>
 *   <li>start()/restart() 每次调用都重新回调 createTask()，可重复使用；</li>
 *   <li>progressProperty / stateProperty 已做线程封送，在后台线程调
 *       updateProgress() 会自动安全地通知 FX 线程上的监听器；</li>
 *   <li>setOnSucceeded / setOnFailed 直接在 FX 线程回调，可安全更新 UI。</li>
 * </ul></p>
 *
 * <p>注意：Service 一次只能跑一个任务，Controller 侧用
 * {@code isRunning()} 防止并发重复启动。</p>
 *
 * @author yuesart
 */
public class AlignmentService extends Service<AlignmentResult> {

    /** 待比对的序列 A */
    private final BioSequence sequenceA;

    /** 待比对的序列 B */
    private final BioSequence sequenceB;

    /** 计分方案（构造时根据序列类型自动选择默认值） */
    private final ScoringScheme scheme;

    /**
     * 便捷构造：按序列类型自动选择计分方案
     * （两条 DNA → DNA_DEFAULT，否则 → PROTEIN_DEFAULT）。
     */
    public AlignmentService(BioSequence sequenceA, BioSequence sequenceB) {
        this(sequenceA, sequenceB,
                sequenceA.isDna() && sequenceB.isDna()
                        ? ScoringScheme.DNA_DEFAULT
                        : ScoringScheme.PROTEIN_DEFAULT);
    }

    /** 完整构造：允许调用方注入自定义计分（如换 BLOSUM62） */
    public AlignmentService(BioSequence sequenceA, BioSequence sequenceB,
                            ScoringScheme scheme) {
        this.sequenceA = sequenceA;
        this.sequenceB = sequenceB;
        this.scheme = scheme;
    }

    /**
     * 每次调用 start()/restart() 时由框架回调。
     * Task 在后台线程执行 call()，算法层的进度回调
     * 通过方法引用桥接到 updateProgress()。
     */
    @Override
    protected Task<AlignmentResult> createTask() {
        return new Task<>() {
            @Override
            protected AlignmentResult call() {
                updateMessage("构建比对矩阵...");
                return PairwiseAligner.align(
                        sequenceA.getSequence(),
                        sequenceB.getSequence(),
                        scheme,
                        (currentRow, totalRows) -> updateProgress(currentRow, totalRows));
            }
        };
    }
}
