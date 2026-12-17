package net.kick.bis.domain.vpk.service.support;

/*
 * 文件职责：把 VpkArchive / VpkEditSession 适配成 VpkModelDecoder.Source，并把多个来源串成查找链。
 * 所属领域：vpk。
 * 关键依赖：VpkArchive、VpkEditSession、VpkModelDecoder.Source。
 * 边界：只负责“从哪里读字节”，不解析任何模型或材质格式。
 */

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * 模型解码用的文件来源适配器。
 *
 * <p>三种来源：
 * <ul>
 *   <li>{@link #archive}：一个已打开的 VPK 归档（当前 VPK）。</li>
 *   <li>{@link #session}：编辑会话，优先读工作区里被替换过的文件，其次读源 VPK。</li>
 *   <li>{@link #chain}：按顺序依次尝试多个来源，前面的来源优先。</li>
 * </ul>
 *
 * <p>生命周期：静态工具类，禁止实例化；每次调用返回的 Source 都是一次性对象。
 * 线程安全：archive 来源依赖调用方保证同一 VpkArchive 不被并发读取（VpkArchive 自身不是线程安全的）。
 */
public final class VpkSources {

    /** 当前 VPK 的来源说明 */
    public static final String ORIGIN_CURRENT = "当前 VPK";
    /** 编辑会话工作区的来源说明 */
    public static final String ORIGIN_SESSION = "编辑会话工作区";

    private VpkSources() {
    }

    /**
     * 已打开的 VPK 归档来源。
     *
     * @param archive  已打开的归档，由调用方负责关闭
     * @param maxBytes 允许读取的单个条目上限，超过视为不存在
     * @param origin   来源说明文字
     * @return 来源对象
     */
    public static VpkModelDecoder.Source archive(VpkArchive archive, long maxBytes, String origin) {
        return new VpkModelDecoder.Source() {
            @Override
            public boolean exists(String entryPath) throws IOException {
                return entry(archive, entryPath, maxBytes) != null;
            }

            @Override
            public byte[] read(String entryPath) throws IOException {
                VpkArchive.Entry entry = entry(archive, entryPath, maxBytes);
                return entry == null ? null : archive.read(entry);
            }

            @Override
            public String origin(String entryPath) throws IOException {
                return entry(archive, entryPath, maxBytes) == null ? null : origin;
            }
        };
    }

    /**
     * 编辑会话来源：工作区里有该路径的修改时读工作区，否则读会话的源 VPK。
     *
     * @param session  编辑会话；调用方需在 session 对象上同步后再使用返回的来源
     * @param maxBytes 允许读取的单个文件上限，超过视为不存在
     * @return 来源对象
     */
    public static VpkModelDecoder.Source session(VpkEditSession session, long maxBytes) {
        return new VpkModelDecoder.Source() {
            @Override
            public boolean exists(String entryPath) throws IOException {
                if (overlay(entryPath) != null) {
                    return true;
                }
                try (VpkArchive archive = VpkArchive.open(session.source())) {
                    return entry(archive, entryPath, maxBytes) != null;
                }
            }

            @Override
            public byte[] read(String entryPath) throws IOException {
                Path overlay = overlay(entryPath);
                if (overlay != null) {
                    return Files.readAllBytes(overlay);
                }
                try (VpkArchive archive = VpkArchive.open(session.source())) {
                    VpkArchive.Entry entry = entry(archive, entryPath, maxBytes);
                    return entry == null ? null : archive.read(entry);
                }
            }

            @Override
            public String origin(String entryPath) throws IOException {
                if (overlay(entryPath) != null) {
                    return ORIGIN_SESSION;
                }
                try (VpkArchive archive = VpkArchive.open(session.source())) {
                    return entry(archive, entryPath, maxBytes) == null ? null : ORIGIN_CURRENT;
                }
            }

            private Path overlay(String entryPath) throws IOException {
                Path overlay = session.overlay(entryPath);
                return overlay != null && Files.size(overlay) <= maxBytes ? overlay : null;
            }
        };
    }

    /**
     * 串联多个来源：读取与定位都取第一个拥有该条目的来源。
     *
     * @param sources 来源列表，按优先级从高到低
     * @return 来源对象
     */
    public static VpkModelDecoder.Source chain(VpkModelDecoder.Source... sources) {
        return new VpkModelDecoder.Source() {
            @Override
            public boolean exists(String entryPath) throws IOException {
                return origin(entryPath) != null;
            }

            @Override
            public byte[] read(String entryPath) throws IOException {
                for (VpkModelDecoder.Source source : sources) {
                    byte[] data = source.read(entryPath);
                    if (data != null) {
                        return data;
                    }
                }
                return null;
            }

            @Override
            public String origin(String entryPath) throws IOException {
                for (VpkModelDecoder.Source source : sources) {
                    String origin = source.origin(entryPath);
                    if (origin != null) {
                        return origin;
                    }
                }
                return null;
            }
        };
    }

    /** 归档内可读取的内嵌条目；不存在、属于外部卷或超过上限时返回 null */
    private static VpkArchive.Entry entry(VpkArchive archive, String entryPath, long maxBytes) {
        if (entryPath == null || entryPath.isBlank()) {
            return null;
        }
        VpkArchive.Entry entry = archive.findByPath(entryPath);
        if (entry == null || !VpkArchive.isEmbedded(entry) || VpkArchive.totalSize(entry) > maxBytes) {
            return null;
        }
        return entry;
    }

    /** 路径统一成小写并使用 / 分隔，用作不区分大小写的索引键 */
    public static String normalize(String entryPath) {
        return entryPath.replace('\\', '/').trim().toLowerCase(Locale.ROOT);
    }
}
