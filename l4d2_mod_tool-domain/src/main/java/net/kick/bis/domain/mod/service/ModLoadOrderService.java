package net.kick.bis.domain.mod.service;

/*
 * 文件职责：读写 addons 目录上一级的 addonlist.txt —— L4D2 的 Mod 加载顺序配置。
 * 所属领域：mod（Mod 管理）。
 * 关键依赖：仅 JDK（Files / Charset），不依赖 Spring 之外的组件。
 * 被谁调用：trigger 层 ModLoadOrderController。
 * 数据来源/去向：磁盘文件 addons/../addonlist.txt；读取只读，保存在同目录写临时文件后原子替换。
 * 结构说明：无实例状态；编码策略与条目保留规则集中在 read/save 两个入口。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.mod.model.valobj.ModLoadOrder;
import net.kick.bis.domain.mod.model.valobj.ModLoadOrderEntry;
import net.kick.bis.types.common.FileTypeConstants;
import net.kick.bis.types.enums.ModLocationEnum;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * addonlist.txt 读写服务。
 *
 * <p>格式约定（Valve KeyValues）：
 * <pre>
 * "AddonList"
 * {
 *     "xxx.vpk"       "1"
 * }
 * </pre>
 * 值 "1" 表示启用、"0" 表示禁用；条目出现的先后顺序即游戏加载顺序。
 *
 * <p>编码约定：游戏按系统 ANSI（简体中文系统为 GBK）读写该文件，
 * 若被改成 UTF-8，游戏会认为列表失效并重写。因此保存时必须沿用原文件编码：
 * 读取时通过 BOM / UTF-8 合法性判断，原文件为 ANSI 时以 GBK 解码，
 * 新建文件默认 GBK；GBK 无法表示的文件名直接拒绝保存，避免写成问号。
 *
 * <p>生命周期：Spring 单例（@Service），无可变字段。
 * <p>线程安全：无状态；并发保存同一文件时以最后一次原子替换为准，不会产生半截文件。
 * <p>可变状态：无。
 */
@Slf4j
@Service
public class ModLoadOrderService implements IModLoadOrderService {

    /** addonlist.txt 文件名 */
    private static final String ADDON_LIST_FILE = "addonlist" + FileTypeConstants.txt();

    /** 条目行：两个双引号字符串；文件名允许包含空格 */
    private static final Pattern ENTRY_PATTERN = Pattern.compile("\"([^\"]+)\"\\s+\"([^\"]+)\"");

    /** 简体中文 Windows 的游戏 ANSI 编码 */
    private static final Charset GBK = Charset.forName("GBK");

    /** addonlist.txt 的磁盘编码 */
    private enum Encoding {
        /** 系统 ANSI（GBK），游戏默认 */
        ANSI,
        /** 无 BOM 的 UTF-8（部分工具写出的格式） */
        UTF8,
        /** 带 BOM 的 UTF-8 */
        UTF8_BOM
    }

    /** 单次读取结果：编码 + 条目（保留原始文件名大小写与启用值） */
    private record AddonListFile(Encoding encoding, List<Entry> entries) {
    }

    /** 单个条目：文件名 + 启用值（"1"/"0"） */
    private record Entry(String name, String value) {
    }

    @Override
    public ModLoadOrder read(String addonDir) throws IOException {
        Path path = resolvePath(addonDir);
        if (!Files.isRegularFile(path)) {
            return new ModLoadOrder(false, List.of());
        }
        AddonListFile file = readFile(path);
        List<String> names = new ArrayList<>(file.entries().size());
        for (Entry entry : file.entries()) {
            names.add(entry.name());
        }
        return new ModLoadOrder(true, names);
    }

    @Override
    public void save(String addonDir, List<String> fileNames) throws IOException {
        if (fileNames == null || fileNames.isEmpty()) {
            throw new IllegalArgumentException("加载顺序为空");
        }
        Path path = resolvePath(addonDir);
        Encoding encoding = Encoding.ANSI;
        List<Entry> existingEntries = List.of();
        if (Files.isRegularFile(path)) {
            AddonListFile file = readFile(path);
            encoding = file.encoding();
            existingEntries = file.entries();
        }

        // 既有条目的启用值按小写文件名索引；重复条目只保留第一条
        Map<String, Entry> existingByName = new HashMap<>();
        for (Entry entry : existingEntries) {
            existingByName.putIfAbsent(entry.name().toLowerCase(Locale.ROOT), entry);
        }

        List<Entry> finalEntries = new ArrayList<>(fileNames.size());
        Set<String> usedNames = new HashSet<>();
        Path addons = Paths.get(addonDir);
        for (String rawName : fileNames) {
            String name = toBaseName(rawName);
            if (name == null || !isLoadable(addons, name)) {
                // 请求里混入已删除文件时不写入无效条目
                continue;
            }
            String key = name.toLowerCase(Locale.ROOT);
            if (!usedNames.add(key)) {
                continue;
            }
            Entry existing = existingByName.get(key);
            finalEntries.add(existing == null ? new Entry(name, "1") : existing);
        }
        if (finalEntries.isEmpty()) {
            throw new IllegalArgumentException("加载顺序为空，已取消保存");
        }

        // 请求中未出现、但仍能加载的旧条目追加到末尾，避免编辑器漏列时误删顺序
        for (Entry entry : existingEntries) {
            String key = entry.name().toLowerCase(Locale.ROOT);
            if (!usedNames.add(key)) {
                continue;
            }
            if (isLoadable(addons, entry.name())) {
                finalEntries.add(entry);
            }
        }

        writeFile(path, finalEntries, encoding);
        log.info("加载顺序已保存: {} 条 -> {}", finalEntries.size(), path);
    }

