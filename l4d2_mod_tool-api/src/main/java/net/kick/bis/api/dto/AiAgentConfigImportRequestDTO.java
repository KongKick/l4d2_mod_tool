package net.kick.bis.api.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 智能体配置导入解析请求。
 *
 * <p>文本导入接口读取 text；文件导入接口读取 path。format 支持：
 * auto（自动识别，缺省）、json、yaml、draw（draw 拓扑 JSON）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiAgentConfigImportRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 待解析文本（复制导入使用） */
    private String text;

    /** 待解析文件绝对路径（文件导入使用） */
    private String path;

    /** 导入格式：auto / json / yaml / draw，缺省按 auto 处理 */
    private String format;
}