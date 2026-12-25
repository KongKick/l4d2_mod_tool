package net.kick.bis.domain.agent.service.toolbackup;

/*
 * 文件职责：声明式工具副作用解析器——把写工具名 + 入参 JSON 解析为：
 *          1）写前必须快照的候选文件路径；
 *          2）需要做前后目录差异扫描的监听目录（用于发现工具新创建的动态路径）；
 *          3）不可逆清理工具标记。
 * 所属领域：agent。
 * 关键依赖：IConfigStore、IModVpkContentService、IRecycleBinService、ISnapshotService、ObjectMapper。
 * 被谁调用：ToolFileBackupService（写前准备 / 写后完成）。
 * 数据来源/去向：无持久化副作用；只读配置、回收站清单/快照计划与文件系统。
 *
 * 覆盖范围：
 *   - 纯文件写工具：saveConflictText / replaceConflictFile / commitVpkEdit / saveModLoadOrder /
 *     exportServerConfigFile / exportModsToZip；
 *   - 复杂文件移动类：toggleMod / batchToggleMods / transferWorkshopMod / renameMod / moveModsToDirectory；
 *   - 回收站类：trashModToRecycleBin / trashSnapshotToRecycleBin / restoreRecycleItems；
 *   - 快照恢复：restoreSnapshot。
 *   - 不可逆清理类：purgeRecycleItems / purgeAllRecycleItems / cleanMaintenanceResidues /
 *     deleteDownload / clearFinishedDownloads，由 isIrreversibleUnsupported 单独标记，不做假备份。
 */

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import net.kick.bis.domain.agent.service.armory.mcp.server.support.AddonDirMcpSupport;
import net.kick.bis.domain.cfgStore.service.IConfigStore;
import net.kick.bis.domain.mod.service.IModVpkContentService;
import net.kick.bis.domain.recycle.model.valobj.RecycleItemDetail;
import net.kick.bis.domain.recycle.model.valobj.RecycleManifest;
import net.kick.bis.domain.recycle.service.IRecycleBinService;
import net.kick.bis.domain.snapshot.model.valobj.SnapshotRestoreAction;
import net.kick.bis.domain.snapshot.model.valobj.SnapshotRestorePlan;
import net.kick.bis.domain.snapshot.service.ISnapshotService;
import net.kick.bis.domain.vpk.service.support.VpkPathGuard;
import net.kick.bis.types.common.DataDirs;
import net.kick.bis.types.common.FileTypeConstants;
import net.kick.bis.types.enums.ModLocationEnum;
import net.kick.bis.types.enums.RecycleKindEnum;
import net.kick.bis.types.enums.SnapshotRestoreActionKindEnum;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;

/**
 * 工具文件/元数据影响范围注册表。
 */
@Component
public class ToolFileEffectRegistry {

    private static final String[] SIDECAR_EXTENSIONS = {
            FileTypeConstants.jpg(),
            FileTypeConstants.jpeg(),
            FileTypeConstants.png(),
            FileTypeConstants.gif(),
            FileTypeConstants.meta()
    };

    /** 明确的不可逆清理工具：无法通过写前快照恢复，回滚时只做警告提示 */
    private static final Set<String> IRREVERSIBLE_TOOLS = Set.of(
            "purgeRecycleItems",
            "purgeAllRecycleItems",
            "cleanMaintenanceResidues",
            "deleteDownload",
            "clearFinishedDownloads"
    );

    @Autowired
    private IConfigStore configStore;

    @Autowired
    private IModVpkContentService modVpkContentService;

    @Autowired
    private IRecycleBinService recycleBinService;

    @Autowired
    private ISnapshotService snapshotService;

    @Autowired
    private ObjectMapper objectMapper;

    /**
     * 判断工具是否属于不可逆清理类（标记 unsupported，不做备份也不阻止执行，回滚时显式告警）。
     */
    public boolean isIrreversibleUnsupported(String toolName) {
        return toolName != null && IRREVERSIBLE_TOOLS.contains(toolName);
    }