    @Override
    public void renameEntry(String addonDir, String oldName, String newName) throws IOException {
        Path path = resolvePath(addonDir);
        if (!Files.isRegularFile(path)) {
            return;
        }
        AddonListFile file = readFile(path);
        boolean changed = false;
        List<Entry> entries = new ArrayList<>(file.entries().size());
        for (Entry entry : file.entries()) {
            if (entry.name().equalsIgnoreCase(oldName)) {
                entries.add(new Entry(newName, entry.value()));
                changed = true;
            } else {
                entries.add(entry);
            }
        }
        if (!changed) {
            return;
        }
        writeFile(path, entries, file.encoding());
        log.info("addonlist 条目已重命名: {} -> {}", oldName, newName);
    }

    @Override
    public void removeEntry(String addonDir, String fileName) throws IOException {
        Path path = resolvePath(addonDir);
        if (!Files.isRegularFile(path)) {
            return;
        }
        AddonListFile file = readFile(path);
        boolean changed = false;
        List<Entry> entries = new ArrayList<>(file.entries().size());
        for (Entry entry : file.entries()) {
            if (entry.name().equalsIgnoreCase(fileName)) {
                changed = true;
            } else {
                entries.add(entry);
            }
        }
        if (!changed) {
            return;
        }
        writeFile(path, entries, file.encoding());
        log.info("addonlist 条目已删除: {}", fileName);
    }

    @Override
    public ModLoadOrderEntry findEntry(String addonDir, String fileName) throws IOException {
        Path path = resolvePath(addonDir);
        if (!Files.isRegularFile(path)) {
            return null;
        }
        AddonListFile file = readFile(path);
        for (int i = 0; i < file.entries().size(); i++) {
            Entry entry = file.entries().get(i);
            if (entry.name().equalsIgnoreCase(fileName)) {
                return new ModLoadOrderEntry(entry.name(), entry.value(), i);
            }
        }
        return null;
    }

    @Override
    public void insertEntry(String addonDir, ModLoadOrderEntry entry) throws IOException {
        if (entry == null || entry.getName() == null || entry.getName().isBlank()) {
            return;
        }
        Path path = resolvePath(addonDir);
        // 文件不存在时按新建处理：走「默认 GBK」，与原保存逻辑保持一致
        Encoding encoding = Encoding.ANSI;
        List<Entry> existing = new ArrayList<>();
        if (Files.isRegularFile(path)) {
            AddonListFile file = readFile(path);
            encoding = file.encoding();
            existing.addAll(file.entries());
        }
        // 已存在同名条目时不重复插入，避免恢复后出现重复行
        for (Entry item : existing) {
            if (item.name().equalsIgnoreCase(entry.getName())) {
                return;
            }
        }
        String value = entry.getValue() == null || entry.getValue().isBlank() ? "1" : entry.getValue();
        int index = Math.max(0, Math.min(entry.getIndex(), existing.size()));
        existing.add(index, new Entry(entry.getName(), value));

        // 原文件是 GBK 但新文件名含 GBK 无法表示的字符时，退回 UTF-8，避免整个文件写不进去
        try {
            writeFile(path, existing, encoding);
        } catch (IllegalArgumentException e) {
            if (encoding == Encoding.UTF8 || encoding == Encoding.UTF8_BOM) {
                throw e;
            }
            log.warn("addonlist 按原编码写入失败，改用 UTF-8: {}", entry.getName());
            writeFile(path, existing, Encoding.UTF8);
        }
        log.info("addonlist 条目已恢复: {} -> 位置 {}", entry.getName(), index);
    }

    // ==================== 文件读写 ====================
    /** addonlist.txt 位于 addons 目录的上一级 */
    private static Path resolvePath(String addonDir) {
        Path addons = Paths.get(addonDir).toAbsolutePath().normalize();
        Path parent = addons.getParent();
        if (parent == null) {
            throw new IllegalArgumentException("addons 目录没有上级目录：" + addonDir);
        }
        return parent.resolve(ADDON_LIST_FILE);
    }

