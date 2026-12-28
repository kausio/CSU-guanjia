package com.csu.dk.core;

/**
 * 登录失败保护：连续失败 3 次进入 5 分钟冷却，避免把学校账号试到被冻结。
 *
 * <p>状态通过 {@link Store} 持久化（Android 用 SharedPreferences，桌面用 properties；
 * 默认内存实现便于测试）。
 */
public final class LoginGuard {

    /** 连续失败上限。 */
    public static final int MAX_FAILURES = 3;
    /** 触发上限后的冷却时长。 */
    public static final long COOLDOWN_MS = 5L * 60L * 1000L;

    /** 状态存储。 */
    public interface Store {
        int failures(String scope);

        void setFailures(String scope, int count);

        long cooldownUntil(String scope);

        void setCooldownUntil(String scope, long timeMillis);
    }

    /** 冷却中（禁止继续尝试）。 */
    public static class CooldownException extends RuntimeException {
        private static final long serialVersionUID = 1L;
        /** 剩余毫秒。 */
        public final long remainingMillis;

        public CooldownException(long remainingMillis) {
            super("登录已暂停：" + describe(remainingMillis) + "后可再试"
                    + "（连续失败 " + MAX_FAILURES + " 次会临时冷却，避免账号被冻结）");
            this.remainingMillis = remainingMillis;
        }
    }

    private static Store store = new MemoryStore();

    private LoginGuard() {
    }

    public static void setStore(Store newStore) {
        store = newStore == null ? new MemoryStore() : newStore;
    }

    /** 尝试登录前调用；冷却中直接抛 {@link CooldownException}。 */
    public static void check(String scope) {
        long until = store.cooldownUntil(scope);
        long now = System.currentTimeMillis();
        if (until > now) {
            throw new CooldownException(until - now);
        }
    }

    /** 记录一次失败；达到上限时开启冷却并清空计数。 */
    public static void onFailure(String scope) {
        int failures = store.failures(scope) + 1;
        if (failures >= MAX_FAILURES) {
            store.setFailures(scope, 0);
            store.setCooldownUntil(scope, System.currentTimeMillis() + COOLDOWN_MS);
        } else {
            store.setFailures(scope, failures);
        }
    }

    /** 直接开启一段冷却（供 CasGuard 使用：连续失败立即停 10 分钟）。 */
    public static void setCooling(String scope, long durationMillis) {
        store.setFailures(scope, 0);
        store.setCooldownUntil(scope, System.currentTimeMillis() + Math.max(1000L, durationMillis));
    }

    /** 登录成功：清零计数与冷却。 */
    public static void onSuccess(String scope) {
        store.setFailures(scope, 0);
        store.setCooldownUntil(scope, 0L);
    }

    public static int failures(String scope) {
        return store.failures(scope);
    }

    public static long remainingMillis(String scope) {
        long until = store.cooldownUntil(scope);
        long now = System.currentTimeMillis();
        return until > now ? until - now : 0L;
    }

    /** 还要失败几次才冷却。 */
    public static int attemptsLeft(String scope) {
        int used = store.failures(scope);
        int left = MAX_FAILURES - used;
        return left < 0 ? 0 : left;
    }

    public static String describe(long millis) {
        long seconds = Math.max(1L, (millis + 999L) / 1000L);
        if (seconds < 60) {
            return seconds + " 秒";
        }
        long minutes = (seconds + 59) / 60;
        return minutes + " 分钟";
    }

    /** 默认内存实现（进程内有效）。 */
    public static final class MemoryStore implements Store {
        private final java.util.Map<String, Integer> failures = new java.util.concurrent.ConcurrentHashMap<>();
        private final java.util.Map<String, Long> cooldowns = new java.util.concurrent.ConcurrentHashMap<>();

        @Override
        public int failures(String scope) {
            Integer value = failures.get(scope);
            return value == null ? 0 : value;
        }

        @Override
        public void setFailures(String scope, int count) {
            failures.put(scope, count);
        }

        @Override
        public long cooldownUntil(String scope) {
            Long value = cooldowns.get(scope);
            return value == null ? 0L : value;
        }

        @Override
        public void setCooldownUntil(String scope, long timeMillis) {
            cooldowns.put(scope, timeMillis);
        }
    }
}
