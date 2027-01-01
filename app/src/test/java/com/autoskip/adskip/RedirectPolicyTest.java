package com.autoskip.adskip;

public final class RedirectPolicyTest {
    private static final long NONE = RedirectPolicy.NO_EVENT;
    private static final long STARTED = 20000L;

    public static void main(String[] args) {
        check("com.taobao.taobao", 900, NONE, NONE, true, false, true);
        check("com.jingdong.app.mall", 4000, NONE, NONE, true, true, true);
        check("com.taobao.taobao", 6000, NONE, NONE, true, false, false);
        check("com.taobao.taobao", 900, NONE, NONE, false, false, false);
        check("com.taobao.taobao", 900, NONE, STARTED + 750, true, false, false);
        check("com.example.mail", 900, NONE, NONE, true, false, false);
        check("com.android.chrome", 1900, STARTED + 1400, NONE, false, true, true);
        check("com.android.chrome", 1900, NONE, NONE, true, true, false);
        check("com.example.landing", 2400, STARTED + 1600, NONE, true, false, true);
        check("com.example.landing", 2400, STARTED + 1600, STARTED + 2300, true, false, false);
        check("com.example.landing", 7500, STARTED + 1600, NONE, true, false, false);
        check("com.example.settings", 2400, STARTED + 1600, NONE, true, true, false);

        if (!RedirectPolicy.isAdActivity("com.sdk.SplashAdActivity")
                || !RedirectPolicy.isAdActivity("com.sdk.AppOpenAdActivity")
                || RedirectPolicy.isAdActivity("com.example.SplashActivity")) {
            throw new AssertionError("Unexpected ad activity classification");
        }
    }

    private static void check(String target, long elapsed, long adSeen, long userClick, boolean fromHome,
                              boolean protectedTarget, boolean expected) {
        boolean result = RedirectPolicy.shouldReturn(
                target, STARTED + elapsed, STARTED, adSeen, userClick, fromHome, protectedTarget);
        if (result != expected) {
            throw new AssertionError(target + " at " + elapsed + " ms: expected " + expected + ", got " + result);
        }
    }
}
