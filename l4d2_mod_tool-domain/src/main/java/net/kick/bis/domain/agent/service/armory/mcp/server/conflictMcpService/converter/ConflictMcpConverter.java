package net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.converter;

/*
 * 层次：AI Agent 本地工具转换器（l4d2_mod_tool-domain）。
 * 职责：把 conflict / vpk 领域返回值转换为精简的 MCP DTO，控制返回给模型的体积：
 *  1. 冲突组最多 20 组、每组的文件列表最多 20 条；
 *  2. 文本预览超过 8000 字符截断并标记 contentTruncated；
 *  3. 所有预览只保留元信息/统计，不包含 PNG 或网格等二进制数据。
 */

import net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj.McpBspPreview;
import net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj.McpConflictGroup;
import net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj.McpConflictResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj.McpConflictTextPreview;
import net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj.McpConflictVpk;
import net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj.McpModelPreview;
import net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj.McpNavPreview;
import net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj.McpPcfPreview;
import net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj.McpPhyPreview;
import net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj.McpVpkCommitResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj.McpVtfPreview;
import net.kick.bis.domain.conflict.model.valobj.ConflictGroup;
import net.kick.bis.domain.conflict.model.valobj.ConflictResult;
import net.kick.bis.domain.conflict.model.valobj.ConflictTextPreview;
import net.kick.bis.domain.conflict.model.valobj.ConflictVpk;
import net.kick.bis.domain.vpk.model.valobj.VpkBspPreview;
import net.kick.bis.domain.vpk.model.valobj.VpkBspProperty;
import net.kick.bis.domain.vpk.model.valobj.VpkCommitResult;
import net.kick.bis.domain.vpk.model.valobj.VpkModelMaterial;
import net.kick.bis.domain.vpk.model.valobj.VpkModelPreview;
import net.kick.bis.domain.vpk.model.valobj.VpkNavPreview;
import net.kick.bis.domain.vpk.model.valobj.VpkPcfPreview;
import net.kick.bis.domain.vpk.model.valobj.VpkPcfSystem;
import net.kick.bis.domain.vpk.model.valobj.VpkPhyInfo;
import net.kick.bis.domain.vpk.model.valobj.VpkVtfPreview;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 冲突工具领域对象 → MCP DTO 转换器。
 */
public final class ConflictMcpConverter {

    /** 返回给模型的冲突组上限 */
    private static final int MAX_GROUPS = 20;

    /** 返回给模型的每组冲突文件数上限 */
    private static final int MAX_FILES_PER_GROUP = 20;

    /** 返回给模型的文本字符上限 */
    private static final int MAX_TEXT_CHARS = 8000;

    private ConflictMcpConverter() {
    }

    /**
     * ConflictResult -> McpConflictResult。
     *
     * @param result 领域冲突结果
     * @return 精简视图；result 为 null 时返回 null
     */
    public static McpConflictResult toConflictResult(ConflictResult result) {
        if (result == null) {
            return null;
        }
        McpConflictResult view = new McpConflictResult();
        view.setTotalConflicts(result.getTotalConflicts());
        view.setScannedVpks(result.getScannedVpks());
        List<ConflictGroup> groups = result.getConflictGroups();
        if (groups == null || groups.isEmpty()) {
            view.setConflictGroups(List.of());
            return view;
        }
        view.setGroupsTruncated(groups.size() > MAX_GROUPS);
        view.setConflictGroups(groups.stream()
                .filter(Objects::nonNull)
                .limit(MAX_GROUPS)
                .map(ConflictMcpConverter::toConflictGroup)
                .toList());
        return view;
    }

    private static McpConflictGroup toConflictGroup(ConflictGroup group) {
        McpConflictGroup view = new McpConflictGroup();
        view.setSeverity(group.getSeverity() == null ? null : group.getSeverity().name());
        view.setFileCount(group.getFileCount());
        List<String> files = group.getFiles() == null ? List.of() : group.getFiles();
        view.setFilesTruncated(group.isFilesTruncated() || files.size() > MAX_FILES_PER_GROUP);
        view.setFiles(files.stream()
                .filter(Objects::nonNull)
                .limit(MAX_FILES_PER_GROUP)
                .toList());
        List<ConflictVpk> vpks = group.getVpkFiles() == null ? List.of() : group.getVpkFiles();
        view.setVpkFiles(vpks.stream()
                .filter(Objects::nonNull)
                .map(ConflictMcpConverter::toConflictVpk)
                .toList());
        return view;
    }

