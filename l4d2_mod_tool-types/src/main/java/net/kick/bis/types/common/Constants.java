package net.kick.bis.types.common;

/*
 * 层次：通用类型层（l4d2_mod_tool-types）。
 * 职责：集中定义业务域名、目录名与游戏路径等常量，避免各模块硬编码。
 * 使用方：GamePathSupport（目录名与可执行文件）、工坊与更新模块（CDN 域名、Release 地址）。
 * 说明：纯字符串拼接用的分隔符已迁到 StrConstants，本类只保留业务含义明确的常量。
 */

/**
 * 通用字符常量定义，供各模块拼接、切分字符串时复用，避免硬编码。
 */
public final class Constants {

    /** 工具类禁止实例化 */
    private Constants() {
    }

    /** L4D2 游戏根目录下的游戏资源文件夹名 */
    public final static String LEFT4DEAD2_DIR = "left4dead2";

    /** L4D2 游戏资源文件夹下的 Mod 根目录名 */
    public final static String ADDONS_DIR = "addons";

    /** L4D2 游戏根目录下的游戏主程序文件名 */
    public final static String L4D2_EXECUTABLE = "left4dead2.exe";

    /** Windows 可执行文件扩展名 */
    public final static String EXE_SUFFIX = ".exe";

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

    /** 国内 GitCode 镜像仓库的最新 Release 接口；国内更新优先走这里 */
    public final static String GITCODE_RELEASE_API_URL =
            "https://api.gitcode.com/api/v5/repos/kjh233/l4d2_mod_tool/releases/latest";

    /** GitCode 镜像仓库 Releases 页面；GitCode 的单个发行版地址是 /releases/{tag} */
    public final static String GITCODE_RELEASES_URL =
            "https://gitcode.com/kjh233/l4d2_mod_tool/releases";

}
