package com.csu.dk.desktop;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.File;
import java.nio.file.Files;
import java.security.SecureRandom;
import java.util.Base64;

/** 本地密码加密：AES-256-GCM，密钥保存在用户配置目录（仅本机）。 */
final class AesCrypto {

    private static final int GCM_TAG_BITS = 128;
    private final SecretKeySpec key;

    AesCrypto(File keyFile) {
        SecretKeySpec resolved = null;
        try {
            if (keyFile.exists()) {
                byte[] raw = Files.readAllBytes(keyFile.toPath());
                if (raw.length == 32) {
                    resolved = new SecretKeySpec(raw, "AES");
                }
            }
            if (resolved == null) {
                byte[] raw = new byte[32];
                new SecureRandom().nextBytes(raw);
                resolved = new SecretKeySpec(raw, "AES");
                try {
                    File parent = keyFile.getParentFile();
                    if (parent != null && !parent.exists()) {
                        parent.mkdirs();
                    }
                    Files.write(keyFile.toPath(), raw);
                    try {
                        keyFile.setReadable(false, false);
                        keyFile.setReadable(true, true);
                    } catch (Exception ignored) {
                    }
                } catch (Exception ignored) {
                    // 写不了密钥文件（权限/沙箱）：退回本机派生密钥，仍不使用明文
                    resolved = derivedKey();
                }
            }
        } catch (Exception error) {
            resolved = derivedKey();
        }
        this.key = resolved;
    }

    /** 无法持久化密钥时，用「本机 + 用户名 + 应用」派生一个稳定密钥。 */
    private static SecretKeySpec derivedKey() {
        try {
            String seed = "zhongnan-guanjia|"
                    + System.getProperty("user.name", "")
                    + "|" + System.getProperty("os.name", "")
                    + "|" + System.getenv("COMPUTERNAME")
                    + "|" + System.getenv("USERDOMAIN");
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
            byte[] raw = digest.digest(seed.getBytes("UTF-8"));
            return new SecretKeySpec(raw, "AES");
        } catch (Exception error) {
            byte[] fallback = new byte[32];
            new SecureRandom().nextBytes(fallback);
            return new SecretKeySpec(fallback, "AES");
        }
    }

    String encrypt(String plain) {
        if (plain == null || plain.isEmpty()) {
            return "";
        }
        try {
            byte[] iv = new byte[12];
            new SecureRandom().nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] encrypted = cipher.doFinal(plain.getBytes("UTF-8"));
            byte[] combined = new byte[iv.length + encrypted.length];
            System.arraycopy(iv, 0, combined, 0, iv.length);
            System.arraycopy(encrypted, 0, combined, iv.length, encrypted.length);
            return Base64.getEncoder().encodeToString(combined);
        } catch (Exception error) {
            return "";
        }
    }

    String decrypt(String cipherText) {
        if (cipherText == null || cipherText.isEmpty()) {
            return "";
        }
        try {
            byte[] combined = Base64.getDecoder().decode(cipherText);
            byte[] iv = new byte[12];
            byte[] payload = new byte[combined.length - 12];
            System.arraycopy(combined, 0, iv, 0, 12);
            System.arraycopy(combined, 12, payload, 0, payload.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
            return new String(cipher.doFinal(payload), "UTF-8");
        } catch (Exception error) {
            return "";
        }
    }
}
