package net.kick.bis.infrastructure.gateway;

/*
 * 文件职责：使用用户选择的 DNS 服务器查询工坊 API 域名的 A 记录。
 * 所属层：基础设施层（infrastructure.gateway）—— 外部网络网关的底层解析器。
 * 关键依赖：JDK DatagramSocket / Socket / InetAddress，不依赖系统 resolver，也不修改系统 DNS。
 * 数据流：域名 + DNS 服务器地址 → UDP DNS 查询（截断时改 TCP）→ A 记录 / CNAME 递归 → InetAddress[]。
 */

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 极简 DNS A 记录解析器。
 *
 * <p>只做工坊场景需要的单域名 A 查询：UDP 优先，响应截断时走 TCP；返回的 CNAME 最多递归 8 跳。
 * 不处理 DNSSEC、EDNS 协商、AAAA 与 SRV 等记录，避免为一个小功能引入完整 DNS 库。
 *
 * <p>生命周期：无状态工具类，所有方法静态。
 * 线程安全：每次查询使用独立的 DatagramSocket / Socket，可并发调用。
 */
final class WorkshopDnsLookup {

    private static final int DNS_PORT = 53;
    private static final int DNS_TIMEOUT_MS = 5_000;
    private static final int MAX_CNAME_HOPS = 8;
    private static final int TYPE_A = 1;
    private static final int TYPE_CNAME = 5;
    private static final int CLASS_IN = 1;
    private static final int MAX_UDP_RESPONSE = 4096;

    private WorkshopDnsLookup() {
    }

    /**
     * 通过指定 DNS 服务器解析域名的 A 记录。
     *
     * @param hostname 目标域名，不能为空
     * @param server   DNS 服务器 IPv4 / IPv6 字面量
     * @return 解析出的地址，至少一个
     * @throws UnknownHostException 域名不存在、DNS 无响应或没有 A 记录
     */
    static InetAddress[] resolveA(String hostname, String server) throws UnknownHostException {
        String host = normalizeHost(hostname);
        InetAddress dnsServer;
        try {
            dnsServer = InetAddress.getByName(server);
        } catch (Exception e) {
            throw new UnknownHostException("工坊 DNS 服务器地址无效: " + server);
        }
        return query(host, dnsServer, 0);
    }

    /** 单次查询；CNAME 递归时 depth 递增，防止环路 */
    private static InetAddress[] query(String host, InetAddress dnsServer, int depth)
            throws UnknownHostException {
        if (depth > MAX_CNAME_HOPS) {
            throw new UnknownHostException("工坊 DNS CNAME 层级过深: " + host);
        }
        int id = ThreadLocalRandom.current().nextInt(0, 0x10000);
        byte[] query = buildQuery(host, id);

        byte[] response;
        try {
            response = queryUdp(query, dnsServer);
            if (isTruncated(response)) {
                response = queryTcp(query, dnsServer);
            }
        } catch (SocketTimeoutException e) {
            throw new UnknownHostException("工坊 DNS 查询超时: " + host);
        } catch (UnknownHostException e) {
            throw e;
        } catch (IOException e) {
            throw new UnknownHostException("工坊 DNS 查询失败: " + host);
        }

        ParseResult parsed = parse(response, id);
        if (!parsed.addresses().isEmpty()) {
            Set<String> seen = new LinkedHashSet<>();
            List<InetAddress> unique = new ArrayList<>();
            for (InetAddress address : parsed.addresses()) {
                if (seen.add(address.getHostAddress())) {
                    unique.add(address);
                }
            }
            return unique.toArray(new InetAddress[0]);
        }
        if (parsed.cname() != null && !parsed.cname().isBlank()) {
            return query(parsed.cname(), dnsServer, depth + 1);
        }
        throw new UnknownHostException("工坊 DNS 未返回 A 记录: " + host);
    }

