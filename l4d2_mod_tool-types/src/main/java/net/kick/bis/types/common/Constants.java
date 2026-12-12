package net.kick.bis.types.common;

/*
 * 层次：通用类型层（l4d2_mod_tool-types）。
 * 职责：集中定义字符串常量（分隔符、空串、JSON 空结构等），避免各模块硬编码。
 * 使用方：domain 的 agent 装配代码（如 DefaultSkillCreateFactory 拼链路名、StreamableHTTPToolMcpCreateService 切分请求头）
 *        与 trigger 层 AgentServiceController（拼接多行回复）。仅 NEWLINE / UNDER_LINE / COLON 等少数常量被真正引用。
 */

/**
 * 通用字符常量定义，供各模块拼接、切分字符串时复用，避免硬编码。
 */
public final class Constants {

    /** 工具类禁止实例化 */
    private Constants() {
    }

    /** 英文逗号 ","，用于拼接/切分列表串 */
    public final static String COMMA = ",";

    /** 下划线 "_"，用于拼接复合名称（如链路名、工厂名） */
    public final static String UNDER_LINE = "_";

    /** 换行符 "\n"（Unix 风格），用于拼接多行文本 */
    public final static String NEWLINE = "\n";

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

    /** L4D2 游戏根目录下的游戏资源文件夹名 */
    public final static String LEFT4DEAD2_DIR = "left4dead2";

    /** L4D2 游戏资源文件夹下的 Mod 根目录名 */
    public final static String ADDONS_DIR = "addons";

    /** L4D2 游戏根目录下的游戏主程序文件名 */
    public final static String L4D2_EXECUTABLE = "left4dead2.exe";

    /** Windows 可执行文件扩展名 */
    public final static String EXE_SUFFIX = ".exe";

    /** 正斜杠 "/" */
    public final static String SLASH ="/";

    /** 反斜杠 "\"（Windows 路径与 zip 条目中的目录分隔符） */
    public final static String BACKSLASH = "\\";

    /** 单个空格 " " */
    public final static String SPACE = " ";

    /** 空串 "" */
    public final static String EMPTY = "";

    /** 字符串 "null"（注意是字面量，不是 null 引用） */
    public final static String NULL = "null";

    /** 英文分号 ";" */
    public final static String SEMICOLON = ";";

    /** 英文冒号 ":"，用于切分 host:port 或 HTTP 头 */
    public final static String COLON = ":";

    public final static String DOT = ".";

    /** Steam 创意工坊文件 CDN 域名 */
    public final static String STEAM_CDN_HOST = "cdn.steamusercontent.com";

    /** Steam 创意工坊图片 CDN 域名 */
    public final static String STEAM_IMAGE_HOST = "images.steamusercontent.com";

    /** ZHR 工坊图片加速器默认节点；该节点要求带 ZHR 页面 Referer */
    public final static String ZHR_IMAGE_ACCELERATOR_HOST = "accelerator.zhrradiantcos.top";

    /** ZHR 工坊图片加速器联通线路节点 */
    public final static String ZHR_IMAGE_ACCELERATOR_LA_HOST = "la-accelerator.zhrradiantcos.top";

    /** 界面仓库的 GitHub 最新 Release 接口；REST API 路径必须带 /repos/ 前缀 */
    public final static String RELEASE_API_URL = "https://api.github.com/repos/KongKick/l4d2-mod-tool-ui/releases/latest";

    /** 界面仓库 Releases 页面，接口失败时作为兜底跳转地址 */
    public final static String RELEASES_URL = "https://github.com/KongKick/l4d2-mod-tool-ui/releases";

}
