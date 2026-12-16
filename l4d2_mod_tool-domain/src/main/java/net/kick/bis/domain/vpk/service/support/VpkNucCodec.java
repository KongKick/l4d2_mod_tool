package net.kick.bis.domain.vpk.service.support;

/*
 * 文件职责：L4D2 VScript 编译脚本（.nuc）的 ICE 解密 / 加密与明文判定。
 * 所属领域：vpk。
 * 关键依赖：仅 JDK Charset，无第三方库，兼容 GraalVM native。
 * 数据流：原 VPK 读出的 .nuc 密文 → decrypt → .nut 明文 → 编辑器；保存时 encode → encrypt → 写工作区。
 * 边界：只处理 Thin-ICE（8 轮、8 字节块、8 字节密钥）；算法取自 Matthew Kwan 的公共领域 ICE 实现。
 */

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/**
 * .nuc 编解码工具（Thin-ICE）。
 *
 * <p>L4D2 的 .nuc 不是独立的字节码格式，而是把 .nut 源码按 8 字节分组用 ICE 加密后的结果，
 * 密钥是 Valve 公开的固定值（SDhfi878）。加密时只处理完整的 8 字节块，末尾不足 8 字节的
 * 明文原样追加，因此密文与明文长度始终相等，解密、编辑、重新加密可以无损往返。
 *
 * <p>生命周期：静态工具类，禁止实例化；替代表与轮密钥在类加载时一次性算好，只读共享。
 * 线程安全：无可变静态状态，可并发调用。
 */
public final class VpkNucCodec {

    /** VScript 加密脚本扩展名 */
    public static final String NUC_EXTENSION = "nuc";
    /** 解密后源码扩展名 */
    public static final String NUT_EXTENSION = "nut";

    private static final byte[] KEY = "SDhfi878".getBytes(StandardCharsets.US_ASCII);
    private static final int BLOCK_SIZE = 8;
    /** Thin-ICE 固定 8 轮 */
    private static final int ROUNDS = 8;
    /** 判断密文/明文时最多取开头 4KB，足够避开偶然的文本假象 */
    private static final int PROBE_BYTES = 4096;
    private static final Charset GB18030 = Charset.forName("GB18030");

    /** GF(2^8) 乘法的模多项式与仿射常数，下标 = 行 * 4 + 列 */
    private static final int[] S_MOD = {
            333, 313, 505, 369,
            379, 375, 319, 391,
            361, 445, 451, 397,
            397, 425, 395, 505
    };
    private static final int[] S_XOR = {
            0x83, 0x85, 0x9b, 0xcd,
            0xcc, 0xa7, 0xad, 0x41,
            0x4b, 0x2e, 0xd4, 0x33,
            0xea, 0xcb, 0x2e, 0x04
    };
    private static final int[] P_BOX = {
            0x00000001, 0x00000080, 0x00000400, 0x00002000,
            0x00080000, 0x00200000, 0x01000000, 0x40000000,
            0x00000008, 0x00000020, 0x00000100, 0x00004000,
            0x00010000, 0x00800000, 0x04000000, 0x20000000,
            0x00000004, 0x00000010, 0x00000200, 0x00008000,
            0x00020000, 0x00400000, 0x08000000, 0x10000000,
            0x00000002, 0x00000040, 0x00000800, 0x00001000,
            0x00040000, 0x00100000, 0x02000000, 0x80000000
    };
    /** 每轮从 4 个 16 位密钥字里取位的起始偏移 */
    private static final int[] KEY_ROT = {0, 1, 2, 3, 2, 1, 3, 0};

    /** 4 张 1024 项替代表，初始化一次后只读 */
    private static final int[][] SP_BOX = buildSpBox();
    /** 轮密钥：[轮][3 段子密钥] */
    private static final int[][] SUBKEYS = buildKeySchedule();

    private VpkNucCodec() {
    }

    /** @return 路径是否为 .nuc 脚本 */
    public static boolean isNuc(String path) {
        return NUC_EXTENSION.equals(VpkTextCodec.extension(path));
    }

    /** @return 路径是否为解密后的 .nut 源码 */
    public static boolean isNut(String path) {
        return NUT_EXTENSION.equals(VpkTextCodec.extension(path));
    }

