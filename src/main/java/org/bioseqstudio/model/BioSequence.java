package org.bioseqstudio.model;

/**
 * 序列领域模型：表示一条导入的生物序列（骨架阶段的最小完备实体）。
 *
 * <p>设计说明：这里刻意不持有 BioJava 的对象引用，只存不可变的纯数据。
 * 好处是 Domain 层零第三方依赖，序列的展示、统计、比对都基于同一份
 * 纯 Java 数据，便于单元测试与后续持久化。</p>
 *
 * @author yuesart
 */
public class BioSequence {

    /** 序列大类：DNA 或 蛋白质 */
    public enum Type {
        DNA("DNA"), PROTEIN("Protein");

        private final String label;

        Type(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    /** 序列名（FASTA 头行第一个空格前的部分，如 "seqA"） */
    private final String name;

    /** 序列描述（头行第一个空格后的剩余部分，可能为空串） */
    private final String description;

    /** 序列内容（大写字母，不含空白与换行） */
    private final String sequence;

    /** 序列类型 */
    private final Type type;

    /** 来源文件名（用于资源树展示与追溯） */
    private final String sourceFile;

    public BioSequence(String name, String description, String sequence,
                        Type type, String sourceFile) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("序列名不能为空");
        }
        if (sequence == null || sequence.isBlank()) {
            throw new IllegalArgumentException("序列内容不能为空：" + name);
        }
        this.name = name;
        this.description = description == null ? "" : description.trim();
        this.sequence = sequence.toUpperCase().replaceAll("\\s", "");
        this.type = type;
        this.sourceFile = sourceFile;
    }

    /* ==================== 查询方法 ==================== */

    /** 序列长度（碱基数 / 氨基酸数） */
    public int getLength() {
        return sequence.length();
    }

    /** 是否为 DNA 序列 */
    public boolean isDna() {
        return type == Type.DNA;
    }

    /**
     * 资源树节点显示标签：名称 + 长度（带单位），
     * 例如 "seqA  216 bp"。
     */
    public String getDisplayLabel() {
        return String.format("%s  %d %s", name, getLength(), isDna() ? "bp" : "aa");
    }

    /* ==================== Getter ==================== */

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public String getSequence() {
        return sequence;
    }

    public Type getType() {
        return type;
    }

    public String getSourceFile() {
        return sourceFile;
    }
}
