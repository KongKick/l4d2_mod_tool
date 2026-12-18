package net.kick.bis.domain.agent.service.armory.mcp.server.modMcpSerivce.valobj;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

import java.util.List;

/*
 * 文件职责：给 AI 工具返回用的 Mod 精简视图——只保留玩家/模型关心的字段。
 * 说明：工具返回值不会生成 Schema 发给模型，模型只看到序列化后的 JSON，
 *      因此这里不需要 @ToolParam（那套注解只对入参生效），字段名要能自解释。
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class McpModEntity {

    /** Mod 文件名（含 .vpk 后缀），唯一标识 */
    private String fileName;

    /** 展示标题；addoninfo 没有标题时等于 fileName */
    private String title;

    /** 所在位置中文描述：根目录/启用、disabled 目录/禁用、创意工坊 */
    private String location;

    /** 是否启用：根目录与创意工坊为 true，disabled 目录为 false */
    private boolean enabled;

    /** 文件大小，单位 MB，保留两位小数 */
    private double sizeMb;

    /** 最近修改时间，格式 yyyy-MM-dd HH:mm；读取失败时为 null */
    private String lastModified;

    /** 一级标签：地图 / 人物 / 武器 / 其他 */
    private String primaryTag;

    /** 二级标签：角色名、武器类型、战役名等；没有时为 null */
    private List<String> secondaryTags;

    /** 作者 */
    private String author;

    /** 版本 */
    private String version;

    /** 创意工坊 ID；非工坊 Mod 为 null */
    private String workshopId;

    /** 工坊是否存在新版本；仅工坊 Mod 有值 */
    private Boolean workshopHasUpdate;

    /** VPK 解析失败原因；解析成功或尚未解析时为 null */
    private String parseError;
}