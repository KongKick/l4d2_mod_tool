package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：删除下载文件的结果，对应 POST /api/v1/downloads/delete 的 Response.data。
 * 使用方：trigger 层 DownloadController#delete。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * 删除下载文件结果
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DownloadDeleteResultDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 是否确实删除了文件（移入回收站也算） */
    private boolean deleted;

    /** 是否命中多个候选，需要用户选择 */
    private boolean needChoose;

    /** 候选文件（删除成功时为被删文件，需选择时为全部候选） */
    @Builder.Default
    private List<FileLocateCandidateDTO> candidates = new ArrayList<>();

    /** 提示信息（中文） */
    private String message;

    /**
     * 候选文件。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class FileLocateCandidateDTO implements Serializable {

        private static final long serialVersionUID = 1L;

        /** 文件绝对路径 */
        private String path;
        /** 文件名 */
        private String fileName;
        /** 文件大小，单位字节 */
        private long sizeBytes;
        /** 命中方式（中文描述），如「同名文件」「身份指纹」 */
        private String reason;
        /** 是否高可信 */
        private boolean confident;
    }
}
