package net.kick.bis.domain.update.model.valobj;

/*
 * 文件职责：「检查更新」的结果值对象，承载最新 Release（GitCode 优先、GitHub 回退）的版本号、页面地址、安装包与更新说明，或失败原因。
 * 所属领域：update。
 * 关键依赖：UpdateCheckStateEnum。
 * 数据流：UpdateService 请求 GitCode（失败回退 GitHub） → 构造本对象 → 缓存 → trigger 层 Converter 转 DTO。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.kick.bis.types.enums.UpdateCheckStateEnum;

import java.io.Serializable;

/**
 * 版本检查结果。
 *
 * <p>生命周期：每次检查新建一个实例，由 UpdateService 缓存最新一份供接口读取；
 * 读取方只读，不做字段修改。
 *
 * <p>持有的可变状态：无（由调用方持有，自身无状态）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateCheckResult implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 检查状态：待检查 / 完成 / 失败 */
    private UpdateCheckStateEnum state;

    /** 最新 Release 的 tag（如 v0.4.5）；待检查或失败时为 null */
    private String latestVersion;

    /** Release 页面地址；待检查或失败时为 null */
    private String releaseUrl;

    /** 安装包文件名（如 l4d2-mod-tool_0.4.5_x64-setup.exe）；Release 未上传安装包时为 null */
    private String assetName;

    /** 安装包下载直链；Release 未上传安装包时为 null，此时只能去页面手动下载 */
    private String assetUrl;

    /** 安装包字节数；未知或未上传时为 null */
    private Long assetSize;

    /** Release 说明正文（Markdown 原文），前端按纯文本展示；为空时为 null */
    private String notes;

    /** Release 发布时间（ISO-8601）；未知时为 null */
    private String publishedAt;

    /** 失败原因（中文，可直接展示）；成功时为 null */
    private String message;

    /** 后端启动、尚未拿到结果时的初始状态 */
    public static UpdateCheckResult pending() {
        return UpdateCheckResult.builder()
                .state(UpdateCheckStateEnum.PENDING)
                .build();
    }

    /**
     * 成功拿到最新版本号与安装包信息。
     *
     * @param latestVersion 最新 tag
     * @param releaseUrl    Release 页面
     * @param assetName     安装包文件名，可空
     * @param assetUrl      安装包下载直链，可空
     * @param assetSize     安装包字节数，可空
     * @param notes         Release 说明，可空
     * @param publishedAt   发布时间，可空
     * @return 成功结果
     */
    public static UpdateCheckResult ok(String latestVersion,
                                       String releaseUrl,
                                       String assetName,
                                       String assetUrl,
                                       Long assetSize,
                                       String notes,
                                       String publishedAt) {
        return UpdateCheckResult.builder()
                .state(UpdateCheckStateEnum.OK)
                .latestVersion(latestVersion)
                .releaseUrl(releaseUrl)
                .assetName(assetName)
                .assetUrl(assetUrl)
                .assetSize(assetSize)
                .notes(notes)
                .publishedAt(publishedAt)
                .build();
    }

    /** 检查失败，携带可展示的原因 */
    public static UpdateCheckResult error(String message) {
        return UpdateCheckResult.builder()
                .state(UpdateCheckStateEnum.ERROR)
                .message(message)
                .build();
    }
}
