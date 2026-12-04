package net.kick.bis.domain.problemScan.service;

/*
 * 文件职责：工具箱「问题 Mod 查找」（二分法）：读取 Mod 列表、驱动聚合根推进轮次、搬移文件与持久化。
 * 所属层：领域服务层（domain.problemScan），被 ProblemScanController 调用。
 * 关键依赖：ModManageService（列出 Mod）、IProblemScanRepository（SQLite 会话存储）、
 *           ProblemScanSession（聚合根，负责状态流转与不变量）。
 * 数据流：会话持久化在 problem_scan_session / problem_scan_item；启用状态通过 VPK 在根目录与 disabled/ 之间移动表达。
 * 结构说明：状态规则全部在聚合根内；本服务只做「校验磁盘 → 调聚合 → 落库」的编排。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.mod.model.entity.ModEntity;
import net.kick.bis.domain.mod.service.IModManageService;
import net.kick.bis.domain.problemScan.adapter.repository.IProblemScanRepository;
import net.kick.bis.domain.problemScan.model.aggregate.ProblemScanSession;
import net.kick.bis.domain.problemScan.model.entity.ProblemScanItem;
import net.kick.bis.types.enums.ModLocationEnum;
import net.kick.bis.types.enums.ProblemScanSubmitResultEnum;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 工具箱：问题 Mod 查找（二分法）。
 *
 * <p>每轮把当前候选集按名称排序后一刀两半：前半禁用、后半保留启用。
 * 用户启动游戏测试后反馈「仍有问题」→ 保留启用的一半；「恢复正常」→ 保留被禁用的一半。
 *
 * <p>职责边界：本服务只负责编排——
 * 扫描 Mod → 交给聚合根推进 → 按聚合根给出的集合搬文件 → 落库。
 * 五组条目之间的一致性由 {@link ProblemScanSession} 保证，本类不再逐字段赋值。
 *
 * <p>生命周期：Spring 单例（@Service）。业务状态全在数据库与磁盘，进程重启后可继续。
 * <p>线程安全：本类没有锁；start/submit/restore 并发执行会互相覆盖会话与文件移动结果。
 * <p>持有的可变状态：无。
 */
@Slf4j
@Service
public class ProblemScanService implements IProblemScanService {

    @Autowired
    private IModManageService modManageService;

    @Autowired
    private IProblemScanRepository problemScanRepository;

    /**
     * 读取当前查找会话；不存在时返回空会话。
     *
     * @return 会话聚合；读取失败时返回空会话并带上 message
     * 副作用：只读 problem_scan_session / problem_scan_item
     */
    @Override
    public ProblemScanSession getSession() {
        try {
            ProblemScanSession session = problemScanRepository.find();
            return session == null ? ProblemScanSession.empty() : session;
        } catch (Exception e) {
            log.warn("读取问题 Mod 查找会话失败", e);
            ProblemScanSession empty = ProblemScanSession.empty();
            empty.changeMessage(e.getMessage());
            return empty;
        }
    }

    /**
     * 开始查找：收集已启用的根目录 Mod，校验文件状态后由聚合根推进第一轮。
     *
     * @param addonDir addons 根目录
     * @return 首轮会话；只有一个候选时直接为 FOUND
     * @throws IllegalArgumentException 目录为空、已有进行中会话、没有已启用 Mod、文件名重复或文件状态变化
     * @throws IllegalStateException 目标 disabled 文件已存在导致无法安全切换
     * 副作用：写 problem_scan_session / problem_scan_item；把候选集前半的 VPK 移动到 disabled/
     */
    @Override
    public ProblemScanSession start(String addonDir) {
        if (StringUtils.isBlank(addonDir)) {
            throw new IllegalArgumentException("请先在设置中选择 addons 目录");
        }
        if (getSession().isActive()) {
            throw new IllegalArgumentException("已有进行中的查找，请先退出并恢复");
        }
        Path root = Paths.get(addonDir);
        List<ProblemScanItem> candidates = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ModEntity mod : modManageService.listMods(addonDir)) {
            if (mod.getLocation() != ModLocationEnum.ROOT || !mod.isEnabled()) {
                continue;
            }
            ProblemScanItem item = ProblemScanItem.fromMod(mod);
            if (!seen.add(item.getCacheKey())) {
                throw new IllegalArgumentException("发现重复文件名，无法安全查找：" + item.getName());
            }
            candidates.add(item);
        }
        validateItems(root, candidates);

