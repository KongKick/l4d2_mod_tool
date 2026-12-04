package net.kick.bis.domain.agent.model.entity;

/*
 * 文件职责：AI 会话命令对象，封装 agentId/userId/sessionId 与多模态输入（文本、内联字节、文件 URI）。
 * 所属领域：agent（AI 装配骨架，默认未启用：ai.agent.config.enabled=false）。
 * 关键依赖：commons-lang3（参数判空）、Google GenAI 的内容模型（由调用方转换）。
 * 被谁调用：ChatService.handleMessage* 接收；trigger 层 AgentServiceController 组装。
 * 数据来源/去向：HTTP 请求体 → 本对象 → 转成 ADK 的 Content/Part → InMemoryRunner 执行。
 * 结构说明：静态工厂 + 内部 Content 命名空间，纯数据载体。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.apache.commons.lang3.StringUtils;

import java.util.Collections;
import java.util.List;

/**
 * ai会话命令实体
 *
 * <p>职责边界：只表达“谁在哪个会话里发了什么”，不负责会话创建与执行。
 * <p>生命周期：每次请求由静态工厂新建，请求结束即丢弃。
 * <p>线程安全：否（可变 POJO），但实例不跨请求共享。
 * <p>可变状态：字段可写；texts/files/inlineDatas 至少一个非空才视为有效输入（校验在 ChatService）。
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ChatCommandEntity {

    /**
     * 智能体id
     */
    private String agentId;

    /**
     * 用户id
     */
    private String userId;

    /**
     * 会话id
     */
    private String sessionId;

    /**
     * 会话文本内容
     */
    private List<Content.Text> texts;

    /**
     * 会话文件 基于文件的媒体（URI 引用）
     */
    private List<Content.File> files;

    /**
     * 会话内联数据（图片、音频、视频等）
     */
    private List<Content.InlineData> inlineDatas;


    /**
     * 多模态内容命名空间：文本 / 文件 URI / 内联字节三种输入形态。
     */
    @Data
    public static class Content{


        /**
         * 纯文本消息片段。
         */
        @Data
        @AllArgsConstructor
        @NoArgsConstructor
        public static class Text{
            /**
             * 消息内容
             */
            private String message;
        }

        /**
         * 基于 URI 的文件内容（图片等）。
         */
        @Data
        @AllArgsConstructor
        @NoArgsConstructor
        public static class File{
            private String fileUri;
            private String mimeType;
        }

        /**
         * 内联二进制内容（图片、音频、视频等）。
         */
        @Data
        @AllArgsConstructor
        @NoArgsConstructor
        public static class InlineData{
            private byte[] bytes;
            private String mimeType;
        }

    }

    /**
     * 构造仅含文本的命令（不指定会话 id，由服务端按 userId 复用会话）。
     *
     * @param agentId 智能体 id
     * @param userId 用户 id
     * @param message 文本消息
     * @return 命令对象；agentId/userId 为空时返回 null
     */
    public static ChatCommandEntity buildChatCommandEntity(String agentId, String userId,String message){
        return buildChatCommandEntity(agentId,userId,null,message);
    }

    /**
     * 构造不带消息内容的命令（通常仅用于建会话）。
     *
     * @param agentId 智能体 id
     * @param userId 用户 id
     * @return 命令对象；agentId/userId 为空时返回 null
     */
    public static ChatCommandEntity buildChatCommandEntity(String agentId, String userId){
        return buildChatCommandEntity(agentId,userId,null);
    }

    /**
     * 构造完整命令：可选 sessionId 与文本消息。
     *
     * @param agentId 智能体 id
     * @param userId 用户 id
     * @param sessionId 会话 id，空则交由 ChatService 按 userId 查找
     * @param message 文本消息，空则不添加 texts
     * @return 命令对象；agentId 或 userId 为空时返回 null
     * 副作用：无。
     */
    public static ChatCommandEntity buildChatCommandEntity(String agentId, String userId, String sessionId, String message){
        // TODO(重构): 校验失败时返回 null 而非抛参数异常，导致 ChatService 侧必须层层判空
        // （handleMessageStream 收到 null 直接返回 null），调用方容易漏判；建议改为抛 AppException(PARAM_IS_NULL)。
        if (StringUtils.isBlank(agentId)||StringUtils.isBlank(userId)){
            return null;
        }
        ChatCommandEntity chatCommandEntity = new ChatCommandEntity();
        chatCommandEntity.setAgentId(agentId);
        chatCommandEntity.setUserId(userId);
        if (StringUtils.isNotBlank(sessionId)){
            chatCommandEntity.setSessionId(sessionId);
        }

        if (StringUtils.isNotBlank(message)){
            chatCommandEntity.setTexts(Collections.singletonList(new Content.Text(message)));
        }
        return chatCommandEntity;
    }
}
