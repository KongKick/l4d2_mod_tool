package net.kick.bis.wrench.structure.link.multiple.chain;

import java.util.Objects;
import java.util.UUID;

/*
 * 层次：通用类型层（l4d2_mod_tool-types）—— 业务编排框架（wrench）。
 * 职责：环形双向链表的自研实现（非 JDK LinkedList），为责任链提供 head/tail/size 与顺序遍历能力。
 * 使用方：BusinessLinkedList 继承；仅被 agent 装配链路间接使用。
 * 说明：首尾相连（head.prev == tail、tail.next == head），因此遍历必须依赖 size 计数，不能以 null 判断结束。
 */

/**
 * 环形双向链表的简单实现，供业务责任链按顺序挂载处理器使用。
 */
public class SimpleLinkedList<E> implements ILink<E>{



    /**
     * 链表节点：持有元素与前后指针（环形，故单节点时 prev/next 指向自身）。
     *
     * @param <E> 元素类型
     */
    protected static class Node<E>{

        /**
         * 元素
         */
        E element;

        /**
         * 下一个节点
         */
        Node<E> next;

        /**
         * 上个节点
         */
        Node<E> prev;

        public Node(E e,Node<E> next,Node<E> prev){
            this.element = e;
            this.next = next;
            this.prev = prev;
        }

        public Node(E e){
            this.element = e;
        }
    }

    /** 链表名称，默认 "Link_<随机UUID>"，仅用于 printLinkList 输出 */
    protected String name;

    /** 当前节点数（环形结构无法用 null 判定末尾，必须单独计数） */
    protected int size;

    /** 头节点；空链为 null */
    protected Node<E> head;

    /** 尾节点；空链为 null */
    protected Node<E> tail;

    /**
     * 创建匿名链表，名称自动生成为 Link_<UUID>。
     */
    public SimpleLinkedList(){
        this.name = String.join("_","Link",UUID.randomUUID().toString());
    }

    /**
     * 创建具名链表。
     *
     * @param name 链表名称
     */
    public SimpleLinkedList(String name){
        this.name = name;
    }

    /**
     * 获取链表名称。
     *
     * @return 名称
     */
    public String getName() {
        return name;
    }

    /**
     * 把节点挂到头部，并维护环形指针与 size。
     *
     * @param node 待插入节点
     */
    private void linkFirst(Node<E> node){
        if (head==null){
            node.prev = node;
            node.next = node;
            tail = node;
            head = node;
            ++size;
            return;
        }

        Node<E> hPrev = head.prev;
        node.prev = hPrev;
        node.next = head;
        head.prev = node;
        head = node;
        hPrev.next = head;
        ++size;
    }

    /**
     * 把节点挂到尾部，并维护环形指针与 size。
     *
     * @param node 待插入节点
     */
    private void linkLast(Node<E> node){
        if (tail==null){
            node.prev = node;
            node.next = node;
            tail = node;
            head = node;
            ++size;
            return;
        }

        Node<E> tNext = tail.next;
        node.next = tNext;
        node.prev = tail;
        tail.next = node;
        tail = node;
        tNext.prev = tail;
        ++size;
    }

    @Override
    public int size() {
        return size;
    }

    @Override
    public boolean add(E e) {
        linkLast(new Node<>(e));
        return true;
    }

    @Override
    public boolean addFirst(E e) {
        linkFirst(new Node<>(e));
        return true;
    }

    @Override
    public boolean addLast(E e) {
        linkLast(new Node<>(e));
        return true;
    }

    @Override
    public E first() {
        if (Objects.isNull(head)) return null;
        return head.element;
    }

    @Override
    public E last() {
        if (Objects.isNull(tail)) return null;
        return tail.element;
    }

    @Override
    public boolean removeFirst() {
        if (Objects.isNull(head)) return false;
        return remove(head.element);
    }

    @Override
    public boolean removeLast() {
        if (Objects.isNull(tail)) return false;
        return remove(tail.element);
    }

    @Override
    public boolean remove(E e) {
        if (Objects.isNull(e)) return false;

        if (isEmpty()) return false;

        if (size==1){
            if (head.element.equals(e)){
                head = null;
                tail = null;
                --size;
                return true;
            }
            return false;
        }

        Node<E> current = head;
        boolean firstRemoved = head.element.equals(e);
        boolean lastRemoved = tail.element.equals(e);

        for (int i = 0; i < size; i++) {
            if (current.element.equals(e)){
                Node<E> prev = current.prev;
                Node<E> next = current.next;
                prev.next = current.next;
                next.prev = current.prev;
                if (firstRemoved){
                    head = next;
                }

                if (lastRemoved){
                    tail = prev;
                }
                --size;
                return true;
            }
            current = current.next;
        }
        return false;
    }

    @Override
    public E get(int index) {
        if (isEmpty()) return null;
        Node<E> current = head;
        for (int i = 0; i < size; i++) {
            if (i==index){
                return current.element;
            }
            current = current.next;
        }
        return null;
    }

    @Override
    public String toString() {
        if (isEmpty()) return "链表为空";
        Node<E> current = head;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < size; i++) {
            sb.append(current.element);
            sb.append("<-->");
            current = current.next;
        }
        sb.delete(sb.lastIndexOf("<-->"),sb.length());
        return sb.toString();
    }

    /**
     * 输出 "名称：元素1<-->元素2" 到标准输出（调试用，生产代码不建议依赖）。
     */
    @Override
    public void printLinkList() {
        System.out.println(String.join("：",name,toString()));
    }
}