    private static byte[] queryUdp(byte[] query, InetAddress dnsServer) throws IOException {
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setSoTimeout(DNS_TIMEOUT_MS);
            socket.send(new DatagramPacket(query, query.length, dnsServer, DNS_PORT));
            DatagramPacket packet = new DatagramPacket(new byte[MAX_UDP_RESPONSE], MAX_UDP_RESPONSE);
            socket.receive(packet);
            byte[] response = new byte[packet.getLength()];
            System.arraycopy(packet.getData(), packet.getOffset(), response, 0, packet.getLength());
            return response;
        }
    }

    private static byte[] queryTcp(byte[] query, InetAddress dnsServer) throws IOException {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(dnsServer, DNS_PORT), DNS_TIMEOUT_MS);
            socket.setSoTimeout(DNS_TIMEOUT_MS);
            DataOutputStream output = new DataOutputStream(socket.getOutputStream());
            output.writeShort(query.length);
            output.write(query);
            output.flush();

            DataInputStream input = new DataInputStream(socket.getInputStream());
            int length = input.readUnsignedShort();
            if (length <= 0) {
                throw new IOException("DNS TCP 响应为空");
            }
            byte[] response = new byte[length];
            input.readFully(response);
            return response;
        }
    }

    private static byte[] buildQuery(String host, int id) throws UnknownHostException {
        ByteArrayOutputStream output = new ByteArrayOutputStream(64);
        writeU16(output, id);
        writeU16(output, 0x0100); // RD：递归查询
        writeU16(output, 1);
        writeU16(output, 0);
        writeU16(output, 0);
        writeU16(output, 0);

        for (String label : host.split("\\.")) {
            byte[] bytes = label.getBytes(StandardCharsets.US_ASCII);
            if (bytes.length == 0 || bytes.length > 63) {
                throw new UnknownHostException("工坊域名格式非法: " + host);
            }
            output.write(bytes.length);
            output.write(bytes, 0, bytes.length);
        }
        output.write(0);
        writeU16(output, TYPE_A);
        writeU16(output, CLASS_IN);
        return output.toByteArray();
    }

    private static ParseResult parse(byte[] data, int expectedId) throws UnknownHostException {
        if (data.length < 12) {
            throw new UnknownHostException("工坊 DNS 响应过短");
        }
        int id = readU16(data, 0);
        if (id != expectedId) {
            throw new UnknownHostException("工坊 DNS 响应 ID 不匹配");
        }
        int flags = readU16(data, 2);
        if ((flags & 0x8000) == 0) {
            throw new UnknownHostException("工坊 DNS 响应不是应答包");
        }
        int rcode = flags & 0x000F;
        if (rcode == 3) {
            throw new UnknownHostException("工坊域名不存在");
        }
        if (rcode != 0) {
            throw new UnknownHostException("工坊 DNS 查询失败，错误码 " + rcode);
        }

        int questions = readU16(data, 4);
        int answers = readU16(data, 6);
        int authorities = readU16(data, 8);
        int additionals = readU16(data, 10);
        int offset = 12;
        for (int i = 0; i < questions; i++) {
            offset = readName(data, offset).nextOffset() + 4;
            if (offset > data.length) {
                throw new UnknownHostException("工坊 DNS 问题段损坏");
            }
        }

        List<InetAddress> addresses = new ArrayList<>();
        String cname = null;
        int records = answers + authorities + additionals;
        for (int i = 0; i < records; i++) {
            NameResult name = readName(data, offset);
            offset = name.nextOffset();
            if (offset + 10 > data.length) {
                break;
            }
            int type = readU16(data, offset);
            int clazz = readU16(data, offset + 2);
            int rdLength = readU16(data, offset + 8);
            offset += 10;
            if (offset + rdLength > data.length) {
                break;
            }
            if (clazz == CLASS_IN) {
                if (type == TYPE_A && rdLength == 4) {
                    byte[] raw = new byte[4];
                    System.arraycopy(data, offset, raw, 0, 4);
                    addresses.add(InetAddress.getByAddress(raw));
                } else if (type == TYPE_CNAME && cname == null) {
                    cname = readName(data, offset).name();
                }
            }
            offset += rdLength;
        }
        return new ParseResult(addresses, cname);
    }

    private static boolean isTruncated(byte[] data) {
        return data.length >= 4 && (readU16(data, 2) & 0x0200) != 0;
    }

    private static String normalizeHost(String hostname) throws UnknownHostException {
        if (hostname == null || hostname.isBlank()) {
            throw new UnknownHostException("工坊域名为空");
        }
        String host = hostname.trim().toLowerCase(Locale.ROOT);
        if (host.endsWith(".")) {
            host = host.substring(0, host.length() - 1);
        }
        try {
            return java.net.IDN.toASCII(host);
        } catch (IllegalArgumentException e) {
            throw new UnknownHostException("工坊域名格式非法: " + hostname);
        }
    }

    /** 读取可能带压缩指针的域名，返回域名与消费后的偏移 */
    private static NameResult readName(byte[] data, int start) throws UnknownHostException {
        StringBuilder name = new StringBuilder();
        int cursor = start;
        int nextOffset = -1;
        int jumps = 0;
        while (true) {
            if (cursor < 0 || cursor >= data.length) {
                throw new UnknownHostException("工坊 DNS 域名段越界");
            }
            int length = data[cursor] & 0xFF;
            if (length == 0) {
                cursor++;
                if (nextOffset < 0) {
                    nextOffset = cursor;
                }
                break;
            }
            if ((length & 0xC0) == 0xC0) {
                if (cursor + 1 >= data.length) {
                    throw new UnknownHostException("工坊 DNS 压缩指针损坏");
                }
                int pointer = ((length & 0x3F) << 8) | (data[cursor + 1] & 0xFF);
                if (nextOffset < 0) {
                    nextOffset = cursor + 2;
                }
                if (++jumps > 16) {
                    throw new UnknownHostException("工坊 DNS 压缩指针循环");
                }
                cursor = pointer;
                continue;
            }
            if ((length & 0xC0) != 0) {
                throw new UnknownHostException("工坊 DNS 标签长度非法");
            }
            cursor++;
            if (cursor + length > data.length) {
                throw new UnknownHostException("工坊 DNS 标签越界");
            }
            if (!name.isEmpty()) {
                name.append('.');
            }
            name.append(new String(data, cursor, length, StandardCharsets.US_ASCII));
            cursor += length;
        }
        return new NameResult(name.toString(), nextOffset);
    }

    private static int readU16(byte[] data, int offset) {
        return ((data[offset] & 0xFF) << 8) | (data[offset + 1] & 0xFF);
    }

    private static void writeU16(ByteArrayOutputStream output, int value) {
        output.write((value >>> 8) & 0xFF);
        output.write(value & 0xFF);
    }

    private record NameResult(String name, int nextOffset) {
    }

    private record ParseResult(List<InetAddress> addresses, String cname) {
    }
}