    /**
     * 判断工具是否可做写前效果快照（简单文件写 + 复杂移动/回收站/快照恢复）。
     */
    public boolean supports(String toolName) {
        if (toolName == null) {
            return false;
        }
        return switch (toolName) {
            case "saveConflictText", "replaceConflictFile", "commitVpkEdit",
                 "saveModLoadOrder", "exportServerConfigFile", "exportModsToZip",
                 "toggleMod", "batchToggleMods", "transferWorkshopMod", "renameMod", "moveModsToDirectory",
                 "trashModToRecycleBin", "trashSnapshotToRecycleBin", "restoreRecycleItems",
                 "restoreSnapshot" -> true;
            default -> false;
        };
    }

    /**
     * 解析某次工具调用在写前需要做快照的候选文件路径（规范化绝对路径、去重）。
     *
     * <p>候选路径同时包含「会被移走的源文件」与「可能被覆盖/新建的目标路径」：
     * 源文件写前存在，回滚时需要内容快照；目标路径写前可能不存在，回滚时据此判断是否删除。
     */
    public List<Path> resolve(String toolName, String toolInput) {
        if (!supports(toolName)) {
            return List.of();
        }
        JsonNode args = parseArguments(toolInput);
        Set<Path> paths = new LinkedHashSet<>();
        switch (toolName) {
            case "saveConflictText", "replaceConflictFile" -> {
                Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
                String vpkPath = requireText(args, "vpkPath");
                paths.add(normalize(VpkPathGuard.requireAllowedVpk(addonDir, vpkPath)));
            }
            case "commitVpkEdit" -> {
                String sessionId = requireText(args, "sessionId");
                Path source = modVpkContentService.getEditSessionSourcePath(sessionId);
                if (source == null) {
                    throw new IllegalStateException("VPK 编辑会话不存在或已结束，无法确定待提交的 VPK 路径");
                }
                paths.add(normalize(source));
            }
            case "saveModLoadOrder" -> paths.add(addonListPath());
            case "exportServerConfigFile" ->
                    paths.add(resolveAbsoluteOutputFile(requireText(args, "path"), ".json"));
            case "exportModsToZip" ->
                    paths.add(resolveAbsoluteOutputFile(requireText(args, "outputPath"), ".zip"));
            case "toggleMod" -> {
                Path root = addonDir();
                resolveTogglePair(root, requireText(args, "fileName"), paths);
            }
            case "batchToggleMods" -> {
                Path root = addonDir();
                for (String name : requireTextArray(args, "fileNames")) {
                    resolveTogglePair(root, name, paths);
                }
            }
            case "transferWorkshopMod" -> {
                Path root = addonDir();
                String name = requireText(args, "fileName");
                Path source = root.resolve(ModLocationEnum.WORKSHOP.getValue()).resolve(name).normalize();
                if (Files.isRegularFile(source)) {
                    addWithSidecars(paths, source);
                    addMovedSidecars(paths, source, root.resolve(name));
                    paths.add(normalize(root.resolve(name)));
                }
            }
            case "renameMod" -> {
                Path root = addonDir();
                // renameMod 会同步改写 addonlist.txt 条目，必须纳入写前快照
                paths.add(addonListPath(root));
                String oldName = requireText(args, "fileName");
                String newName = requireText(args, "newFileName");
                Path source = findModSource(root, oldName);
                if (source != null) {
                    paths.add(normalize(source));
                    addWithSidecars(paths, source);
                    Path target = source.resolveSibling(newName).normalize();
                    paths.add(target);
                    addMappedSidecarTargets(paths, source, target);
                }
            }
            case "moveModsToDirectory" -> {
                Path root = addonDir();
                // moveModsToDirectory 会移除 addonlist.txt 条目
                paths.add(addonListPath(root));
                Path targetDir = requireAbsoluteDirectory(requireText(args, "targetDir"));
                for (String name : requireTextArray(args, "fileNames")) {
                    Path source = findModSource(root, name);
                    if (source == null) {
                        continue;
                    }
                    paths.add(normalize(source));
                    addWithSidecars(paths, source);
                    Path target = targetDir.resolve(name).normalize();
                    paths.add(target);
                    addMappedSidecarTargets(paths, source, target);
                }
            }
            case "trashModToRecycleBin" -> {
                Path root = addonDir();
                // 移入回收站会清理 addonlist.txt 条目
                paths.add(addonListPath(root));
                String name = requireText(args, "fileName");
                String filePath = optionalText(args, "filePath");
                Path source = resolveTrashSource(root, name, filePath);
                if (source != null) {
                    paths.add(normalize(source));
                    addWithSidecars(paths, source);
                }
            }
            case "trashSnapshotToRecycleBin" -> {
                String id = requireText(args, "snapshotId");
                Path dir = snapshotService.snapshotRoot().resolve(id).toAbsolutePath().normalize();
                addTreeFiles(paths, dir);
            }
            case "restoreRecycleItems" -> resolveRecycleRestoreCandidates(args, paths);
            case "restoreSnapshot" -> resolveSnapshotRestoreCandidates(args, paths);
            default -> {
                // supports() 已过滤，不会到这里
            }
        }
        return new ArrayList<>(paths);
    }

