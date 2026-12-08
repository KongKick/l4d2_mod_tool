package net.kick.bis.domain.server.service;

/*
 * 文件职责：服务器收藏/最近连接的 SQLite 存储，直连（steam://connect/）与 A2S_INFO 状态查询，
 *           以及收藏配置的 JSON 导入导出（文本 / 文件）。
 * 所属层：领域层（domain），被 trigger 层 ServerController 调用。
 * 关键依赖：IServerRepository（infrastructure 实现，SQLite server / recent_server 表）、
 *           Jackson ObjectMapper（配置导入导出）、UDP DatagramSocket（A2S 协议）、
 *           ProcessBuilder（调起 Steam/浏览器协议处理）。
 * 数据流：收藏与最近连接通过仓储读写 SQLite；status 只做瞬时网络查询，不持久化；
 *         导入导出在 server 表与 JSON 文本之间转换，文件读写用 JDK Files。
 */

import net.kick.bis.domain.server.model.valobj.RecentServer;
import net.kick.bis.domain.server.model.valobj.SavedServer;
import net.kick.bis.domain.server.model.valobj.ServerConfigEntry;
import net.kick.bis.domain.server.model.valobj.ServerConfigExport;
import net.kick.bis.domain.server.model.valobj.ServerImportResult;
import net.kick.bis.domain.server.model.valobj.ServerStatus;
import net.kick.bis.domain.server.model.valobj.ServerStorage;
import net.kick.bis.domain.server.adapter.repository.IServerRepository;
import net.kick.bis.types.enums.ServerSortEnum;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 服务器收藏与直连：收藏列表与最近连接持久化到 SQLite，直连通过 steam://connect/ 调起客户端，
 * 并提供 A2S_INFO 查询用于展示在线人数/地图，以及收藏配置的导入导出。
 *
 * <p>生命周期：Spring 单例（@Service），不缓存数据，每次读写直接访问 SQLite。
 * 线程安全：save/delete/join/export/import 为 synchronized，保证「写入 + 裁剪」与导入不交叉；
 * status 不持锁，可并发发起 UDP 查询。
 *
 * <p>持有的可变状态：无（ObjectMapper 为线程安全的单例）。
 */
@Service
public class ServerRegistryService implements IServerRegistryService {

    private static final int DEFAULT_PORT = 27015;
    private static final int MAX_RECENT = 10;
    private static final Pattern HOST_PATTERN = Pattern.compile("[A-Za-z0-9]([A-Za-z0-9.-]*[A-Za-z0-9])?");
    private static final String JSON_EXTENSION = ".json";
    private static final DateTimeFormatter EXPORT_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Autowired
    private IServerRepository serverRepository;

    @Autowired
    private ObjectMapper objectMapper;

    /**
     * 读取收藏（按 weight 降序）与最近连接列表。
     *
     * @return 存储快照（每次从库新建对象，调用方修改不影响库）
     * 副作用：只读 server / recent_server 表
     */
    @Override
    public ServerStorage get() {
        return ServerStorage.builder()
                .servers(serverRepository.findServers())
                .recent(serverRepository.findRecent(MAX_RECENT))
                .build();
    }

    /**
     * 读取收藏（按指定字段与方向排序）与最近连接列表。
     *
     * @param sort      排序字段：名称 / 创建时间 / 更新时间；null 按 weight 降序
     * @param ascending true 正序 / false 倒序
     * @return 存储快照（每次从库新建对象，调用方修改不影响库）
     * 副作用：只读 server / recent_server 表
     */
    @Override
    public ServerStorage get(ServerSortEnum sort, boolean ascending) {
        return ServerStorage.builder()
                .servers(serverRepository.findServers(sort, ascending))
                .recent(serverRepository.findRecent(MAX_RECENT))
                .build();
    }

