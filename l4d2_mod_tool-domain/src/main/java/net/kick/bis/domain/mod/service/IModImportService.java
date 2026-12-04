package net.kick.bis.domain.mod.service;

import net.kick.bis.domain.mod.model.valobj.ModImportResult;

import java.util.List;

public interface IModImportService {

    /**
     * 逐个导入给定路径的 .vpk/.zip，逐项返回结果，单项失败不影响其余。
     *
     * @param addonDir 目标 addons 目录（必须已存在）
     * @param sourcePaths 源文件绝对路径列表
     * @return 与入参一一对应的导入结果（imported / skipped / failed）
     * @throws IllegalArgumentException addons 目录不存在（方法签名保留 IOException 以兼容早期实现；
     *                                  当前逐项异常均被捕获并转为 failed 结果）
     * 副作用：在 addons 目录中创建文件；不删除、不移动源文件。
     */
    List<ModImportResult> importPaths(String addonDir, List<String> sourcePaths);
}