    /**
     * 解密完整 .nuc 字节。
     *
     * @param data 密文；末尾不足 8 字节的明文尾部原样保留
     * @return 解密后的 .nut 源码字节，长度与入参一致
     */
    public static byte[] decrypt(byte[] data) {
        if (data == null || data.length == 0) {
            return new byte[0];
        }
        byte[] result = data.clone();
        int fullBlocks = result.length / BLOCK_SIZE;
        for (int i = 0; i < fullBlocks; i++) {
            cryptBlock(result, i * BLOCK_SIZE, false);
        }
        return result;
    }

    /**
     * 解密一段被截断的 .nuc 开头（预览只读了前若干字节）。
     *
     * <p>截断位置可能落在 8 字节块中间，残块不是完整密文，解出来是乱码，直接丢弃。
     *
     * @param data 文件开头的密文片段
     * @return 只包含完整块解密结果的明文片段
     */
    public static byte[] decryptPrefix(byte[] data) {
        if (data == null || data.length < BLOCK_SIZE) {
            return new byte[0];
        }
        int fullBlocks = data.length / BLOCK_SIZE;
        byte[] result = new byte[fullBlocks * BLOCK_SIZE];
        System.arraycopy(data, 0, result, 0, result.length);
        for (int i = 0; i < fullBlocks; i++) {
            cryptBlock(result, i * BLOCK_SIZE, false);
        }
        return result;
    }

    /**
     * 加密 .nut 明文为 .nuc 密文。
     *
     * <p>与解密对称：整 8 字节块加密，末尾不足 8 字节原样保留，结果长度不变。
     *
     * @param data 明文源码字节
     * @return 密文字节
     */
    public static byte[] encrypt(byte[] data) {
        if (data == null || data.length == 0) {
            return new byte[0];
        }
        byte[] result = data.clone();
        int fullBlocks = result.length / BLOCK_SIZE;
        for (int i = 0; i < fullBlocks; i++) {
            cryptBlock(result, i * BLOCK_SIZE, true);
        }
        return result;
    }

    /**
     * 判断一段 .nuc 条目字节是否真的是 ICE 密文。
     *
     * <p>做法是解密开头样本并检查是否像文本：真实密文解出来是 Squirrel 源码（控制字符极少），
     * 而明文 .nut 硬解出来是随机字节（约 11% 是控制字符），据此区分。
     * 少数作者会把明文 .nut 直接改名成 .nuc，这种文件按普通文本处理，不强行解密。
     *
     * @param data 条目字节（可以是截断后的开头片段）
     * @return true 表示按密文处理
     */
    public static boolean isEncrypted(byte[] data) {
        if (data == null || data.length < BLOCK_SIZE) {
            return false;
        }
        int sampleLen = Math.min(data.length, PROBE_BYTES) / BLOCK_SIZE * BLOCK_SIZE;
        if (sampleLen < BLOCK_SIZE) {
            return false;
        }
        byte[] sample = new byte[sampleLen];
        System.arraycopy(data, 0, sample, 0, sampleLen);
        for (int offset = 0; offset < sampleLen; offset += BLOCK_SIZE) {
            cryptBlock(sample, offset, false);
        }
        return looksLikeText(sample);
    }

    /**
     * 粗略判断字节是否像可读源码文本（UTF-8 或 GB18030 可严格解码，且控制字符占比不超过 2%）。
     *
     * @param data 待判断字节
     * @return true 表示像文本
     */
    public static boolean looksLikeText(byte[] data) {
        if (data == null || data.length == 0) {
            return false;
        }
        int control = 0;
        for (byte value : data) {
            int c = value & 0xFF;
            if (c < 0x20 && c != '\n' && c != '\r' && c != '\t') {
                control++;
            }
        }
        if (control * 50 > data.length) {
            return false;
        }
        return canDecodeStrictly(data, StandardCharsets.UTF_8) || canDecodeStrictly(data, GB18030);
    }

