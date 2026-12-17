package net.kick.bis.domain.vpk.service.support;

/*
 * 文件职责：解析 Valve KeyValues 文本（addoninfo.txt、地图 mission 文件）。
 * 所属领域：mod（Mod 管理）。
 * 关键依赖：仅 JDK（nanohttpd 无关），无 Spring 依赖。
 * 被谁调用：VpkParser.readAddonInfo / detectMapTags。
 * 数据来源/去向：内存中的 byte[]（来自 VPK 内部文件），解析结果为只读 Node 树，不写文件。
 * 结构说明：每次 parse 新建一个一次性解析器实例；Node 树构建后不可变。
 */

import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Valve KeyValues 文本解析器（.txt 配置格式）
 *
 * 用于解析 VPK 内置的 addoninfo.txt 和地图 mission 文件，格式示例：
 * <pre>
 * "mission"
 * {
 *     "Title" "Dead Center"
 *     "modes" { "coop" { ... } }
 * }
 * </pre>
 *
 * 键名统一小写存储，查询不区分大小写；重复键保留第一个
 *
 * <p>职责边界：只做文本→树的语法解析，不解释字段业务含义，也不做编码之外的容错修复。
 * <p>生命周期：静态工具入口 + 每次解析 new 一次内部实例，非 Spring Bean。
 * <p>线程安全：实例含 pos 游标，不可复用/共享；但每次 parse 独立实例，故 parse 本身可并发。
 * <p>可变状态：内部实例的 pos 在解析过程中前移；结果 Node 树不可变。
 */
public final class KeyValuesParser {

    /** 节点：value 非空表示叶子值，children 非空表示块 */
    public static final class Node {
        private final String value;
        private final Map<String, Node> children;

        private Node(String value, Map<String, Node> children) {
            this.value = value;
            this.children = children;
        }

        /** @return 叶子节点的值；块节点返回 null */
        public String value() {
            return value;
        }

        /**
         * 取直接子节点，键名不区分大小写。
         *
         * @param key 子节点键名
         * @return 子节点；不存在或当前节点为叶子时返回 null
         */
        public Node child(String key) {
            return children == null ? null : children.get(key.toLowerCase(Locale.ROOT));
        }

        /** @return 所有子节点；叶子节点返回空集合 */
        public Collection<Node> children() {
            return children == null ? java.util.List.of() : children.values();
        }

        /**
         * 直接子节点键值对（键名已小写，保持文件中的出现顺序）。
         *
         * <p>用于需要区分键名的结构，如 mission 的 modes 块（coop / versus / survival 各自带章节列表）。
         *
         * @return 只读键值对视图；叶子节点返回空 Map
         */
        public Map<String, Node> entries() {
            return children == null ? Map.of() : java.util.Collections.unmodifiableMap(children);
        }

        /**
         * 深度优先查找第一个匹配的键值（用于 addoninfo 这类结构不固定的文件）。
         *
         * @param key 键名（不区分大小写）
         * @return 第一个匹配到的叶子值；未找到返回 null
         */
        public String findValue(String key) {
            String lowerKey = key.toLowerCase(Locale.ROOT);
            if (children != null) {
                Node direct = children.get(lowerKey);
                if (direct != null && direct.value != null) {
                    return direct.value;
                }
                for (Node child : children.values()) {
                    String found = child.findValue(key);
                    if (found != null) {
                        return found;
                    }
                }
            }
            return null;
        }
    }

    private final String text;
    private int pos;

    private KeyValuesParser(String text) {
        this.text = text;
    }

    /**
     * 解析 KeyValues 文本：默认 UTF-8，出现替换字符时回退 GBK，并去除 BOM。
     *
     * @param data 文本字节（来自 VPK 内部文件）
     * @return 解析后的根节点（value 为 null，children 为顶层键）
     * 副作用：无；输入非法时按容错策略尽量解析，不抛异常。
     */
    public static Node parse(byte[] data) {
        // 老 Mod 的 addoninfo / mission 常是 GBK 编码：UTF-8 解出替换字符时回退 GBK
        String content = decode(data);
        if (!content.isEmpty() && content.charAt(0) == '\uFEFF') {
            content = content.substring(1); // 去 BOM
        }
        KeyValuesParser parser = new KeyValuesParser(content);
        Map<String, Node> root = new LinkedHashMap<>();
        parser.parseBlock(root);
        return new Node(null, root);
    }

    private static String decode(byte[] data) {
        String utf8 = new String(data, StandardCharsets.UTF_8);
        if (utf8.indexOf('\uFFFD') < 0) {
            return utf8;
        }
        try {
            return new String(data, java.nio.charset.Charset.forName("GBK"));
        } catch (Exception e) {
            return utf8;
        }
    }

    private void parseBlock(Map<String, Node> target) {
        while (true) {
            String key = nextToken();
            if (key == null || "}".equals(key)) {
                return;
            }
            if ("{".equals(key)) {
                continue; // 多余的左括号，跳过
            }
            String next = nextToken();
            if (next == null || "}".equals(next)) {
                // TODO(重构): 缺值/缺右括号等残缺结构在此静默 return，解析错误被完全吞掉，
                // 上层只能拿到“字段为空”的结果；建议返回诊断信息或区分“空文件/格式错误”。
                return;
            }
            String normalizedKey = key.toLowerCase(Locale.ROOT);
            if ("{".equals(next)) {
                Map<String, Node> children = new LinkedHashMap<>();
                parseBlock(children);
                target.putIfAbsent(normalizedKey, new Node(null, children));
            } else {
                target.putIfAbsent(normalizedKey, new Node(next, null));
            }
        }
    }

    /** 读下一个 token；返回 null 表示文件结束，"{"/"}" 原样返回 */
    private String nextToken() {
        skipBlankAndComments();
        if (pos >= text.length()) {
            return null;
        }
        char c = text.charAt(pos);
        if (c == '{' || c == '}') {
            pos++;
            return String.valueOf(c);
        }
        if (c == '"') {
            return readQuoted();
        }
        int start = pos;
        while (pos < text.length()) {
            char ch = text.charAt(pos);
            if (Character.isWhitespace(ch) || ch == '{' || ch == '}' || ch == '"') {
                break;
            }
            pos++;
        }
        return text.substring(start, pos);
    }

    private String readQuoted() {
        pos++; // 跳过起始引号
        StringBuilder sb = new StringBuilder();
        while (pos < text.length()) {
            char c = text.charAt(pos);
            if (c == '\\' && pos + 1 < text.length()) {
                char next = text.charAt(pos + 1);
                // 只把 \" 和 \\ 当作转义；材质路径里的 \ 是路径分隔符（如 models\weapon\x），必须保留
                if (next == '"' || next == '\\') {
                    sb.append(next);
                    pos += 2;
                    continue;
                }
                sb.append(c);
                sb.append(next);
                pos += 2;
                continue;
            }
            if (c == '"') {
                pos++;
                return sb.toString();
            }
            // 引号未在该行闭合（部分老 Mod 的 addoninfo 常见）：按行内值处理，避免吞掉下一行
            if (c == '\n' || c == '\r') {
                return sb.toString().trim();
            }
            sb.append(c);
            pos++;
        }
        return sb.toString(); // 文件末尾仍未闭合
    }

    private void skipBlankAndComments() {
        while (pos < text.length()) {
            char c = text.charAt(pos);
            if (Character.isWhitespace(c)) {
                pos++;
            } else if (c == '/' && pos + 1 < text.length() && text.charAt(pos + 1) == '/') {
                while (pos < text.length() && text.charAt(pos) != '\n') {
                    pos++;
                }
            } else {
                break;
            }
        }
    }
}
