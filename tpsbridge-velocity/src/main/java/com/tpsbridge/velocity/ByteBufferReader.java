package com.tpsbridge.velocity;

import java.nio.charset.StandardCharsets;

/**
 * Minecraft 协议字节缓冲区读取工具类
 * 提供大端序的字节读取方法，兼容 Minecraft 协议规范
 */
public class ByteBufferReader {

    private ByteBufferReader() {
        // 工具类，禁止实例化
    }

    /**
     * 读取 VarInt 前缀的 UTF-8 字符串
     *
     * @param data   字节数组
     * @param offset 偏移量数组（使用数组以便在方法间共享偏移状态）
     * @return 读取的字符串
     */
    public static String readUtf8(byte[] data, int[] offset) {
        int length = readVarInt(data, offset);
        String result = new String(data, offset[0], length, StandardCharsets.UTF_8);
        offset[0] += length;
        return result;
    }

    /**
     * 读取 8 字节大端序 double
     *
     * @param data   字节数组
     * @param offset 偏移量数组
     * @return 读取的 double 值
     */
    public static double readDouble(byte[] data, int[] offset) {
        long bits = ((long) (data[offset[0] + 7] & 0xFF))
                | ((long) (data[offset[0] + 6] & 0xFF) << 8)
                | ((long) (data[offset[0] + 5] & 0xFF) << 16)
                | ((long) (data[offset[0] + 4] & 0xFF) << 24)
                | ((long) (data[offset[0] + 3] & 0xFF) << 32)
                | ((long) (data[offset[0] + 2] & 0xFF) << 40)
                | ((long) (data[offset[0] + 1] & 0xFF) << 48)
                | ((long) (data[offset[0]] & 0xFF) << 56);
        offset[0] += 8;
        return Double.longBitsToDouble(bits);
    }

    /**
     * 读取 4 字节大端序 int
     *
     * @param data   字节数组
     * @param offset 偏移量数组
     * @return 读取的 int 值
     */
    public static int readInt(byte[] data, int[] offset) {
        int value = ((data[offset[0]] & 0xFF) << 24)
                | ((data[offset[0] + 1] & 0xFF) << 16)
                | ((data[offset[0] + 2] & 0xFF) << 8)
                | (data[offset[0] + 3] & 0xFF);
        offset[0] += 4;
        return value;
    }

    /**
     * 读取 VarInt（可变长度整数）
     *
     * @param data   字节数组
     * @param offset 偏移量数组
     * @return 读取的 int 值
     * @throws RuntimeException 如果 VarInt 超过最大长度（5 字节）
     */
    public static int readVarInt(byte[] data, int[] offset) {
        int value = 0;
        int position = 0;
        byte currentByte;

        do {
            currentByte = data[offset[0]++];
            value |= (currentByte & 0x7F) << (position * 7);
            position++;

            if (position > 5) {
                throw new RuntimeException("VarInt too big");
            }
        } while ((currentByte & 0x80) != 0);

        return value;
    }
}