    private static McpConflictVpk toConflictVpk(ConflictVpk vpk) {
        McpConflictVpk view = new McpConflictVpk();
        view.setName(vpk.getName());
        view.setTitle(vpk.getTitle());
        view.setPath(vpk.getPath());
        view.setLocation(vpk.getLocation() == null ? null : vpk.getLocation().getValue());
        return view;
    }

    /**
     * ConflictTextPreview -> McpConflictTextPreview（超长内容截断）。
     *
     * @param preview 领域文本预览
     * @return 精简视图；preview 为 null 时返回 null
     */
    public static McpConflictTextPreview toTextPreview(ConflictTextPreview preview) {
        if (preview == null) {
            return null;
        }
        McpConflictTextPreview view = new McpConflictTextPreview();
        view.setVpkName(preview.getVpkName());
        view.setVpkPath(preview.getVpkPath());
        view.setFilePath(preview.getFilePath());
        view.setEncoding(preview.getEncoding());
        view.setEncodingId(preview.getEncodingId());
        view.setNewline(preview.getNewline());
        view.setSizeBytes(preview.getSizeBytes());
        view.setLineCount(preview.getLineCount());
        String content = preview.getContent();
        if (content != null) {
            view.setContentLength(content.length());
            if (content.length() > MAX_TEXT_CHARS) {
                view.setContent(content.substring(0, MAX_TEXT_CHARS));
                view.setContentTruncated(true);
            } else {
                view.setContent(content);
            }
        }
        return view;
    }

    /**
     * VpkCommitResult -> McpVpkCommitResult。
     *
     * @param result 领域重建结果
     * @return 精简视图；result 为 null 时返回 null
     */
    public static McpVpkCommitResult toCommitResult(VpkCommitResult result) {
        if (result == null) {
            return null;
        }
        McpVpkCommitResult view = new McpVpkCommitResult();
        view.setFileName(result.getFileName());
        view.setFileCount(result.getFileCount());
        view.setDirtyCount(result.getDirtyCount());
        view.setSizeBytes(result.getSizeBytes());
        view.setBackupPath(result.getBackupPath());
        return view;
    }

    public static McpVtfPreview toVtfPreview(VpkVtfPreview preview) {
        if (preview == null) {
            return null;
        }
        McpVtfPreview view = new McpVtfPreview();
        view.setPath(preview.getPath());
        view.setWidth(preview.getWidth());
        view.setHeight(preview.getHeight());
        view.setFormatName(preview.getFormatName());
        view.setMipmapCount(preview.getMipmapCount());
        view.setFrames(preview.getFrames());
        view.setDecodable(preview.isDecodable());
        view.setReason(preview.getReason());
        return view;
    }

    public static McpPcfPreview toPcfPreview(VpkPcfPreview preview) {
        if (preview == null) {
            return null;
        }
        McpPcfPreview view = new McpPcfPreview();
        view.setPath(preview.getPath());
        view.setEncodingVersion(preview.getEncodingVersion());
        view.setFormatLabel(preview.getFormatLabel());
        view.setElementCount(preview.getElementCount());
        view.setSystemCount(preview.getSystemCount());
        view.setDecodable(preview.isDecodable());
        view.setReason(preview.getReason());
        List<VpkPcfSystem> systems = preview.getSystems() == null ? List.of() : preview.getSystems();
        view.setSystemNames(systems.stream()
                .filter(Objects::nonNull)
                .map(system -> system.getName() != null && !system.getName().isBlank()
                        ? system.getName() : system.getType())
                .filter(Objects::nonNull)
                .toList());
        return view;
    }