    /** 复杂工具：除文件快照外，还需要做 SQLite 索引元数据快照与目录差异监听 */
    private static final Set<String> METADATA_TOOLS = Set.of(
            "toggleMod", "batchToggleMods", "transferWorkshopMod", "renameMod", "moveModsToDirectory",
            "trashModToRecycleBin", "trashSnapshotToRecycleBin", "restoreRecycleItems", "restoreSnapshot"
    );

    /**
     * 判断工具是否需要做数据库元数据（标签/元数据/身份/回收站/快照索引）快照与目录监听。
     */
    public boolean requiresMetadataSnapshot(String toolName) {
        return toolName != null && METADATA_TOOLS.contains(toolName);
    }

    /**
     * 返回需要做「工具执行前后目录列表差异」的监听目录。
     * 仅复杂工具需要：用于发现回收站新条目、改名恢复生成的新文件名、快照恢复生成的新文件等动态路径。
     */
    public List<Path> watchDirectories(String toolName, String toolInput) {
        if (!supports(toolName)) {
            return List.of();
        }
        JsonNode args = parseArguments(toolInput);
        Set<Path> dirs = new LinkedHashSet<>();
        List<Path> known = resolve(toolName, toolInput);
        switch (toolName) {
            case "toggleMod", "batchToggleMods", "transferWorkshopMod", "renameMod",
                 "trashModToRecycleBin", "restoreRecycleItems", "restoreSnapshot" -> {
                Path addonsRoot = addonDir();
                Path recycleRoot = DataDirs.recycle().toAbsolutePath().normalize();
                Path snapshotRoot = snapshotService.snapshotRoot().toAbsolutePath().normalize();
                dirs.add(addonsRoot);
                // 只额外监听 addons/回收站/快照根之外的“目标目录”（如自定义恢复目录），
                // 不把 addonlist.txt 的上级游戏目录或已有根目录的子目录加入监听，避免扫描整个游戏目录。
                for (Path path : known) {
                    Path parent = path.getParent();
                    if (parent == null) {
                        continue;
                    }
                    String fileName = path.getFileName() == null ? "" : path.getFileName().toString();
                    if ("addonlist.txt".equalsIgnoreCase(fileName)) {
                        continue;
                    }
                    if (isUnder(parent, addonsRoot) || isUnder(parent, recycleRoot) || isUnder(parent, snapshotRoot)) {
                        continue;
                    }
                    dirs.add(parent);
                }
            }
            case "moveModsToDirectory" -> {
                dirs.add(addonDir());
                String targetDir = requireText(args, "targetDir");
                dirs.add(requireAbsoluteDirectory(targetDir));
            }
            case "trashSnapshotToRecycleBin" -> dirs.add(snapshotService.snapshotRoot());
            default -> {
                // 简单文件写工具：无需目录差异扫描
            }
        }
        if ("trashModToRecycleBin".equals(toolName) || "trashSnapshotToRecycleBin".equals(toolName)
                || "restoreRecycleItems".equals(toolName)) {
            dirs.add(DataDirs.recycle());
        }
        if ("trashSnapshotToRecycleBin".equals(toolName) || "restoreRecycleItems".equals(toolName)) {
            dirs.add(snapshotService.snapshotRoot());
        }
        return new ArrayList<>(dirs);
    }

    // ==================== 复杂工具候选路径解析 ====================

