package com.csu.dk.ai;

import android.content.Context;

import com.csu.dk.AppPrefs;
import com.csu.dk.SecureStore;

/**
 * AI 配置：服务商 / 模型 / API 地址 / Key。
 *
 * <p>权限模型：Key 由用户自己申请并填入，用 {@link SecureStore}（AndroidKeyStore
 * AES-256-GCM）加密后只存本机；不同服务商的 Key 分开保存，切换服务商不会互相覆盖。
 */
public final class AiConfig {

    private static final String KEY_PROVIDER = "ai_provider";
    private static final String PREFIX_KEY = "ai_key_";

    private final AppPrefs prefs;
    private final SecureStore secureStore;

    public AiConfig(Context context) {
        Context app = context.getApplicationContext();
        prefs = new AppPrefs(app);
        secureStore = new SecureStore(app);
    }

    /** 兜底地址（DeepSeek）。 */
    public static String defaultEndpoint() {
        return AiProviders.byId("deepseek").baseUrl;
    }

    // ---------------- 服务商 ----------------

    public String providerId() {
        String value = prefs.getRaw(KEY_PROVIDER, "");
        return value == null || value.isEmpty() ? "deepseek" : value;
    }

    public void setProviderId(String id) {
        prefs.setRaw(KEY_PROVIDER, id == null ? "" : id);
    }

    public AiProviders.Provider provider() {
        return AiProviders.byId(providerId());
    }

    /** 实际使用的 API 地址：自定义服务商取用户填的，否则取预设。 */
    public String baseUrl() {
        String custom = prefs.getRaw("ai_base_" + providerId(), "");
        if (custom != null && !custom.trim().isEmpty()) {
            return custom.trim();
        }
        String preset = provider().baseUrl;
        return preset == null ? "" : preset;
    }

    public void setBaseUrl(String url) {
        prefs.setRaw("ai_base_" + providerId(), url == null ? "" : url.trim());
    }

    /** 当前服务商使用的模型名。 */
    public String model() {
        String stored = prefs.getRaw("ai_model_" + providerId(), "");
        if (stored != null && !stored.trim().isEmpty()) {
            return stored.trim();
        }
        return provider().defaultModel;
    }

    public void setModel(String model) {
        prefs.setRaw("ai_model_" + providerId(), model == null ? "" : model.trim());
    }

    // ---------------- Key ----------------

    private String keySlot() {
        return PREFIX_KEY + providerId();
    }

    public String apiKey() {
        String cipher = prefs.getRaw(keySlot(), "");
        if (cipher == null || cipher.isEmpty()) {
            return "";
        }
        return secureStore.decrypt(cipher);
    }

    public boolean hasKey() {
        return !apiKey().isEmpty();
    }

    public boolean saveApiKey(String key) {
        if (key == null || key.trim().isEmpty()) {
            return false;
        }
        String cipher = secureStore.encrypt(key.trim());
        if (cipher == null || cipher.isEmpty()) {
            return false;
        }
        prefs.setRaw(keySlot(), cipher);
        return true;
    }

    public void clearApiKey() {
        prefs.setRaw(keySlot(), "");
    }

    /** 脱敏显示：sk-a***1234。 */
    public String maskedKey() {
        String key = apiKey();
        if (key.isEmpty()) {
            return "未设置";
        }
        if (key.length() <= 8) {
            return key.substring(0, Math.min(4, key.length())) + "***";
        }
        return key.substring(0, 5) + "***" + key.substring(key.length() - 4);
    }

    /** 供界面显示：服务商 · 模型。 */
    public String displayName() {
        return provider().name + " · " + model();
    }
}