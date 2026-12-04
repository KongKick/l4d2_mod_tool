package net.kick.bis.domain.minidump.service;

import net.kick.bis.domain.minidump.model.valobj.MinidumpResult;

import java.io.IOException;

/**
 * Windows Minidump（.mdmp / .dmp）解析领域服务。
 *
 * <p>解析头部、stream 目录、系统信息、异常、线程、模块与内存范围；单个 stream 解析失败只记录 warning。
 */
public interface IMinidumpService {

    /**
     * 只读映射转储文件，校验 MDMP 签名后按目录解析各 stream。
     *
     * @param rawPath 转储文件路径，仅接受 .mdmp / .dmp
     * @return 解析结果（valid=true；无法解析的 stream 表现在 warnings 中）
     * @throws IllegalArgumentException 路径为空、扩展名不符、文件不存在、过小/超过 2GB、签名不匹配
     * @throws IOException 打开或映射文件失败
     * 副作用：只读映射文件（READ_ONLY），不写入磁盘；堆外内存会在 GC 或显式清理前占用文件大小
     */
    MinidumpResult parse(String rawPath) throws IOException;
}