    private void resolveTogglePair(Path root, String fileName, Set<Path> paths) {
        Path source = findModSource(root, fileName);
        if (source == null) {
            return;
        }
        Path workshopDir = root.resolve(ModLocationEnum.WORKSHOP.getValue());
        if (source.getParent().equals(workshopDir)) {
            // 工坊文件不允许直接启停，工具会报错，不需要备份
            return;
        }
        boolean enabling = source.getParent().equals(root.resolve(ModLocationEnum.DISABLED.getValue()));
        Path target = (enabling ? root : root.resolve(ModLocationEnum.DISABLED.getValue())).resolve(fileName);
        paths.add(normalize(source));
        addWithSidecars(paths, source);
        paths.add(normalize(target));
        addMappedSidecarTargets(paths, source, target);
    }

    private void resolveRecycleRestoreCandidates(JsonNode args, Set<Path> paths) {
        List<String> ids = requireTextArray(args, "ids");
        String targetRoot = optionalText(args, "targetRoot");
        for (String id : ids) {
            RecycleItemDetail detail;
            try {
                detail = recycleBinService.detail(id);
            } catch (Exception e) {
                // 条目不存在/损坏：工具会逐项记失败，这里跳过该条目即可
                continue;
            }
            if (detail == null) {
                continue;
            }
            Path entryDir = detail.getPayloadDir() == null
                    ? DataDirs.recycle().resolve(id)
                    : Paths.get(detail.getPayloadDir());
            addTreeFiles(paths, entryDir);
            RecycleManifest manifest = detail.getManifest();
            if (manifest == null) {
                continue;
            }
            RecycleKindEnum kind = manifest.kindEnum();
            if (kind == RecycleKindEnum.SNAPSHOT && manifest.getSnapshot() != null) {
                String snapshotId = manifest.getSnapshot().getSnapshotId();
                Path targetSnapshotDir = snapshotService.snapshotRoot().resolve(snapshotId).toAbsolutePath().normalize();
                addTreeFiles(paths, targetSnapshotDir);
                continue;
            }
            if (kind != RecycleKindEnum.MOD) {
                continue;
            }
            Path addonsRoot = resolveAddonsRoot(manifest, targetRoot);
            if (addonsRoot == null) {
                continue;
            }
            // 恢复 Mod 会写回 addonlist.txt 条目，纳入写前快照
            try {
                paths.add(addonListPath(addonsRoot));
            } catch (Exception ignored) {
                // addons 根没有上级目录的极端情况跳过
            }
            String location = manifest.getOriginalLocation();
            String name = manifest.getOriginalName();
            Path targetDir = addonsRoot;
            if (ModLocationEnum.DISABLED.getValue().equalsIgnoreCase(location)) {
                targetDir = addonsRoot.resolve(ModLocationEnum.DISABLED.getValue());
            } else if (ModLocationEnum.WORKSHOP.getValue().equalsIgnoreCase(location)) {
                targetDir = addonsRoot.resolve(ModLocationEnum.WORKSHOP.getValue());
            }
            Path targetVpk = targetDir.resolve(name).toAbsolutePath().normalize();
            paths.add(targetVpk);
            String base = baseName(name);
            if (manifest.getFiles() != null) {
                for (RecycleManifest.PayloadFile file : manifest.getFiles()) {
                    if (file == null || !file.isSidecar()) {
                        continue;
                    }
                    String suffix = suffixOf(file.getName(), base);
                    if (!suffix.isEmpty()) {
                        paths.add(normalize(targetDir.resolve(base + suffix)));
                    }
                }
            }
        }
    }

