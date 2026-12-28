package com.csu.dk.ai;

import java.util.ArrayList;
import java.util.List;

/**
 * 主流国产大模型服务商预设（统一走 OpenAI 兼容的 /chat/completions 接口）。
 *
 * <p>不锁定厂商：默认给一份常用清单，同时支持「自定义」地址与模型，
 * 因此任何 OpenAI 兼容服务（含自建 Ollama / vLLM / OneAPI 网关）都能用。
 */
public final class AiProviders {

    /** 一个服务商：显示名、默认 API 地址、默认模型、申请 Key 的地址提示。 */
    public static final class Provider {
        public final String id;
        public final String name;
        public final String baseUrl;
        public final String defaultModel;
        /** 申请 Key 的网址（显示在设置弹窗里）。 */
        public final String keySite;

        Provider(String id, String name, String baseUrl, String defaultModel, String keySite) {
            this.id = id;
            this.name = name;
            this.baseUrl = baseUrl;
            this.defaultModel = defaultModel;
            this.keySite = keySite;
        }
    }

    private static final List<Provider> PROVIDERS = new ArrayList<>();

    static {
        PROVIDERS.add(new Provider("deepseek", "DeepSeek 深度求索",
                "https://api.deepseek.com/chat/completions",
                "deepseek-chat", "platform.deepseek.com"));
        PROVIDERS.add(new Provider("dashscope", "阿里通义千问",
                "https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions",
                "qwen-plus", "bailian.console.aliyun.com"));
        PROVIDERS.add(new Provider("zhipu", "智谱 GLM",
                "https://open.bigmodel.cn/api/paas/v4/chat/completions",
                "glm-4-air", "open.bigmodel.cn（glm-4-flash 更快但较弱）"));
        PROVIDERS.add(new Provider("moonshot", "月之暗面 Kimi",
                "https://api.moonshot.cn/v1/chat/completions",
                "moonshot-v1-8k", "platform.moonshot.cn"));
        PROVIDERS.add(new Provider("siliconflow", "硅基流动（多模型聚合）",
                "https://api.siliconflow.cn/v1/chat/completions",
                "Qwen/Qwen2.5-7B-Instruct", "cloud.siliconflow.cn"));
        PROVIDERS.add(new Provider("baichuan", "百川智能",
                "https://api.baichuan-ai.com/v1/chat/completions",
                "Baichuan4", "platform.baichuan-ai.com"));
        PROVIDERS.add(new Provider("spark", "讯飞星火",
                "https://spark-api-open.xf-yun.com/v1/chat/completions",
                "generalv3.5", "console.xfyun.cn"));
        PROVIDERS.add(new Provider("minimax", "MiniMax",
                "https://api.minimax.chat/v1/chat/completions",
                "abab6.5s-chat", "platform.minimaxi.com"));
        PROVIDERS.add(new Provider("custom", "自定义（OpenAI 兼容）",
                "", "", "任意兼容服务"));
    }

    private AiProviders() {
    }

    public static List<Provider> all() {
        return PROVIDERS;
    }

    public static String[] names() {
        String[] names = new String[PROVIDERS.size()];
        for (int i = 0; i < PROVIDERS.size(); i++) {
            names[i] = PROVIDERS.get(i).name;
        }
        return names;
    }

    public static Provider byId(String id) {
        for (Provider provider : PROVIDERS) {
            if (provider.id.equals(id)) {
                return provider;
            }
        }
        return PROVIDERS.get(0);
    }

    public static int indexOf(String id) {
        for (int i = 0; i < PROVIDERS.size(); i++) {
            if (PROVIDERS.get(i).id.equals(id)) {
                return i;
            }
        }
        return 0;
    }
}