    /** 读取并解析文件，记录编码 */
    private static AddonListFile readFile(Path path) throws IOException {
        byte[] raw = Files.readAllBytes(path);
        Encoding encoding = detectEncoding(raw);
        byte[] content = encoding == Encoding.UTF8_BOM
                ? Arrays.copyOfRange(raw, 3, raw.length)
                : raw;
        String text = encoding == Encoding.ANSI
                ? new String(content, GBK)
                : new String(content, StandardCharsets.UTF_8);
        return new AddonListFile(encoding, parse(text));
    }

    /** 按 BOM / UTF-8 合法性判断编码；不合法时视为系统 ANSI */
    private static Encoding detectEncoding(byte[] raw) {
        if (raw.length >= 3
                && (raw[0] & 0xFF) == 0xEF
                && (raw[1] & 0xFF) == 0xBB
                && (raw[2] & 0xFF) == 0xBF) {
            return Encoding.UTF8_BOM;
        }
        try {
            StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(raw));
            return Encoding.UTF8;
        } catch (CharacterCodingException e) {
            return Encoding.ANSI;
        }
    }

    /** 解析 AddonList 块内的键值对，保持文件中的出现顺序 */
    private static List<Entry> parse(String text) {
        List<Entry> entries = new ArrayList<>();
        boolean inBlock = false;
        for (String rawLine : text.split("\\R")) {
            String line = rawLine.trim();
            if (line.isEmpty() || line.startsWith("//")) {
                continue;
            }
            if (line.contains("}")) {
                inBlock = false;
                continue;
            }
            if (line.contains("{")) {
                inBlock = true;
                continue;
            }
            if (!inBlock) {
                continue;
            }
            Matcher matcher = ENTRY_PATTERN.matcher(line);
            if (matcher.find()) {
                entries.add(new Entry(matcher.group(1), matcher.group(2)));
            }
        }
        return entries;
    }

    /** 按原编码写出；同目录临时文件 + 原子替换，避免中途失败留下半截文件 */
    private static void writeFile(Path path, List<Entry> entries, Encoding encoding) throws IOException {
        StringBuilder text = new StringBuilder("\"AddonList\"\n{\n");
        for (Entry entry : entries) {
            text.append('\t').append('"').append(entry.name()).append('"')
                    .append("\t\t\"").append(entry.value()).append("\"\n");
        }
        text.append("}\n");
        byte[] data = encode(text.toString(), encoding);

        Path directory = path.getParent();
        Path temp = Files.createTempFile(directory, "addonlist-", ".tmp");
        try {
            Files.write(temp, data);
            try {
                Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    /** 文本 -> 目标编码字节；ANSI 下无法表示时直接报错，避免静默写成问号 */
    private static byte[] encode(String text, Encoding encoding) throws IOException {
        if (encoding == Encoding.UTF8) {
            return text.getBytes(StandardCharsets.UTF_8);
        }
        if (encoding == Encoding.UTF8_BOM) {
            byte[] body = text.getBytes(StandardCharsets.UTF_8);
            byte[] result = new byte[body.length + 3];
            result[0] = (byte) 0xEF;
            result[1] = (byte) 0xBB;
            result[2] = (byte) 0xBF;
            System.arraycopy(body, 0, result, 3, body.length);
            return result;
        }
        CharsetEncoder encoder = GBK.newEncoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            ByteBuffer buffer = encoder.encode(CharBuffer.wrap(text));
            byte[] result = new byte[buffer.remaining()];
            buffer.get(result);
            return result;
        } catch (CharacterCodingException e) {
            throw new IllegalArgumentException("addonlist.txt 中存在 GBK 无法表示的字符，无法按游戏 ANSI 编码保存");
        }
    }

    // ==================== 条目处理 ====================

    /** 只保留 base name，拒绝路径穿越；非法返回 null */
    private static String toBaseName(String rawName) {
        if (rawName == null) {
            return null;
        }
        String trimmed = rawName.trim();
        if (trimmed.isEmpty() || ".".equals(trimmed) || "..".equals(trimmed)) {
            return null;
        }
        int slash = Math.max(trimmed.lastIndexOf('/'), trimmed.lastIndexOf('\\'));
        String name = slash >= 0 ? trimmed.substring(slash + 1) : trimmed;
        if (name.isEmpty() || ".".equals(name) || "..".equals(name)) {
            return null;
        }
        return name;
    }

    /** 文件是否仍能参与加载：根目录或 workshop 下存在同名文件 */
    private static boolean isLoadable(Path addons, String name) {
        if (Files.isRegularFile(addons.resolve(name))) {
            return true;
        }
        return Files.isRegularFile(addons.resolve(ModLocationEnum.WORKSHOP.getValue()).resolve(name));
    }
}