    /**
     * 新增或更新收藏。
     *
     * @param request 请求模型；id 命中已有记录则更新，否则新建 UUID；address 必填并会规范化
     * @return 保存后的记录
     * @throws IllegalArgumentException 参数为空或地址非法
     * @throws IllegalStateException 数据库写入失败
     * 副作用：写入 server 表的一行
     */
    @Override
    public synchronized SavedServer save(SavedServer request) {
        if (request == null) {
            throw new IllegalArgumentException("参数为空");
        }
        String address = normalizeAddress(request.getAddress());
        String name = request.getName() == null ? "" : request.getName().trim();
        if (name.isEmpty()) {
            name = address;
        }
        SavedServer saved = request.getId() == null ? null : serverRepository.findServer(request.getId());
        if (saved == null) {
            saved = SavedServer.builder().id(UUID.randomUUID().toString()).build();
        }
        saved.setName(name);
        saved.setAddress(address);
        saved.setWeight(request.getWeight() == null ? 0 : request.getWeight());
        serverRepository.upsertServer(saved);
        return saved;
    }

    /**
     * 删除收藏。
     *
     * @param id 记录 ID；不存在时静默成功
     * @throws IllegalStateException 数据库写入失败
     * 副作用：删除 server 表的一行
     */
    @Override
    public synchronized void delete(String id) {
        serverRepository.deleteServer(id);
    }

    /**
     * 直接连接：写入最近记录（最多保留 10 条），再用 Steam 协议打开服务器。
     *
     * @param name    显示名，空则用规范化地址
     * @param address 服务器地址，可为 steam://connect/ 形式或省略端口
     * @return 最新一条最近连接记录
     * @throws IllegalArgumentException 地址非法
     * @throws IllegalStateException 数据库写入失败或调起 Steam 失败
     * 副作用：写入 recent_server 表并裁剪超出 10 条的旧记录；启动外部进程打开 steam://connect/&lt;address&gt;
     */
    @Override
    public synchronized RecentServer join(String name, String address) {
        String normalized = normalizeAddress(address);
        String displayName = name == null || name.isBlank() ? normalized : name.trim();
        RecentServer recent = RecentServer.builder()
                .name(displayName).address(normalized).lastConnectedAt(System.currentTimeMillis()).build();
        // 地址是主键（COLLATE NOCASE），重复连接同一地址会覆盖旧记录
        serverRepository.upsertRecent(recent);
        List<RecentServer> recents = serverRepository.findRecent(MAX_RECENT + 1);
        for (int i = MAX_RECENT; i < recents.size(); i++) {
            serverRepository.deleteRecent(recents.get(i).getAddress());
        }
        openSteamConnect(normalized);
        return recent;
    }

    /**
     * 发起 A2S_INFO 查询并统计耗时。
     *
     * @param address 服务器地址（会先规范化）
     * @return 在线时含 name/map/players/maxPlayers/pingMs；离线时 online=false 且带 error
     * @throws IllegalArgumentException 地址非法（规范化阶段抛出，不会被吞掉）
     * 副作用：UDP 网络请求（1.5 秒超时，challenge 时重发一次）；不修改任何持久化状态
     */
    @Override
    public ServerStatus status(String address) {
        String normalized = normalizeAddress(address);
        HostPort hostPort = split(normalized);
        long start = System.nanoTime();
        try {
            A2sInfo info = queryA2s(hostPort.host(), hostPort.port(), 1500);
            return ServerStatus.builder()
                    .address(normalized).online(true)
                    .name(info.name).map(info.map)
                    .players(info.players).maxPlayers(info.maxPlayers)
                    .pingMs((System.nanoTime() - start) / 1_000_000)
                    .build();
        } catch (Exception e) {
            return ServerStatus.builder()
                    .address(normalized).online(false)
                    .error(e.getMessage() == null ? "查询失败" : e.getMessage())
                    .build();
        }
    }

    // ==================== 配置导入导出 ====================

