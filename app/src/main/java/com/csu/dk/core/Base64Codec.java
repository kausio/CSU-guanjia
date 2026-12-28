package com.csu.dk.core;

/** 极简 Base64（避免依赖 android.util.Base64，便于桌面复用）。 */
public final class Base64Codec {

    private static final char[] ALPHABET =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();

    private Base64Codec() {
    }

    public static String encode(byte[] data) {
        if (data == null || data.length == 0) {
            return "";
        }
        StringBuilder builder = new StringBuilder(((data.length + 2) / 3) * 4);
        int i = 0;
        while (i < data.length) {
            int b0 = data[i++] & 0xFF;
            int b1 = i < data.length ? data[i++] & 0xFF : -1;
            int b2 = i < data.length ? data[i++] & 0xFF : -1;
            builder.append(ALPHABET[b0 >> 2]);
            if (b1 < 0) {
                builder.append(ALPHABET[(b0 & 0x03) << 4]).append("==");
                break;
            }
            builder.append(ALPHABET[((b0 & 0x03) << 4) | (b1 >> 4)]);
            if (b2 < 0) {
                builder.append(ALPHABET[(b1 & 0x0F) << 2]).append('=');
                break;
            }
            builder.append(ALPHABET[((b1 & 0x0F) << 2) | (b2 >> 6)]);
            builder.append(ALPHABET[b2 & 0x3F]);
        }
        return builder.toString();
    }

    public static String encode(String text) {
        try {
            return encode(text.getBytes("UTF-8"));
        } catch (Exception error) {
            return "";
        }
    }
}
