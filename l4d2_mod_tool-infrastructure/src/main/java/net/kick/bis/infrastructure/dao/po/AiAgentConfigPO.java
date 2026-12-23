package net.kick.bis.infrastructure.dao.po;

/*
 * 文件职责：ai_agent_config 表的持久化对象。
 * 所属层：infrastructure / dao.po。
 * 关键依赖：MyBatis-Plus 注解。
 * 数据流：AiAgentConfigRepositoryImpl ↔ 本 PO ↔ ai_agent_config 表。
 * 结构说明：api_key 独立成列，config_json 只存非敏感配置；敏感信息不进入 JSON 与接口返回值。
 */

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 智能体配置表（ai_agent_config）的持久化对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("ai_agent_config")
public class AiAgentConfigPO {

    /** 主键：智能体 ID（创建后不可修改） */
    @TableId(value = "agent_id", type = IdType.INPUT)
    private String agentId;

    /** 智能体展示名称 */
    private String agentName;

    /** 智能体描述 */
    private String agentDesc;

    /** 是否启用并装配：1 启用，0 禁用 */
    private Boolean enabled;

    /** 模型接口地址（OpenAI 兼容 Base URL） */
    private String baseUrl;

    /** 模型接口密钥（单独存储，不进入 config_json） */
    private String apiKey;

    /** 对话补全接口路径 */
    private String completionsPath;

    /** 向量接口路径 */
    private String embeddingsPath;

    /** 模型名称 */
    private String model;

    /** 引用的模型配置主表 ID；null 表示手动填写模式 */
    private Long modelProviderId;

    /** 非敏感完整配置 JSON：appName、agents、toolMcpList、skillList、agentWorkflows、runner */
    private String configJson;

    /** 配置版本号：每次成功保存 +1 */
    private Integer revision;

    /** 展示名称是否被用户在前端改过（YAML 同步时保留） */
    private Boolean nameOverridden;

    /** 启用状态是否被用户在前端切换过（YAML 同步时保留） */
    private Boolean enabledOverridden;

    /** MCP 列表是否被用户自定义过（YAML 同步时保留） */
    private Boolean mcpOverridden;

    /** 技能列表是否被用户自定义过（YAML 同步时保留） */
    private Boolean skillOverridden;

    /** 模型接入是否被用户自定义过（YAML 同步时保留） */
    private Boolean modelOverridden;

    /** 提示词是否隐藏（继承自 YAML 提示词的配置：保存后仍对页面脱敏） */
    private Boolean promptHidden;

    /** 创建时间：插入时自动填充 */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    /** 最后更新时间：插入/更新时自动填充 */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    /** 逻辑删除标记：false 未删除，true 已删除 */
    @TableLogic
    @Builder.Default
    private Boolean deleted = false;
}