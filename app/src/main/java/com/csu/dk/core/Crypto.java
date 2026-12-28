package com.csu.dk.core;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** 与 Python 版 cas.encrypt_password / zhxg.des_encrypt 逐位兼容的加解密工具。 */
public final class Crypto {
    public static final String AES_CHARS = "ABCDEFGHJKMNPQRSTWXYZabcdefhijkmnprstwxyz2345678";

    private static final String CASUAL_CHARS =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
    private static final char[] HEX = "0123456789abcdef".toCharArray();
    private static final char[] BASE64_CHARS =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();
    private static final SecureRandom RANDOM = new SecureRandom();

    private Crypto() {
    }

    /** AES-CBC/PKCS5Padding，key=salt，IV 随机，明文 = 64 位随机串 + 密码，返回 Base64。 */
    public static String encryptPassword(String password, String salt) {
        checkSalt(salt);
        return encryptPassword(password, salt, randomString(AES_CHARS, 16));
    }

    /** 供测试：指定 IV（16 个 AES_CHARS 字符）以验证密文可逆。 */
    static String encryptPassword(String password, String salt, String ivChars) {
        checkSalt(salt);
        String ivText = ivChars == null ? "" : ivChars;
        byte[] iv = ivText.getBytes(StandardCharsets.UTF_8);
        if (iv.length != 16) {
            throw new IllegalArgumentException("AES IV 长度异常：" + iv.length);
        }
        try {
            byte[] key = salt.getBytes(StandardCharsets.UTF_8);
            byte[] plain = (randomString(AES_CHARS, 64) + (password == null ? "" : password))
                    .getBytes(StandardCharsets.UTF_8);
            Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(iv));
            return base64Encode(cipher.doFinal(plain));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("AES 加密失败：" + e.getMessage(), e);
        }
    }

    /** DES/ECB/PKCS5Padding，key=casual 前 8 字节，返回小写十六进制。 */
    public static String desEncryptHex(String json, String casual) {
        byte[] casualBytes = (casual == null ? "" : casual).getBytes(StandardCharsets.UTF_8);
        if (casualBytes.length < 8) {
            throw new IllegalArgumentException("casual 长度不足 8 字节：" + casualBytes.length);
        }
        try {
            byte[] key = Arrays.copyOf(casualBytes, 8);
            Cipher cipher = Cipher.getInstance("DES/ECB/PKCS5Padding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "DES"));
            byte[] encrypted = cipher.doFinal((json == null ? "" : json).getBytes(StandardCharsets.UTF_8));
            char[] out = new char[encrypted.length * 2];
            for (int i = 0; i < encrypted.length; i++) {
                int value = encrypted[i] & 0xff;
                out[i * 2] = HEX[value >>> 4];
                out[i * 2 + 1] = HEX[value & 0x0f];
            }
            return new String(out);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("DES 加密失败：" + e.getMessage(), e);
        }
    }

    /** 从给定字符集中随机取 length 个字符（等价 Python secrets.choice）。 */
    public static String randomString(String charset, int length) {
        if (charset == null || charset.isEmpty()) {
            throw new IllegalArgumentException("随机字符集不能为空");
        }
        if (length <= 0) {
            return "";
        }
        StringBuilder builder = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            builder.append(charset.charAt(RANDOM.nextInt(charset.length())));
        }
        return builder.toString();
    }

    /** 大小写字母 + 数字的随机串。 */
    public static String generateCasual(int length) {
        return randomString(CASUAL_CHARS, length);
    }

    private static void checkSalt(String salt) {
        int length = (salt == null ? "" : salt).getBytes(StandardCharsets.UTF_8).length;
        if (length != 16 && length != 24 && length != 32) {
            throw new IllegalArgumentException("pwdEncryptSalt 长度异常：" + length);
        }
    }

    /** 标准 Base64（含 = 填充），避免依赖 API 26 才有的 java.util.Base64。 */
    private static String base64Encode(byte[] data) {
        StringBuilder out = new StringBuilder((data.length + 2) / 3 * 4);
        int i = 0;
        while (i + 3 <= data.length) {
            int chunk = ((data[i] & 0xff) << 16) | ((data[i + 1] & 0xff) << 8) | (data[i + 2] & 0xff);
            out.append(BASE64_CHARS[(chunk >>> 18) & 0x3f]);
            out.append(BASE64_CHARS[(chunk >>> 12) & 0x3f]);
            out.append(BASE64_CHARS[(chunk >>> 6) & 0x3f]);
            out.append(BASE64_CHARS[chunk & 0x3f]);
            i += 3;
        }
        int remaining = data.length - i;
        if (remaining == 1) {
            int chunk = (data[i] & 0xff) << 16;
            out.append(BASE64_CHARS[(chunk >>> 18) & 0x3f]);
            out.append(BASE64_CHARS[(chunk >>> 12) & 0x3f]);
            out.append("==");
        } else if (remaining == 2) {
            int chunk = ((data[i] & 0xff) << 16) | ((data[i + 1] & 0xff) << 8);
            out.append(BASE64_CHARS[(chunk >>> 18) & 0x3f]);
            out.append(BASE64_CHARS[(chunk >>> 12) & 0x3f]);
            out.append(BASE64_CHARS[(chunk >>> 6) & 0x3f]);
            out.append('=');
        }
        return out.toString();
    }

    /** 自带 Base64 编码（避免 API 26 才有的 java.util.Base64）。 */
    static String base64(byte[] data) {
        if (data == null) {
            return "";
        }
        final char[] table = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
                .toCharArray();
        StringBuilder builder = new StringBuilder((data.length + 2) / 3 * 4);
        int i = 0;
        while (i + 2 < data.length) {
            int chunk = ((data[i] & 0xFF) << 16) | ((data[i + 1] & 0xFF) << 8) | (data[i + 2] & 0xFF);
            builder.append(table[(chunk >> 18) & 0x3F]).append(table[(chunk >> 12) & 0x3F])
                    .append(table[(chunk >> 6) & 0x3F]).append(table[chunk & 0x3F]);
            i += 3;
        }
        int remain = data.length - i;
        if (remain == 1) {
            int chunk = (data[i] & 0xFF) << 16;
            builder.append(table[(chunk >> 18) & 0x3F]).append(table[(chunk >> 12) & 0x3F])
                    .append("==");
        } else if (remain == 2) {
            int chunk = ((data[i] & 0xFF) << 16) | ((data[i + 1] & 0xFF) << 8);
            builder.append(table[(chunk >> 18) & 0x3F]).append(table[(chunk >> 12) & 0x3F])
                    .append(table[(chunk >> 6) & 0x3F]).append('=');
        }
        return builder.toString();
    }

    private static byte[] desEncryptBytes(String json, String casual) {
        try {
            String key = casual == null ? "" : casual;
            if (key.length() < 8) {
                key = (key + "00000000").substring(0, 8);
            }
            javax.crypto.spec.SecretKeySpec spec = new javax.crypto.spec.SecretKeySpec(
                    key.substring(0, 8).getBytes(java.nio.charset.StandardCharsets.UTF_8), "DES");
            javax.crypto.Cipher cipher = javax.crypto.Cipher.getInstance("DES/ECB/PKCS5Padding");
            cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, spec);
            return cipher.doFinal(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (Exception error) {
            return null;
        }
    }

    /** DES-ECB/PKCS5 加密后返回 Base64（部分网关版本接受该格式）。 */
    public static String desEncryptBase64(String json, String casual) {
        byte[] encrypted = desEncryptBytes(json, casual);
        if (encrypted == null) {
            return "";
        }
        return base64(encrypted);
    }
}