    /**
     * 导出收藏配置为 JSON 文本。
     *
     * @param ids 只导出这些收藏 id；null 或空表示导出全部收藏
     * @return 导出包 JSON；无匹配收藏时 servers 为空数组
     * 副作用：只读 server 表
     */
    @Override
    public synchronized String exportConfig(List<String> ids) {
        // 传入 id 集合时按集合过滤，保持库内既有顺序；未匹配到任何记录也返回空数组而不是报错
        Set<String> wanted = ids == null || ids.isEmpty() ? null : new HashSet<>(ids);
        List<ServerConfigEntry> entries = new ArrayList<>();
        for (SavedServer server : serverRepository.findServers()) {
            if (wanted != null && !wanted.contains(server.getId())) {
                continue;
            }
            entries.add(ServerConfigEntry.builder()
                    .name(server.getName())
                    .address(server.getAddress())
                    .build());
        }
        ServerConfigExport payload = ServerConfigExport.builder()
                .version(1)
                .exportedAt(LocalDateTime.now().format(EXPORT_TIME_FORMAT))
                .servers(entries)
                .build();
        try {
            return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(payload);
        } catch (Exception e) {
            throw new IllegalStateException("生成服务器配置失败: " + e.getMessage(), e);
        }
    }

    /**
     * 导出全部收藏配置为 JSON 文本。
     *
     * @return 导出包 JSON；无收藏时 servers 为空数组
     * 副作用：只读 server 表
     */
    @Override
    public String exportConfig() {
        return exportConfig(null);
    }

    /**
     * 解析 JSON 文本并批量导入收藏，按「规范化地址」去重。
     *
     * @param json 导出包对象 / 只含 servers 数组的对象 / 裸数组
     * @return 新增、更新、跳过、失败统计与失败原因
     * @throws IllegalArgumentException 文本为空、不是合法 JSON 或无法识别结构
     * 副作用：写 server 表；已存在的地址保留原记录 id 与 weight，只覆盖名称
     */
    @Override
    public synchronized ServerImportResult importConfigText(String json) {
        List<ServerConfigEntry> entries = parseEntries(json);
        int imported = 0;
        int updated = 0;
        int skipped = 0;
        int failed = 0;
        List<String> messages = new ArrayList<>();

        // 现库按规范化地址建索引，避免逐条查库；地址大小写不敏感
        List<SavedServer> existing = serverRepository.findServers();
        Map<String, SavedServer> byAddress = new HashMap<>();
        for (SavedServer server : existing) {
            byAddress.put(server.getAddress().toLowerCase(Locale.ROOT), server);
        }

        for (ServerConfigEntry entry : entries) {
            if (entry == null || entry.getAddress() == null || entry.getAddress().isBlank()) {
                failed++;
                messages.add("跳过 1 条记录：缺少服务器地址");
                continue;
            }
            String address;
            try {
                address = normalizeAddress(entry.getAddress());
            } catch (IllegalArgumentException e) {
                failed++;
                messages.add("地址非法「" + entry.getAddress() + "」：" + e.getMessage());
                continue;
            }
            String name = entry.getName() == null || entry.getName().isBlank()
                    ? address
                    : entry.getName().trim();
            String key = address.toLowerCase(Locale.ROOT);
            SavedServer hit = byAddress.get(key);
            if (hit == null) {
                SavedServer saved = SavedServer.builder()
                        .id(UUID.randomUUID().toString())
                        .name(name)
                        .address(address)
                        .weight(0)
                        .build();
                serverRepository.upsertServer(saved);
                byAddress.put(key, saved);
                imported++;
            } else if (!name.equals(hit.getName())) {
                hit.setName(name);
                serverRepository.upsertServer(hit);
                updated++;
            } else {
                skipped++;
            }
        }
        return ServerImportResult.builder()
                .imported(imported)
                .updated(updated)
                .skipped(skipped)
                .failed(failed)
                .messages(messages)
                .build();
    }