    private void resolveSnapshotRestoreCandidates(JsonNode args, Set<Path> paths) {
        Path root = addonDir();
        String id = requireText(args, "id");
        // 先加入 addonlist.txt：full 快照恢复可能覆盖它，即使当前不存在也要记录（回滚时删除新建）
        paths.add(addonListPath(root));
        SnapshotRestorePlan plan = snapshotService.plan(root, id);
        if (plan == null || plan.getActions() == null) {
            return;
        }
        Path disabledDir = root.resolve(ModLocationEnum.DISABLED.getValue());
        for (SnapshotRestoreAction action : plan.getActions()) {
            if (action == null || action.getKind() == null || action.getFileName() == null) {
                continue;
            }
            String fileName = action.getFileName();
            SnapshotRestoreActionKindEnum kind = action.getKind();
            if (kind == SnapshotRestoreActionKindEnum.ENABLE) {
                paths.add(normalize(disabledDir.resolve(fileName)));
                paths.add(normalize(root.resolve(fileName)));
            } else if (kind == SnapshotRestoreActionKindEnum.RESTORE) {
                paths.add(normalize(root.resolve(fileName)));
                Path disabledCopy = disabledDir.resolve(fileName);
                if (Files.isRegularFile(disabledCopy)) {
                    paths.add(normalize(disabledCopy));
                }
            } else if (kind == SnapshotRestoreActionKindEnum.DISABLE) {
                Path source = root.resolve(fileName);
                paths.add(normalize(source));
                Path target = disabledDir.resolve(fileName);
                if (Files.exists(target)) {
                    target = disabledDir.resolve(".duplicates").resolve(fileName);
                }
                paths.add(normalize(target));
            }
        }
    }

    // ==================== 路径/伴随文件工具 ====================

    private Path addonDir() {
        return normalize(AddonDirMcpSupport.requireAddonsDir(configStore));
    }

    private Path addonListPath() {
        return addonListPath(addonDir());
    }

    private static Path addonListPath(Path addonDir) {
        Path parent = addonDir.getParent();
        if (parent == null) {
            throw new IllegalStateException("addons 目录没有上级目录，无法定位 addonlist.txt");
        }
        return normalize(parent.resolve("addonlist.txt"));
    }

    private Path findModSource(Path root, String fileName) {
        Path inRoot = root.resolve(fileName);
        if (Files.isRegularFile(inRoot)) {
            return normalize(inRoot);
        }
        Path inDisabled = root.resolve(ModLocationEnum.DISABLED.getValue()).resolve(fileName);
        if (Files.isRegularFile(inDisabled)) {
            return normalize(inDisabled);
        }
        Path inWorkshop = root.resolve(ModLocationEnum.WORKSHOP.getValue()).resolve(fileName);
        if (Files.isRegularFile(inWorkshop)) {
            return normalize(inWorkshop);
        }
        return null;
    }

    private Path resolveTrashSource(Path root, String fileName, String filePath) {
        if (filePath != null && !filePath.isBlank()) {
            Path candidate = Paths.get(filePath).toAbsolutePath().normalize();
            if (candidate.startsWith(root) && Files.isRegularFile(candidate)) {
                return candidate;
            }
        }
        return findModSource(root, fileName);
    }

    private static Path resolveAddonsRoot(RecycleManifest manifest, String targetRoot) {
        if (targetRoot != null && !targetRoot.isBlank()) {
            return Paths.get(targetRoot).toAbsolutePath().normalize();
        }
        String original = manifest.getOriginalRoot();
        if (original == null || original.isBlank()) {
            return null;
        }
        return Paths.get(original).toAbsolutePath().normalize();
    }

    /** 加入 VPK 以及同目录中真实存在的同名伴随文件 */
    private static void addWithSidecars(Set<Path> paths, Path vpk) {
        paths.add(normalize(vpk));
        Path parent = vpk.getParent();
        if (parent == null) {
            return;
        }
        String base = baseName(vpk.getFileName().toString());
        for (String ext : SIDECAR_EXTENSIONS) {
            Path sidecar = parent.resolve(base + ext);
            if (Files.isRegularFile(sidecar)) {
                paths.add(normalize(sidecar));
            }
        }
    }

    /** 按源路径已存在的伴随文件，推导移动/改名后的目标伴随路径（不论目标写前是否存在都要登记） */
    private static void addMovedSidecars(Set<Path> paths, Path source, Path target) {
        Path parent = source.getParent();
        if (parent == null) {
            return;
        }
        String srcBase = baseName(source.getFileName().toString());
        String dstBase = baseName(target.getFileName().toString());
        for (String ext : SIDECAR_EXTENSIONS) {
            if (Files.isRegularFile(parent.resolve(srcBase + ext))) {
                paths.add(normalize(target.resolveSibling(dstBase + ext)));
            }
        }
    }