        ProblemScanSession session = ProblemScanSession.start(root.toString(), now(), candidates);
        applyRound(root, session);
        if (!session.isFound()) {
            save(session);
        }
        return session;
    }

    /**
     * 提交本轮结果：由聚合根决定保留哪一半并推进轮次，本方法只负责搬文件与落库。
     *
     * @param result STILL_EXISTS（仍有问题）或 GONE（已恢复正常）
     * @return 下一轮会话，或 status=FOUND 的最终结果
     * @throws IllegalArgumentException 会话不存在/非进行中、result 为空、反馈后候选集为空
     * @throws IllegalStateException 文件移动失败或检测到重复/被修改的文件
     * 副作用：恢复原始状态后按新一轮结果搬移文件；写或删除会话表
     */
    @Override
    public ProblemScanSession submit(ProblemScanSubmitResultEnum result) {
        ProblemScanSession session = loadRequired();
        session.accept(result);
        session.touch(now());
        if (session.isFound()) {
            restoreAll(root(session), session.getOriginalEnabled());
            refreshPaths(session, root(session));
            deleteSession();
            return session;
        }
        applyRound(root(session), session);
        save(session);
        return session;
    }

    /**
     * 退出查找：把所有 Mod 恢复为原始启用状态并删除会话。
     *
     * @return status=RESTORED 的会话；没有会话时返回空会话
     * @throws IllegalStateException 文件移动失败
     * 副作用：移动 addons 下 VPK 回原始位置；逻辑删除会话与明细行
     */
    @Override
    public ProblemScanSession restore() {
        ProblemScanSession session;
        try {
            session = loadRequired();
        } catch (IllegalArgumentException e) {
            return ProblemScanSession.empty();
        }
        Path root = root(session);
        restoreAll(root, session.getOriginalEnabled());
        session.markRestored();
        session.touch(now());
        deleteSession();
        refreshPaths(session, root);
        return session;
    }

    /**
     * 通过 cmd start 调起 steam://rungameid/550 启动 L4D2（仅校验命令是否成功发起）。
     *
     * @return 启动成功返回 true
     * @throws IllegalStateException 进程启动失败
     * 副作用：启动外部进程；不校验游戏是否真的启动
     */
    @Override
    public boolean launchGame() {
        try {
            new ProcessBuilder("cmd", "/c", "start", "", "steam://rungameid/550").start();
            return true;
        } catch (IOException e) {
            throw new IllegalStateException("启动 L4D2 失败：" + e.getMessage(), e);
        }
    }

    // ==================== 磁盘编排 ====================

    /**
     * 按聚合根当前的 appliedDisabled 落实磁盘状态：先全部恢复启用，再禁用需要禁用的。
     *
     * <p>聚合根已经算好「应该禁用哪些」，这里只负责把磁盘搬成那个样子。
     *
     * @param root    addons 根目录
     * @param session 聚合根
     */
    private void applyRound(Path root, ProblemScanSession session) {
        restoreAll(root, session.getOriginalEnabled());
        for (ProblemScanItem item : session.getAppliedDisabled()) {
            setEnabled(root, item, false);
        }
        refreshPaths(session, root);
        verifyRound(session, root);
    }

    /** 把给定条目全部移回根目录（启用位置） */
    private void restoreAll(Path root, List<ProblemScanItem> items) {
        for (ProblemScanItem item : items) {
            setEnabled(root, item, true);
        }
    }

    /**
     * 在根目录与 disabled 之间移动 VPK 文件来切换启用状态，目标已存在时拒绝操作。
     *
     * <p>TODO(重构): 这里只移动 VPK，不同步同名 .jpg/.png/.meta 等伴随文件，
     * 而 ModManageService.toggle 会一起移动；两条实现行为不一致，恢复后可能出现图片与 Mod 分离。
     * 建议抽出统一的 ModFileStorage 端口供两处复用。
     */
    private void setEnabled(Path root, ProblemScanItem item, boolean enabled) {
        Resolved resolved = resolve(root, item);
        if (resolved.enabled == enabled) {
            item.updatePath(resolved.path.toString());
            return;
        }
        Path target = enabled
                ? root.resolve(item.getName())
                : root.resolve(ModLocationEnum.DISABLED.getValue()).resolve(item.getName());
        if (Files.exists(target)) {
            throw new IllegalStateException("目标文件已存在：" + target);
        }
        try {
            if (!enabled) {
                Files.createDirectories(target.getParent());
            }
            Files.move(resolved.path, target);
        } catch (IOException e) {
            throw new IllegalStateException("切换 " + item.getName() + " 失败：" + e.getMessage(), e);
        }
        item.updatePath(target.toString());
    }

    private Resolved resolve(Path root, ProblemScanItem item) {
        Path rootPath = root.resolve(item.getName());
        Path disabledPath = root.resolve(ModLocationEnum.DISABLED.getValue()).resolve(item.getName());

        Match rootMatch = match(rootPath, item);
        Match disabledMatch = match(disabledPath, item);

        if (rootMatch.matches && disabledMatch.matches) {
            throw new IllegalStateException("发现重复文件，无法安全切换：" + item.getName());
        }
        if (rootMatch.matches) {
            return new Resolved(rootPath, true);
        }
        if (disabledMatch.matches) {
            return new Resolved(disabledPath, false);
        }
        if (rootMatch.exists || disabledMatch.exists) {
            throw new IllegalStateException("文件 " + item.getName() + " 已被修改，查找会话已不安全");
        }
        throw new IllegalStateException("文件不存在：" + item.getName());
    }

    private Match match(Path path, ProblemScanItem item) {
        if (!Files.isRegularFile(path)) {
            return new Match(Files.exists(path), false);
        }
        try {
            long size = Files.size(path);
            long modified = Files.getLastModifiedTime(path).toMillis();
            return new Match(true, item.stillMatches(size, modified));
        } catch (IOException e) {
            throw new IllegalStateException("读取文件状态失败：" + path, e);
        }
    }

    /** 校验磁盘实际状态与聚合根记录一致，不一致说明有外部改动 */
    private void verifyRound(ProblemScanSession session, Path root) {
        for (ProblemScanItem item : session.getAppliedDisabled()) {
            if (resolve(root, item).enabled) {
                throw new IllegalStateException("本轮禁用未生效：" + item.getName());
            }
        }
        for (ProblemScanItem item : session.getCurrentEnabled()) {
            if (!resolve(root, item).enabled) {
                throw new IllegalStateException("本轮启用状态异常：" + item.getName());
            }
        }
    }

    /** 把磁盘上的真实路径写回会话（文件位置可能被上一次操作改变） */
    private void refreshPaths(ProblemScanSession session, Path root) {
        for (ProblemScanItem item : session.getOriginalEnabled()) {
            session.updatePath(item.getName(), resolve(root, item).path.toString());
        }
        for (ProblemScanItem item : session.getCurrentCandidates()) {
            session.updatePath(item.getName(), resolve(root, item).path.toString());
        }
        for (ProblemScanItem item : session.getCurrentDisabled()) {
            session.updatePath(item.getName(), resolve(root, item).path.toString());
        }
        for (ProblemScanItem item : session.getCurrentEnabled()) {
            session.updatePath(item.getName(), resolve(root, item).path.toString());
        }
        if (session.getSuspiciousMod() != null) {
            try {
                session.updatePath(session.getSuspiciousMod().getName(),
                        resolve(root, session.getSuspiciousMod()).path.toString());
            } catch (RuntimeException ignored) {
                // 已找到结果时路径只用于展示
            }
        }
    }

    private void validateItems(Path root, List<ProblemScanItem> items) {
        for (ProblemScanItem item : items) {
            Match rootMatch = match(root.resolve(item.getName()), item);
            if (!rootMatch.matches) {
                throw new IllegalArgumentException("文件状态已变化，请刷新后重试：" + item.getName());
            }
            if (Files.exists(root.resolve(ModLocationEnum.DISABLED.getValue()).resolve(item.getName()))) {
                throw new IllegalArgumentException("disabled 目录中已存在同名文件，无法安全禁用：" + item.getName());
            }
        }
    }

    // ==================== 会话读写 ====================

    private Path root(ProblemScanSession session) {
        if (StringUtils.isBlank(session.getRootDir())) {
            throw new IllegalArgumentException("查找会话缺少 addons 目录");
        }
        return Paths.get(session.getRootDir());
    }

    private ProblemScanSession loadRequired() {
        ProblemScanSession session = problemScanRepository.find();
        if (session == null) {
            throw new IllegalArgumentException("没有正在进行的问题 Mod 查找");
        }
        return session;
    }

    private void save(ProblemScanSession session) {
        try {
            problemScanRepository.save(session);
        } catch (Exception e) {
            throw new IllegalStateException("保存查找会话失败：" + e.getMessage(), e);
        }
    }

    private void deleteSession() {
        try {
            problemScanRepository.delete();
        } catch (Exception e) {
            log.warn("删除问题 Mod 查找会话失败", e);
        }
    }

    private String now() {
        return OffsetDateTime.now().toString();
    }

    private record Resolved(Path path, boolean enabled) {
    }

    private record Match(boolean exists, boolean matches) {
    }
}
