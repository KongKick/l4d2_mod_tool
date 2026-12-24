package net.kick.bis.domain.agent.model.valobj;

/*
 * 文件职责：会话回滚模式枚举——定义“编辑重发 / 重新生成 / 回滚到某轮”三种回滚语义。
 * 所属领域：agent。
 * 数据来源/去向：trigger 层把请求 DTO 的 mode 字符串转换为本枚举，传给 ChatService#rewindTurn。
 */

/**
 * 会话回滚模式。
 */
public enum ChatRewindMode {

    /** 编辑重发：丢弃目标轮次及之后的所有事件与轮次，保留目标轮之前的上下文，前端随后发送编辑后的新问题 */
    EDIT("edit"),

    /** 重新生成：与编辑重发同样的截断范围，只是随后重新发送目标轮次原本的用户问题 */
    REGENERATE("regenerate"),

    /** 回滚到此：保留目标轮次及其之前的全部事件与轮次，丢弃之后的内容（不再发送新消息） */
    ROLLBACK_TO("rollbackTo");

    /** 接口层传参标识 */
    private final String code;

    ChatRewindMode(String code) {
        this.code = code;
    }

    public String getCode() {
        return code;
    }

    /**
     * 按接口层传参标识查找枚举。
     *
     * @param code mode 字符串（edit / regenerate / rollbackTo）
     * @return 对应枚举；不匹配时返回 null（由调用方转为业务异常）
     */
    public static ChatRewindMode fromCode(String code) {
        if (code == null) {
            return null;
        }
        for (ChatRewindMode mode : values()) {
            if (mode.code.equals(code)) {
                return mode;
            }
        }
        return null;
    }
}