    /** 与 addMovedSidecars 相同但把目标 VPK 路径本身也加入（调用方已加入时无副作用） */
    private static void addMappedSidecarTargets(Set<Path> paths, Path source, Path target) {
        paths.add(normalize(target));
        addMovedSidecars(paths, source, target);
    }

    /** 递归收集目录下全部普通文件；目录不存在返回空 */
    private static void addTreeFiles(Set<Path> paths, Path dir) {
        if (dir == null || !Files.isDirectory(dir)) {
            return;
        }
        try (Stream<Path> stream = Files.walk(dir)) {
            stream.filter(Files::isRegularFile).map(ToolFileEffectRegistry::normalize).forEach(paths::add);
        } catch (Exception ignored) {
            // 目录不可读：快照准备阶段交给后续步骤兜底
        }
    }

    private static boolean isUnder(Path child, Path parent) {
        try {
            return normalize(child).startsWith(normalize(parent));
        } catch (Exception e) {
            return false;
        }
    }

    private static String baseName(String fileName) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        if (lower.endsWith(FileTypeConstants.vpk())) {
            return fileName.substring(0, fileName.length() - FileTypeConstants.vpk().length());
        }
        int dot = fileName.lastIndexOf('.');
        return dot < 0 ? fileName : fileName.substring(0, dot);
    }

    private static String suffixOf(String fileName, String base) {
        if (fileName != null && base != null && fileName.length() > base.length()
                && fileName.toLowerCase(Locale.ROOT).startsWith(base.toLowerCase(Locale.ROOT))) {
            return fileName.substring(base.length()).toLowerCase(Locale.ROOT);
        }
        return "";
    }

    // ==================== 参数解析 ====================

    private JsonNode parseArguments(String toolInput) {
        String json = toolInput == null || toolInput.isBlank() ? "{}" : toolInput;
        try {
            JsonNode node = objectMapper.readTree(json);
            if (node == null || !node.isObject()) {
                throw new IllegalArgumentException("工具入参不是 JSON 对象");
            }
            return node;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("解析工具入参失败：" + e.getMessage(), e);
        }
    }

    private static String requireText(JsonNode args, String field) {
        JsonNode node = args.get(field);
        if (node == null || !node.isTextual() || node.asText().isBlank()) {
            throw new IllegalArgumentException("工具入参缺少必填字段：" + field);
        }
        return node.asText().trim();
    }

    private static String optionalText(JsonNode args, String field) {
        JsonNode node = args.get(field);
        if (node == null || !node.isTextual() || node.asText().isBlank()) {
            return null;
        }
        return node.asText().trim();
    }

    private static List<String> requireTextArray(JsonNode args, String field) {
        JsonNode node = args.get(field);
        if (node == null || !node.isArray() || node.isEmpty()) {
            throw new IllegalArgumentException("工具入参缺少必填数组字段：" + field);
        }
        List<String> values = new ArrayList<>();
        for (JsonNode item : node) {
            if (item == null || !item.isTextual() || item.asText().isBlank()) {
                throw new IllegalArgumentException("工具入参 " + field + " 不能包含空值");
            }
            values.add(item.asText().trim());
        }
        return values;
    }

    private static Path requireAbsoluteDirectory(String rawPath) {
        Path path = Paths.get(rawPath);
        if (!path.isAbsolute()) {
            throw new IllegalArgumentException("目录必须是绝对路径：" + rawPath);
        }
        return normalize(path);
    }

    private static Path resolveAbsoluteOutputFile(String rawPath, String expectedSuffix) {
        Path path = Paths.get(rawPath);
        if (!path.isAbsolute()) {
            throw new IllegalArgumentException("目标路径必须是绝对路径：" + rawPath);
        }
        Path normalized = normalize(path);
        if (!normalized.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(expectedSuffix)) {
            throw new IllegalArgumentException("目标路径后缀必须为 " + expectedSuffix + "：" + rawPath);
        }
        if (Files.exists(normalized) && !Files.isRegularFile(normalized)) {
            throw new IllegalArgumentException("目标路径不是普通文件：" + rawPath);
        }
        return normalized;
    }

    private static Path normalize(Path path) {
        return path.toAbsolutePath().normalize();
    }
}