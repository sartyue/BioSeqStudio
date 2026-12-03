package org.bioseqstudio.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 进化树节点（领域模型，可变的装配型结构）。
 *
 * <p>设计说明：建树算法（UPGMA）在聚类过程中逐层拼装节点，
 * 因此这里用轻量可变对象而非 record。树一旦建好即视为只读——
 * 视图层（TreeCanvas）只读取 name / children / branchLength / height。</p>
 *
 * <p>两个字段的区别务必分清（论文配图建议标注）：
 * <ul>
 *   <li>{@code branchLength}：本节点到<strong>父节点</strong>的枝长（Newick 冒号后的值）；</li>
 *   <li>{@code height}：本节点距叶子的<strong>总高度</strong>（UPGMA 聚类高度，
 *       超度量树的内涵），枝长 = 父 height − 子 height。</li>
 * </ul></p>
 *
 * <p>本类不持有任何绘制代码——进化树可视化（Canvas 矩形谱系图）
 * 在视图层 {@code TreeCanvas} 中实现，Newick 输出在这里是因为它属于
 * "树的序列化"，与展示无关（可直接写文件、被 iTOL/MEGA 等工具读取）。</p>
 *
 * @author yuesart
 */
public class PhyloTree {

    /** 节点名：叶子为序列名，内部节点为 null（Newick 输出时省略） */
    private final String name;

    /** 子节点列表（叶子为空列表） */
    private final List<PhyloTree> children = new ArrayList<>();

    /** 到父节点的枝长（根节点无意义，保持 0） */
    private double branchLength;

    /** 本节点的聚类高度（叶子为 0；UPGMA 每次合并取两簇距离的一半） */
    private double height;

    /** 私有构造：统一通过工厂方法创建，防止绕过装配逻辑 */
    private PhyloTree(String name) {
        this.name = name;
    }

    /** 工厂方法：创建叶子节点 */
    public static PhyloTree leaf(String name) {
        return new PhyloTree(name);
    }

    /** 工厂方法：创建内部（祖先）节点 */
    public static PhyloTree internal() {
        return new PhyloTree(null);
    }

    /** 挂一个子节点（建树算法装配用） */
    public void addChild(PhyloTree child) {
        children.add(child);
    }

    /* ==================== 查询 ==================== */

    public String getName() {
        return name;
    }

    /** 子节点只读视图（防止视图层意外修改树结构） */
    public List<PhyloTree> getChildren() {
        return Collections.unmodifiableList(children);
    }

    public double getBranchLength() {
        return branchLength;
    }

    public void setBranchLength(double branchLength) {
        this.branchLength = branchLength;
    }

    public double getHeight() {
        return height;
    }

    public void setHeight(double height) {
        this.height = height;
    }

    public boolean isLeaf() {
        return children.isEmpty();
    }

    /** 叶子（分类单元）总数 */
    public int leafCount() {
        if (isLeaf()) {
            return 1;
        }
        return children.stream().mapToInt(PhyloTree::leafCount).sum();
    }

    /**
     * 序列化为 Newick 格式（带枝长，保留 5 位小数；根节点省略枝长）。
     *
     * <p>示例：{@code ((C:1.00000,D:1.00000):3.00000,(A:2.00000,B:2.00000));}</p>
     *
     * <p>注意：这是面向课程规模的简化实现，未处理名字里含
     * 空格/括号/逗号等 Newick 特殊字符的转义——真实工具需按
     * 规范加单引号。改进点可写进论文"局限与展望"。</p>
     */
    public String toNewick() {
        StringBuilder sb = new StringBuilder();
        write(sb, this, true);
        return sb.append(';').toString();
    }

    /** Newick 递归写入：叶子直接写名，内部节点写 (child,child,...)，再补枝长（根省略） */
    private static void write(StringBuilder sb, PhyloTree node, boolean isRoot) {
        if (node.isLeaf()) {
            sb.append(node.name);
        } else {
            sb.append('(');
            for (int i = 0; i < node.children.size(); i++) {
                if (i > 0) {
                    sb.append(',');
                }
                write(sb, node.children.get(i), false);
            }
            sb.append(')');
        }
        if (!isRoot) {
            sb.append(':').append(String.format("%.5f", node.branchLength));
        }
    }
}
