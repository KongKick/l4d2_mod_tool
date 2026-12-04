package net.kick.bis.wrench.structure.link.multiple.chain;

/*
 * 层次：通用类型层（l4d2_mod_tool-types）—— 业务编排框架（wrench）。
 * 职责：链表的元素数量契约接口。
 * 使用方：ILink、SimpleLinkedList 实现，仅服务 wrench 责任链内部。
 */

/**
 * 集合基础接口，仅约定元素数量判断。
 */
public interface Coll {

    /**
     * 元素个数。
     *
     * @return 当前链表节点数
     */
    int size();

    /**
     * 是否为空。
     *
     * @return size()==0
     */
    default boolean isEmpty(){
        return size()==0;
    }
}
