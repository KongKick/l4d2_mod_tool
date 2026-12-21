package net.kick.bis.api.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 智能体配置导出到本地文件请求。
 *
 * <p>对应 POST /api/v1/aiAgent/configs/{agentId}/export/file。
 * format 支持 json / yaml / draw；内容统一由后端按已保存的权威配置生成。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiAgentConfigExportRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 目标文件绝对路径，必填；目录需已存在 */
    private String path;

    /** 导出格式：json / yaml / draw，缺省为 json */
    private String format;
}