    private static boolean canDecodeStrictly(byte[] data, Charset charset) {
        try {
            charset.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(data));
            return true;
        } catch (CharacterCodingException e) {
            return false;
        }
    }

    /**
     * 原地加解密一个 8 字节块。
     *
     * <p>位运算与 Kwan 的 ice.c 保持一致：l / r 为 32 位有符号整数，移位一律按无符号处理，
     * 末尾按大端序回写。
     */
    private static void cryptBlock(byte[] buf, int offset, boolean encrypt) {
        int l = 0;
        int r = 0;
        for (int i = 0; i < 4; i++) {
            l |= (buf[offset + i] & 0xFF) << (24 - i * 8);
            r |= (buf[offset + 4 + i] & 0xFF) << (24 - i * 8);
        }

        if (encrypt) {
            for (int i = 0; i < ROUNDS; i += 2) {
                l ^= roundFunc(r, SUBKEYS[i]);
                r ^= roundFunc(l, SUBKEYS[i + 1]);
            }
        } else {
            for (int i = ROUNDS - 1; i > 0; i -= 2) {
                l ^= roundFunc(r, SUBKEYS[i]);
                r ^= roundFunc(l, SUBKEYS[i - 1]);
            }
        }

        for (int i = 0; i < 4; i++) {
            buf[offset + 3 - i] = (byte) (r & 0xFF);
            buf[offset + 7 - i] = (byte) (l & 0xFF);
            r >>>= 8;
            l >>>= 8;
        }
    }

    /** ICE 单轮 f 函数 */
    private static int roundFunc(int p, int[] subkey) {
        int tl = ((p >>> 16) & 0x3FF) | (((p >>> 14) | (p << 18)) & 0xFFC00);
        int tr = (p & 0x3FF) | ((p << 2) & 0xFFC00);

        int al = subkey[2] & (tl ^ tr);
        int ar = al ^ tr;
        al ^= tl;
        al ^= subkey[0];
        ar ^= subkey[1];

        return SP_BOX[0][al >>> 10] | SP_BOX[1][al & 0x3FF]
                | SP_BOX[2][ar >>> 10] | SP_BOX[3][ar & 0x3FF];
    }

    /** 由 8 字节固定密钥生成 8 轮子密钥 */
    private static int[][] buildKeySchedule() {
        int[] kb = new int[4];
        for (int i = 0; i < 4; i++) {
            kb[3 - i] = ((KEY[i * 2] & 0xFF) << 8) | (KEY[i * 2 + 1] & 0xFF);
        }
        int[][] schedule = new int[ROUNDS][3];
        for (int i = 0; i < ROUNDS; i++) {
            int kr = KEY_ROT[i];
            int[] subkey = schedule[i];
            for (int j = 0; j < 15; j++) {
                int currSk = j % 3;
                for (int k = 0; k < 4; k++) {
                    int currKb = kb[(kr + k) & 3];
                    int bit = currKb & 1;
                    subkey[currSk] = (subkey[currSk] << 1) | bit;
                    kb[(kr + k) & 3] = (currKb >>> 1) | ((bit ^ 1) << 15);
                }
            }
        }
        return schedule;
    }

    /** 生成 4 张 1024 项替代表（S 盒 + P 盒合并） */
    private static int[][] buildSpBox() {
        int[][] box = new int[4][1024];
        for (int i = 0; i < 1024; i++) {
            int col = (i >>> 1) & 0xFF;
            int row = (i & 0x1) | ((i & 0x200) >>> 8);
            int x0 = gfExp7(col ^ S_XOR[row], S_MOD[row]) << 24;
            box[0][i] = perm32(x0);
            int x1 = gfExp7(col ^ S_XOR[4 + row], S_MOD[4 + row]) << 16;
            box[1][i] = perm32(x1);
            int x2 = gfExp7(col ^ S_XOR[8 + row], S_MOD[8 + row]) << 8;
            box[2][i] = perm32(x2);
            int x3 = gfExp7(col ^ S_XOR[12 + row], S_MOD[12 + row]);
            box[3][i] = perm32(x3);
        }
        return box;
    }

    /** 8 位伽罗瓦域乘法（模多项式由 m 指定），加减法即异或 */
    private static int gfMult(int a, int b, int m) {
        int res = 0;
        while (b != 0) {
            if ((b & 1) != 0) {
                res ^= a;
            }
            a <<= 1;
            b >>>= 1;
            if (a >= 256) {
                a ^= m;
            }
        }
        return res;
    }

    /** 8 位伽罗瓦域幂运算：b 的 7 次方 */
    private static int gfExp7(int b, int m) {
        if (b == 0) {
            return 0;
        }
        int x = gfMult(b, b, m);
        x = gfMult(b, x, m);
        x = gfMult(x, x, m);
        return gfMult(b, x, m);
    }

    /** ICE 的 32 位位置换 */
    private static int perm32(int x) {
        int res = 0;
        int i = 0;
        while (x != 0) {
            if ((x & 1) != 0) {
                res |= P_BOX[i];
            }
            i++;
            x >>>= 1;
        }
        return res;
    }
}