    /**
     * 读取本地 JSON 文件并导入收藏。
     *
     * @param path 文件绝对路径，扩展名必须是 .json
     * @return 导入统计
     * @throws IllegalArgumentException 路径为空或不是 .json
     * @throws IllegalStateException    文件不存在、不是文件或读取失败
     * 副作用：读源文件、写 server 表；不修改源文件
     */
    @Override
    public synchronized ServerImportResult importConfigFile(String path) {
        Path file = requireJsonFile(path);
        if (!Files.isRegularFile(file)) {
            throw new IllegalStateException("配置文件不存在：" + file);
        }
        String text;
        try {
            text = Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("读取配置文件失败: " + e.getMessage(), e);
        }
        return importConfigText(text);
    }

    /**
     * 把收藏写入 JSON 文件。
     *
     * @param path 目标文件绝对路径，扩展名必须是 .json
     * @param ids  只导出这些收藏 id；null 或空表示导出全部收藏
     * @return 写入的文件绝对路径
     * @throws IllegalArgumentException 路径为空或不是 .json
     * @throws IllegalStateException    目录不存在或写入失败
     * 副作用：覆盖写入目标文件（UTF-8）
     */
    @Override
    public synchronized String exportConfigFile(String path, List<String> ids) {
        Path file = requireJsonFile(path);
        Path parent = file.getParent();
        if (parent != null && !Files.isDirectory(parent)) {
            throw new IllegalStateException("目标目录不存在：" + parent);
        }
        try {
            Files.writeString(file, exportConfig(ids), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("写入配置文件失败: " + e.getMessage(), e);
        }
        return file.toAbsolutePath().toString();
    }

    private static Path requireJsonFile(String path) {
        if (path == null || path.isBlank()) {
            throw new IllegalArgumentException("文件路径不能为空");
        }
        Path file = Paths.get(path.trim());
        if (!file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(JSON_EXTENSION)) {
            throw new IllegalArgumentException("只支持 .json 配置文件");
        }
        return file;
    }

    /**
     * 从任意受支持结构解析出条目列表：
     * 导出包对象（含 servers）、只含 servers 的对象、以及裸数组。
     */
    private List<ServerConfigEntry> parseEntries(String json) {
        if (json == null || json.isBlank()) {
            throw new IllegalArgumentException("配置内容为空");
        }
        JsonNode root;
        try {
            root = objectMapper.readTree(json);
        } catch (Exception e) {
            throw new IllegalArgumentException("不是合法的 JSON 文本");
        }
        if (root == null || root.isNull()) {
            throw new IllegalArgumentException("配置内容为空");
        }
        JsonNode arrayNode = root.isArray() ? root : root.get("servers");
        if (arrayNode == null || !arrayNode.isArray()) {
            throw new IllegalArgumentException("配置格式不正确：缺少 servers 数组");
        }
        List<ServerConfigEntry> entries = new ArrayList<>();
        for (JsonNode node : arrayNode) {
            if (node == null || !node.isObject()) {
                entries.add(null);
                continue;
            }
            entries.add(ServerConfigEntry.builder()
                    .name(textOrNull(node.get("name")))
                    .address(textOrNull(node.get("address")))
                    .build());
        }
        return entries;
    }

    private static String textOrNull(JsonNode node) {
        return node == null || node.isNull() ? null : node.asText();
    }

    // ==================== 地址规范化 ====================

    /**
     * 归一化服务器地址：去协议前缀与尾斜杠，补默认端口，校验 IPv4/域名与 IPv6 字面量。
     *
     * @param rawAddress 原始地址，如 "1.2.3.4:27015"、"steam://connect/x"、"[::1]"、域名
     * @return 统一为 host:port 或 [ipv6]:port 形式
     * @throws IllegalArgumentException 为空/含空白/主机名非法/端口越界/IPv6 格式错误
     * 副作用：无（纯字符串处理）
     */
    public static String normalizeAddress(String rawAddress) {
        String address = rawAddress == null ? "" : rawAddress.trim();
        if (address.isEmpty()) {
            throw new IllegalArgumentException("服务器地址不能为空");
        }
        if (address.toLowerCase(Locale.ROOT).startsWith("steam://connect/")) {
            address = address.substring("steam://connect/".length());
        }
        while (address.endsWith("/")) {
            address = address.substring(0, address.length() - 1);
        }
        if (address.isEmpty() || address.chars().anyMatch(c -> c == ' ' || c == '\n' || c == '\r')) {
            throw new IllegalArgumentException("无效的服务器地址");
        }

        if (address.startsWith("[")) {
            int closing = address.indexOf(']');
            if (closing < 0) {
                throw new IllegalArgumentException("无效的 IPv6 服务器地址");
            }
            String host = address.substring(1, closing);
            if (!host.matches("[0-9A-Fa-f:]+")) {
                throw new IllegalArgumentException("无效的 IPv6 服务器地址");
            }
            String remainder = address.substring(closing + 1);
            int port = DEFAULT_PORT;
            if (!remainder.isEmpty()) {
                if (!remainder.startsWith(":") || remainder.substring(1).contains(":")) {
                    throw new IllegalArgumentException("无效的 IPv6 服务器地址");
                }
                port = parsePort(remainder.substring(1));
            }
            return "[" + host + "]:" + port;
        }
        if (address.contains("[") || address.contains("]")) {
            throw new IllegalArgumentException("无效的 IPv6 服务器地址");
        }

        // 冒号数量决定语义：0 个=纯主机（补默认端口），1 个=host:port，多个=未加方括号的 IPv6 字面量
        long colons = address.chars().filter(c -> c == ':').count();
        if (colons == 0) {
            return validateHost(address) + ":" + DEFAULT_PORT;
        }
        if (colons == 1) {
            int index = address.indexOf(':');
            String host = address.substring(0, index);
            validateHost(host);
            return host + ":" + parsePort(address.substring(index + 1));
        }
        // 不带方括号的 IPv6 字面量
        if (!address.matches("[0-9A-Fa-f:]+")) {
            throw new IllegalArgumentException("无效的 IPv6 服务器地址");
        }
        return "[" + address + "]:" + DEFAULT_PORT;
    }

    private static String validateHost(String host) {
        if (host.isEmpty() || host.length() > 253 || !HOST_PATTERN.matcher(host).matches()) {
            throw new IllegalArgumentException("无效的服务器地址");
        }
        return host;
    }

    private static int parsePort(String text) {
        int port;
        try {
            port = Integer.parseInt(text);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("无效的端口");
        }
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("端口超出范围");
        }
        return port;
    }

