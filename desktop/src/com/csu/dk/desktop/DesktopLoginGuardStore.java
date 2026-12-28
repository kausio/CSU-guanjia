package com.csu.dk.desktop;

import com.csu.dk.core.LoginGuard;

/** 把登录保护状态持久化到桌面配置，重启后仍然生效。 */
final class DesktopLoginGuardStore implements LoginGuard.Store {

    private final DesktopPrefs prefs;

    DesktopLoginGuardStore(DesktopPrefs prefs) {
        this.prefs = prefs;
    }

    @Override
    public int failures(String scope) {
        return prefs.failures(scope);
    }

    @Override
    public void setFailures(String scope, int count) {
        prefs.setFailures(scope, count);
    }

    @Override
    public long cooldownUntil(String scope) {
        return prefs.cooldownUntil(scope);
    }

    @Override
    public void setCooldownUntil(String scope, long timeMillis) {
        prefs.setCooldownUntil(scope, timeMillis);
    }
}