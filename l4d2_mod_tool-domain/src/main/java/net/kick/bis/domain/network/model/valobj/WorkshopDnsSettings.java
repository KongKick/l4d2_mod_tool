package net.kick.bis.domain.network.model.valobj;

/*
 * 文件职责：工坊 DNS 的有效配置视图，把 app_config 中的字符串配置收敛成“模式 + 服务器地址”。
 * 所属层：领域值对象（domain.network.model.valobj）。
 * 关键依赖：WorkshopDnsModeEnum、Config。
 * 数据流：ToolConfigStore.get() → Config → 本值对象 → infrastructure 的工坊 HTTP 客户端选择解析器。
 */

import net.kick.bis.domain.cfgStore.model.valobj.Config;
import net.kick.bis.types.enums.WorkshopDnsModeEnum;
import org.apache.commons.lang3.StringUtils;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;

/**
 * 工坊 DNS 配置。
 *
 * <p>只描述“用哪个 DNS 服务器解析工坊 API 域名”，不包含系统 DNS 修改、连接池等基础设施状态。
 * 自定义地址只接受单个 IPv4 / IPv6 字面量，不接受域名、端口、协议前缀或多个地址。
 *
 * @param mode          解析模式，null 按系统 DNS 处理
 * @param customAddress 自定义 DNS 地址，仅 CUSTOM 模式使用
 */
public record WorkshopDnsSettings(WorkshopDnsModeEnum mode, String customAddress) {

    /** 归一化：空模式回退系统 DNS，地址去首尾空白 */
    public WorkshopDnsSettings {
        mode = mode == null ? WorkshopDnsModeEnum.SYSTEM : mode;
        customAddress = customAddress == null ? "" : customAddress.trim();
    }

    /**
     * 从持久化配置构造；模式或自定义地址非法时回退系统 DNS，保证工坊请求仍可用。
     *
     * @param config 应用配置，null 返回系统 DNS
     * @return 有效配置，永不为 null
     */
    public static WorkshopDnsSettings from(Config config) {
        if (config == null) {
            return new WorkshopDnsSettings(WorkshopDnsModeEnum.SYSTEM, "");
        }
        WorkshopDnsModeEnum mode;
        try {
            mode = WorkshopDnsModeEnum.fromValue(config.getWorkshopDnsMode());
        } catch (IllegalArgumentException e) {
            mode = WorkshopDnsModeEnum.SYSTEM;
        }
        String customAddress = config.getWorkshopDnsCustomAddress() == null
                ? ""
                : config.getWorkshopDnsCustomAddress().trim();
        if (mode == WorkshopDnsModeEnum.CUSTOM && !isValidAddress(customAddress)) {
            mode = WorkshopDnsModeEnum.SYSTEM;
        }
        return new WorkshopDnsSettings(mode, customAddress);
    }

    /**
     * 当前实际使用的 DNS 服务器。
     *
     * @return 空串表示使用系统 resolver；否则为 IPv4 / IPv6 字面量
     */
    public String resolveServer() {
        if (mode == WorkshopDnsModeEnum.CUSTOM) {
            return customAddress;
        }
        return mode.fixedServer();
    }

    /**
     * 校验自定义 DNS 地址：必须是单个 IPv4 / IPv6 字面量，不能是域名、端口或带作用域的地址。
     *
     * @param value 待校验文本
     * @return true 表示可作为 DNS 服务器地址
     */
    public static boolean isValidAddress(String value) {
        if (StringUtils.isBlank(value)) {
            return false;
        }
        String text = value.trim();
        if (text.contains("%") || text.contains("/") || text.contains(",")
                || text.contains(" ") || text.contains("[") || text.contains("]")) {
            return false;
        }
        try {
            InetAddress address;
            if (text.contains(":")) {
                // 含冒号时 Java 按 IPv6 字面量解析，不会触发 DNS 查询
                address = InetAddress.getByName(text);
                if (!(address instanceof Inet6Address)) {
                    return false;
                }
            } else {
                String[] parts = text.split("\\.", -1);
                if (parts.length != 4) {
                    return false;
                }
                for (String part : parts) {
                    if (part.isEmpty() || part.length() > 3 || !part.chars().allMatch(Character::isDigit)) {
                        return false;
                    }
                    int octet = Integer.parseInt(part);
                    if (octet > 255) {
                        return false;
                    }
                }
                address = InetAddress.getByName(text);
                if (!(address instanceof Inet4Address)) {
                    return false;
                }
            }
            // 0.0.0.0 / :: 与组播地址不能作为单播 DNS 服务器
            return !address.isAnyLocalAddress() && !address.isMulticastAddress();
        } catch (Exception e) {
            return false;
        }
    }
}