    public static McpBspPreview toBspPreview(VpkBspPreview preview) {
        if (preview == null) {
            return null;
        }
        McpBspPreview view = new McpBspPreview();
        view.setPath(preview.getPath());
        view.setFileSize(preview.getFileSize());
        view.setFormatVersion(preview.getFormatVersion());
        view.setDecodable(preview.isDecodable());
        view.setReason(preview.getReason());
        view.setEntityCount(preview.getEntityCount());
        view.setEntityClassCount(preview.getEntityClassCount());
        view.setTextureTotalCount(preview.getTextureTotalCount());
        view.setPlaneCount(preview.getPlaneCount());
        view.setVertexCount(preview.getVertexCount());
        view.setFaceCount(preview.getFaceCount());
        view.setModelCount(preview.getModelCount());
        view.setBrushCount(preview.getBrushCount());
        view.setLeafCount(preview.getLeafCount());
        view.setNodeCount(preview.getNodeCount());
        view.setAreaCount(preview.getAreaCount());
        view.setCubemapCount(preview.getCubemapCount());
        view.setOverlayCount(preview.getOverlayCount());
        List<VpkBspProperty> properties = preview.getMapProperties();
        if (properties != null && !properties.isEmpty()) {
            Map<String, String> map = new LinkedHashMap<>();
            for (VpkBspProperty property : properties) {
                if (property != null && property.getName() != null) {
                    map.put(property.getName(), property.getValue());
                }
            }
            view.setMapProperties(map);
        }
        return view;
    }

    public static McpNavPreview toNavPreview(VpkNavPreview preview) {
        if (preview == null) {
            return null;
        }
        McpNavPreview view = new McpNavPreview();
        view.setPath(preview.getPath());
        view.setFileSize(preview.getFileSize());
        view.setFormatVersion(preview.getFormatVersion());
        view.setSubVersion(preview.getSubVersion());
        view.setDecodable(preview.isDecodable());
        view.setReason(preview.getReason());
        view.setAnalyzed(preview.isAnalyzed());
        view.setNavName(preview.getNavName());
        view.setPlaces(preview.getPlaces());
        view.setAreaCount(preview.getAreaCount());
        view.setLadderCount(preview.getLadderCount());
        view.setHidingSpotCount(preview.getHidingSpotCount());
        view.setConnectionCount(preview.getConnectionCount());
        view.setIsolatedAreaCount(preview.getIsolatedAreaCount());
        return view;
    }

    public static McpModelPreview toModelPreview(VpkModelPreview preview) {
        if (preview == null) {
            return null;
        }
        McpModelPreview view = new McpModelPreview();
        view.setDecodable(preview.isDecodable());
        view.setReason(preview.getReason());
        view.setPath(preview.getPath());
        view.setModelName(preview.getModelName());
        view.setFormatVersion(preview.getFormatVersion());
        view.setMdlSize(preview.getMdlSize());
        view.setMdlPath(preview.getMdlPath());
        view.setVvdPath(preview.getVvdPath());
        view.setVtxPath(preview.getVtxPath());
        view.setPhyPath(preview.getPhyPath());
        view.setVertexCount(preview.getVertexCount());
        view.setTriangleCount(preview.getTriangleCount());
        view.setBoneCount(preview.getBoneCount());
        view.setSequenceCount(preview.getSequenceCount());
        List<VpkModelMaterial> materials = preview.getMaterials() == null ? List.of() : preview.getMaterials();
        view.setMaterialNames(materials.stream()
                .filter(Objects::nonNull)
                .map(material -> material.getName() != null && !material.getName().isBlank()
                        ? material.getName() : material.getVmtPath())
                .filter(Objects::nonNull)
                .toList());
        view.setSequences(preview.getSequences());
        view.setWarnings(preview.getWarnings());
        return view;
    }

    public static McpPhyPreview toPhyPreview(VpkPhyInfo info) {
        if (info == null) {
            return null;
        }
        McpPhyPreview view = new McpPhyPreview();
        view.setPath(info.getPath());
        view.setFileSize(info.getFileSize());
        view.setHeaderSize(info.getHeaderSize());
        view.setId(info.getId());
        view.setSolidCount(info.getSolidCount());
        view.setChecksum(info.getChecksum());
        view.setDecodable(info.isDecodable());
        view.setReason(info.getReason());
        view.setTotalMass(info.getTotalMass());
        view.setRootName(info.getRootName());
        return view;
    }
}