    private record HostPort(String host, int port) {
    }

    private static HostPort split(String normalized) {
        if (normalized.startsWith("[")) {
            int closing = normalized.indexOf(']');
            return new HostPort(normalized.substring(1, closing), parsePort(normalized.substring(closing + 2)));
        }
        int index = normalized.lastIndexOf(':');
        return new HostPort(normalized.substring(0, index), parsePort(normalized.substring(index + 1)));
    }

    // ==================== A2S_INFO ====================

    private record A2sInfo(String name, String map, int players, int maxPlayers) {
    }

    /** 发送 A2S_INFO 请求并解析响应；遇到 challenge（0x41）时携带挑战码重发一次 */
    private static A2sInfo queryA2s(String host, int port, int timeoutMs) throws IOException {
        InetAddress address = InetAddress.getByName(host);
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setSoTimeout(timeoutMs);
            sendInfoRequest(socket, address, port, null);
            byte[] response = receive(socket);
            int type = response[4] & 0xFF;
            if (type == 0x41 && response.length >= 9) {
                // 服务器返回 challenge，需要带上它重发
                byte[] challenge = Arrays.copyOfRange(response, 5, 9);
                sendInfoRequest(socket, address, port, challenge);
                response = receive(socket);
            }
            if (response.length < 6 || (response[4] & 0xFF) != 0x49) {
                throw new IOException("服务器未返回 A2S_INFO");
            }
            return parseInfo(response);
        }
    }

    private static void sendInfoRequest(DatagramSocket socket, InetAddress address, int port, byte[] challenge)
            throws IOException {
        byte[] payload = "\u0054Source Engine Query\u0000".getBytes(StandardCharsets.ISO_8859_1);
        int extra = challenge == null ? 0 : 4;
        ByteBuffer buffer = ByteBuffer.allocate(4 + payload.length + extra);
        buffer.put(new byte[]{(byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF});
        buffer.put(payload);
        if (challenge != null) {
            buffer.put(challenge);
        }
        socket.send(new DatagramPacket(buffer.array(), buffer.array().length, address, port));
    }

    private static byte[] receive(DatagramSocket socket) throws IOException {
        byte[] buf = new byte[4096];
        DatagramPacket packet = new DatagramPacket(buf, buf.length);
        socket.receive(packet);
        return Arrays.copyOf(packet.getData(), packet.getLength());
    }

    private static A2sInfo parseInfo(byte[] response) {
        ByteBuffer buffer = ByteBuffer.wrap(response).order(ByteOrder.LITTLE_ENDIAN);
        buffer.position(5);
        // A2S_INFO 响应布局：协议字节后依次为 name、map、folder、game 四个 C 字符串，再是 appid(short)、人数、上限
        buffer.get(); // protocol
        String name = readCString(buffer);
        String map = readCString(buffer);
        readCString(buffer); // folder
        readCString(buffer); // game
        buffer.getShort(); // app id
        int players = buffer.get() & 0xFF;
        int maxPlayers = buffer.get() & 0xFF;
        return new A2sInfo(name, map, players, maxPlayers);
    }

    /**
     * 读取 A2S 响应中的 C 字符串（以 0 结尾）。
     *
     * <p>Source 引擎服务器名普遍是 UTF-8，但也有老服/魔改服用 GBK 或纯单字节 ASCII。
     * 这里先收集原始字节，再按 UTF-8 严格解码；不是合法 UTF-8 时依次尝试 GBK、ISO-8859-1，
     * 避免逐字节转 char 把中文字符拆成乱码。
     */
    private static String readCString(ByteBuffer buffer) {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        while (buffer.hasRemaining()) {
            byte b = buffer.get();
            if (b == 0) {
                break;
            }
            out.write(b);
        }
        byte[] bytes = out.toByteArray();
        if (bytes.length == 0) {
            return "";
        }
        return decodeServerText(bytes);
    }

    /** 按 UTF-8 → GBK → ISO-8859-1 的顺序解码服务器文本，取第一个完全合法的结果 */
    private static String decodeServerText(byte[] bytes) {
        String[] charsets = {"UTF-8", "GBK", "ISO-8859-1"};
        for (String charset : charsets) {
            try {
                java.nio.charset.CharsetDecoder decoder = java.nio.charset.Charset.forName(charset)
                        .newDecoder()
                        .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                        .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT);
                return decoder.decode(java.nio.ByteBuffer.wrap(bytes)).toString();
            } catch (java.nio.charset.CharacterCodingException ignored) {
                // 该编码无法完整表示这段字节，换下一个
            }
        }
        // 三步都失败时按 ISO-8859-1 逐字节兜底，保证至少能显示内容
        return new String(bytes, StandardCharsets.ISO_8859_1);
    }

    // ==================== 外部调起 ====================

    private static void openSteamConnect(String address) {
        String url = "steam://connect/" + address;
        try {
            String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
            ProcessBuilder builder;
            if (os.contains("win")) {
                builder = new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", url);
            } else if (os.contains("mac")) {
                builder = new ProcessBuilder("open", url);
            } else {
                builder = new ProcessBuilder("xdg-open", url);
            }
            builder.start();
        } catch (IOException e) {
            throw new IllegalStateException("调起 Steam 失败: " + e.getMessage(), e);
        }
    }
}
