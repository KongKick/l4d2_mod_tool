package net.kick.bis.domain.update.model.valobj;

/*
 * 文件职责：「检查更新」的结果值对象，承载 GitHub 最新 Release 的版本号与页面地址，或失败原因。
 * 所属领域：update。
 * 关键依赖：UpdateCheckStateEnum。
 * 数据流：UpdateService 请求 GitHub → 构造本对象 → 缓存 → trigger 层 Converter 转 DTO。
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

    /** GitHub 最新 Release 的 tag（如 v0.1.2）；待检查或失败时为 null */
    private String latestVersion;

    /** Release 页面地址；待检查或失败时为 null */
    private String releaseUrl;

    /** 失败原因（中文，可直接展示）；成功时为 null */
    private String message;

    /** 后端启动、尚未拿到结果时的初始状态 */
    public static UpdateCheckResult pending() {
        return UpdateCheckResult.builder()
                .state(UpdateCheckStateEnum.PENDING)
                .build();
    }

    /** 成功拿到最新版本号 */
    public static UpdateCheckResult ok(String latestVersion, String releaseUrl) {
        return UpdateCheckResult.builder()
                .state(UpdateCheckStateEnum.OK)
                .latestVersion(latestVersion)
                .releaseUrl(releaseUrl)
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
