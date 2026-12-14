package net.kick.bis.types.common;

/*
 * 层次：通用类型层（l4d2_mod_tool-types）。
 * 职责：集中定义纯字符串拼接用的分隔符与空串常量，避免各模块硬编码。
 * 使用方：FileTypeConstants（扩展名拼接）、VpkService / VpkParser（路径切分）、
 *        DownloadService（临时文件后缀）与 agent 装配代码（拼链路名、切分请求头）。
 * 说明：带业务含义的目录名、CDN 域名等常量留在 Constants。
 */

/**
 * 通用字符串分隔符常量。
 */
public final class StrConstants {

    /** 工具类禁止实例化 */
    private StrConstants() {
    }

    /** 英文逗号 ","，用于拼接/切分列表串 */
    public final static String COMMA = ",";

    /** 制表符 "\t" */
    public final static String TAB = "\t";

    /** Windows 换行符 "\r\n" */
    public final static String LINE = "\r\n";

    /** 空 JSON 对象串 "{}" */
    public final static String EMPTY_JSON = "{}";

    /** 空 JSON 数组串 "[]" */
    public final static String EMPTY_ARRAY = "[]";

    /** 连字符 "-" */
    public final static String HYPHEN = "-";

    /** 井号 "#" */
    public final static String POUND = "#";

    /** 字符串 "null"（注意是字面量，不是 null 引用） */
    public final static String NULL = "null";

    /** 英文分号 ";" */
    public final static String SEMICOLON = ";";

    /** 英文冒号 ":"，用于切分 host:port 或 HTTP 头 */
    public final static String COLON = ":";

    /** 空串 "" */
    public final static String EMPTY = "";

    /** 单个空格 " " */
    public final static String SPACE = " ";

    /** 反斜杠 "\"（Windows 路径与 zip 条目中的目录分隔符） */
    public final static String BACKSLASH = "\\";

    /** 换行符 "\n"（Unix 风格），用于拼接多行文本 */
    public final static String NEWLINE = "\n";

    /** 下划线 "_"，用于拼接复合名称（如链路名、工厂名） */
    public final static String UNDER_LINE = "_";

    /** 正斜杠 "/" */
    public final static String SLASH = "/";

    /** 英文句点 "."，用于拼接文件扩展名 */
    public final static String DOT = ".";
}
