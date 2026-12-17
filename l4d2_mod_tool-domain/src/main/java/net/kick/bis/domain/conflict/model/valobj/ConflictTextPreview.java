package net.kick.bis.domain.conflict.model.valobj;

/*
 * 文件职责：冲突文件文本预览结果，承载 VPK 内某个文本条目解码后的内容与元信息。
 * 所属层：领域层（domain.conflict）。
 * 使用方：ConflictController#textPreview 经 Converter 转为 ConflictTextPreviewDTO 返回前端。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 单个冲突文件的文本预览。
 *
 * <p>只读快照：内容在请求时一次性读取并解码，不随文件变化自动更新；
 * 前端切换 Mod 时按 vpkPath 分别请求。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConflictTextPreview {

    /** VPK 文件名，如 3855123456.vpk */
    private String vpkName;
    /** VPK 绝对路径 */
    private String vpkPath;
    /** VPK 内实际条目路径（保留原始大小写） */
    private String filePath;
    /** 解码后的文本内容，换行统一为 LF */
    private String content;
    /** 实际使用的编码展示名，如 UTF-8 / GB18030 / UTF-16 LE */
    private String encoding;
    /** 保存回写使用的编码标识：utf-8 / utf-8-bom / utf-16le / utf-16be / gb18030 */
    private String encodingId;
    /** 原始换行方式：crlf / lf；编辑保存时按原换行还原 */
    private String newline;
    /** 原始字节数（含 preload 内联数据） */
    private long sizeBytes;
    /** 按 LF 统计的行数；空文件按 1 行展示 */
    private int lineCount;
}
