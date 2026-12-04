package net.kick.bis.wrench.structure.link.multiple.chain;

/*
 * 层次：通用类型层（l4d2_mod_tool-types）—— 业务编排框架（wrench）。
 * 职责：环形双向链表的操作契约，定义首尾增删、按索引获取与打印。
 * 使用方：SimpleLinkedList 实现；由 BusinessLinkedList 继承使用。
 */

/**
 * 双向链表接口，定义首尾增删、按索引获取等基础操作。
 */
public interface ILink<E> extends Coll{

    /**
     * 追加到尾部。
     *
     * @param e 元素
     * @return 恒为 true
     */
    boolean add(E e);

    /**
     * 插入到头部。
     *
     * @param e 元素
     * @return 恒为 true
     */
    boolean addFirst(E e);

    /**
     * 追加到尾部（与 add 等价）。
     *
     * @param e 元素
     * @return 恒为 true
     */
    boolean addLast(E e);

    /**
     * 取头元素，空链返回 null。
     *
     * @return 头元素
     */
    E first();

    /**
     * 取尾元素，空链返回 null。
     *
     * @return 尾元素
     */
    E last();

    /**
     * 删除头元素，空链返回 false。
     *
     * @return 是否删除成功
     */
    boolean removeFirst();

    /**
     * 删除尾元素，空链返回 false。
     *
     * @return 是否删除成功
     */
    boolean removeLast();

    /**
     * 删除首个 equals 匹配的元素。
     *
     * @param e 目标元素
     * @return 是否找到并删除
     */
    boolean remove(E e);

    /**
     * 弹出头元素（取出后删除）。
     *
     * @return 原头元素，空链返回 null
     */
    default E popFirst(){
        E first = first();
        removeFirst();
        return first;
    }

    /**
     * 弹出尾元素（取出后删除）。
     *
     * @return 原尾元素，空链返回 null
     */
    default E popLast(){
        E last = last();
        removeLast();
        return last;
    }

    /**
     * 按索引取元素（从 0 开始，环形遍历）。
     *
     * @param index 索引
     * @return 元素；空链或索引越界返回 null
     */
    E get(int index);

    /**
     * 打印链表内容到标准输出（调试用）。
     */
    void printLinkList();
}
