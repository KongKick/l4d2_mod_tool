package net.kick.bis.domain.download.service.locator;

/*
 * 文件职责：下载文件定位责任链的节点基类，继承项目通用责任链 AbstractLogicLink。
 * 所属领域：download。
 * 关键依赖：AbstractLogicLink（types 模块的通用单链责任链）、DownloadLocateQuery / FileLocateCandidate。
 * 数据来源/去向：各定位节点继承；模板方法 apply 统一做「本节点命中 → 返回；未命中 → next 转发」。
 */

import net.kick.bis.domain.download.model.valobj.DownloadLocateQuery;
import net.kick.bis.domain.download.model.valobj.FileLocateCandidate;
import net.kick.bis.types.common.FileTypeConstants;
import net.kick.bis.types.enums.ModLocationEnum;
import net.kick.bis.wrench.structure.link.single.AbstractLogicLink;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * 定位节点基类。
 *
 * <p>继承 {@link AbstractLogicLink}，复用项目已有的责任链骨架：节点持有 next 引用、
 * {@code appendNext} 装配、{@code next(...)} 向下转发。子类只实现 {@link #doLocate} 的判定逻辑，
 * 命中/未命中的流转由本类的 {@link #apply} 统一处理。
 *
 * <p>链路约定：节点返回空列表 = 未命中，继续走下一环；返回非空 = 命中，链路短路。
 *
 * <p>生命周期：Spring 单例（无状态）。
 * <p>线程安全：无实例字段，可并发调用。
 * <p>持有的可变状态：无。
 */
public abstract class AbstractLocateNode
        extends AbstractLogicLink<DownloadLocateQuery, LocateContext, List<FileLocateCandidate>> {

    /**
     * 节点执行入口：本节点命中就返回，未命中则转发给下一节点。
     *
     * @param query   定位查询
     * @param context 定位上下文（已解析的 addons 根目录）
     * @return 候选列表；链尾仍未命中返回空列表
     * @throws Exception 下一节点执行失败
     */
    @Override
    public List<FileLocateCandidate> apply(DownloadLocateQuery query, LocateContext context) throws Exception {
        List<FileLocateCandidate> hits = doLocate(query, context);
        if (hits != null && !hits.isEmpty()) {
            return hits;
        }
        // 链尾（无下一节点）视为全部未命中
        if (next() == null) {
            return List.of();
        }
        return next(query, context);
    }

    /**
     * 本节点的判定逻辑。
     *
     * @param query   定位查询
     * @param context 定位上下文
     * @return 命中的候选；未命中返回空列表，不要返回 null
     */
    protected abstract List<FileLocateCandidate> doLocate(DownloadLocateQuery query, LocateContext context);

    /**
     * 安全地把路径转成候选；不在 addons 之下、不是普通文件、解析失败时返回 null。
     *
     * @param context   定位上下文，提供基准目录
     * @param path      待校验路径
     * @param reason    命中方式
     * @param confident 是否高可信
     * @return 候选；不合法时返回 null
     */
    protected FileLocateCandidate toCandidate(LocateContext context, Path path,
                                              FileLocateCandidate.MatchReason reason, boolean confident) {
        Path root = context == null ? null : context.root();
        if (root == null || path == null) {
            return null;
        }
        Path normalized;
        try {
            normalized = path.toAbsolutePath().normalize();
        } catch (Exception e) {
            return null;
        }
        // 必须严格位于 addons 根目录之下，防止路径穿越
        if (!normalized.startsWith(root) || normalized.equals(root)) {
            return null;
        }
        if (!Files.isRegularFile(normalized)) {
            return null;
        }
        long size;
        try {
            size = Files.size(normalized);
        } catch (IOException e) {
            return null;
        }
        return FileLocateCandidate.builder()
                .path(normalized.toString())
                .fileName(normalized.getFileName().toString())
                .sizeBytes(size)
                .reason(reason)
                .confident(confident)
                .build();
    }

    /**
     * 构造单元素候选列表的便捷方法。
     *
     * @param candidate 候选；为 null 时返回空列表
     * @return 不可变列表
     */
    protected static List<FileLocateCandidate> single(FileLocateCandidate candidate) {
        if (candidate == null) {
            return List.of();
        }
        List<FileLocateCandidate> list = new ArrayList<>(1);
        list.add(candidate);
        return list;
    }

    /**
     * 需要扫描的目录：根目录 + disabled + workshop。
     *
     * @param context 定位上下文
     * @return 三个候选目录；root 为空时返回空列表
     */
    protected static List<Path> scanDirs(LocateContext context) {
        Path root = context == null ? null : context.root();
        if (root == null) {
            return List.of();
        }
        return List.of(
                root,
                root.resolve(ModLocationEnum.DISABLED.getValue()),
                root.resolve(ModLocationEnum.WORKSHOP.getValue()));
    }

    /** 解析基准目录；为空或非法返回 null */
    public static Path safeRoot(String saveDir) {
        if (saveDir == null || saveDir.isBlank()) {
            return null;
        }
        try {
            return Paths.get(saveDir).toAbsolutePath().normalize();
        } catch (Exception e) {
            return null;
        }
    }

    /** 仅扫描 VPK 文件时使用的通配符 */
    protected static String vpkPattern() {
        return "*" + FileTypeConstants.vpk();
    }
}
