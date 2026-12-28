package com.csu.dk.core;

/**
 * 统一身份认证（CAS）登录总闸门。
 *
 * <p>为什么需要：邮箱 / 校园卡 / 畅课 / 教务门户等功能的「自动登录」都会各自发起一次 CAS 登录，
 * 一旦保存的密码不对或网络异常，短时间内重复尝试会被学校判定为异常，
 * 导致**账号或 IP 被冻结**。本类在 {@link CasClient#login} 内部统一拦截：
 *
 * <ul>
 *   <li>同一账号两次尝试之间至少间隔 {@link #MIN_INTERVAL_MS}；</li>
 *   <li>连续失败 {@value #MAX_FAILURES} 次进入 {@value #COOLDOWN_MINUTES} 分钟冷却；</li>
 *   <li>冷却状态持久化（复用 {@link LoginGuard.Store}），重启后依然生效；</li>
 *   <li>「需要验证码」「IP 被冻结」这类非密码错误不计入失败次数，避免误伤。</li>
 * </ul>
 */
public final class CasGuard {

    /** 同一账号两次 CAS 登录的最小间隔（毫秒）。 */
    public static final long MIN_INTERVAL_MS = 15_000L;

    /** 连续失败多少次进入冷却。 */
    public static final int MAX_FAILURES = 2;

    /** 冷却时长（分钟）——学校冻结通常 10~30 分钟自动解除，这里先停 10 分钟。 */
    public static final int COOLDOWN_MINUTES = 10;

    private static final long COOLDOWN_MS = COOLDOWN_MINUTES * 60_000L;

    /** 进程内最近一次尝试时间（按账号）。 */
    private static final java.util.Map<String, Long> LAST_ATTEMPT =
            new java.util.concurrent.ConcurrentHashMap<String, Long>();

    private CasGuard() {
    }

    /** 频率受限（太频繁）。 */
    public static class TooFrequentException extends RuntimeException {
        private static final long serialVersionUID = 1L;
        /** 还需等待的毫秒数。 */
        public final long waitMillis;

        public TooFrequentException(long waitMillis) {
            super("操作太快：请 " + LoginGuard.describe(waitMillis)
                    + "后再试（频繁登录会导致账号被冻结）");
            this.waitMillis = waitMillis;
        }
    }

    public static String scope(String username) {
        return "cas." + (username == null ? "" : username.trim());
    }

    /**
     * 登录前检查。
     *
     * @param username 统一身份认证账号
     * @throws LoginGuard.CooldownException 冷却中
     * @throws TooFrequentException        两次尝试间隔过短
     */
    public static void checkBefore(String username) {
        String key = scope(username);
        LoginGuard.check(key);
        Long last = LAST_ATTEMPT.get(key);
        if (last != null) {
            long elapsed = System.currentTimeMillis() - last;
            if (elapsed < MIN_INTERVAL_MS) {
                throw new TooFrequentException(MIN_INTERVAL_MS - elapsed);
            }
        }
        LAST_ATTEMPT.put(key, System.currentTimeMillis());
    }

    /** 登录成功：清空计数与冷却。 */
    public static void onSuccess(String username) {
        LAST_ATTEMPT.remove(scope(username));
        LoginGuard.onSuccess(scope(username));
    }

    /** 登录失败（密码错误等）：累计次数，达上限进入冷却。 */
    public static void onFailure(String username) {
        String key = scope(username);
        int failures = LoginGuard.failures(key) + 1;
        if (failures >= MAX_FAILURES) {
            // 直接写冷却，避免 LoginGuard 的 3 次阈值再拖一轮
            try {
                LoginGuard.setCooling(key, COOLDOWN_MS);
            } catch (Throwable ignored) {
                LoginGuard.onFailure(key);
            }
        } else {
            LoginGuard.onFailure(key);
        }
    }

    /**
     * 等待频率限制窗口结束（供后台任务使用）。
     *
     * <p>打卡查询/提交在失败后需要立刻重登重试，但同一账号 15 秒内只允许一次登录。
     * 这里在后台线程里等待到允许为止，而不是把「操作太快」直接当成打卡失败。
     *
     * @param username 账号
     * @param maxWaitMillis 最多等待多久
     * @return true 表示已可尝试；false 表示冷却过长（超过 maxWaitMillis）
     */
    public static boolean waitForSlot(String username, long maxWaitMillis) {
        long deadline = System.currentTimeMillis() + Math.max(0L, maxWaitMillis);
        while (true) {
            long cooldown = remainingCooldown(username);
            if (cooldown > 0L) {
                // 处于失败冷却期：不值得等待
                return false;
            }
            Long last = LAST_ATTEMPT.get(scope(username));
            long now = System.currentTimeMillis();
            long elapsed = last == null ? Long.MAX_VALUE : now - last;
            if (elapsed >= MIN_INTERVAL_MS) {
                return true;
            }
            long remain = MIN_INTERVAL_MS - elapsed;
            if (now + remain > deadline) {
                return false;
            }
            try {
                Thread.sleep(Math.min(remain, 500L));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
    }

    /** 剩余冷却毫秒（0 表示可尝试）。 */
    public static long remainingCooldown(String username) {
        return LoginGuard.remainingMillis(scope(username));
    }

    /** 是否允许现在尝试。 */
    public static boolean canAttempt(String username) {
        return remainingCooldown(username) <= 0L;
    }

    /** 冷却提示文案。 */
    public static String cooldownMessage(String username) {
        long remaining = remainingCooldown(username);
        if (remaining <= 0L) {
            return "";
        }
        return "为保护账号，已暂停自动登录：" + LoginGuard.describe(remaining)
                + "后再试。频繁登录会让学校把账号/IP 冻结，"
                + "请勿连续重试；如已冻结，通常 10~30 分钟自动解除。";
    }

    /** 是否属于「不该计入失败次数」的错误（验证码 / 冻结 / 网络）。 */
    public static boolean shouldCountFailure(String message) {
        if (message == null) {
            return true;
        }
        String text = message;
        if (text.contains("验证码") || text.contains("冻结") || text.contains("锁定")
                || text.contains("未激活")) {
            return false;
        }
        if (text.contains("网络请求失败") || text.contains("超时")) {
            return false;
        }
        return true;
    }

    /** 测试用：清空进程内尝试时间。 */
    static void resetAttemptTimes() {
        LAST_ATTEMPT.clear();
    }
}