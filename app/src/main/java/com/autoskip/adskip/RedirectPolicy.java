package com.autoskip.adskip;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

final class RedirectPolicy {
    private static final long LAUNCH_REDIRECT_MS = 5000L;
    private static final long AD_SIGNAL_MS = 5000L;
    static final long USER_CLICK_MS = 1500L;
    static final long NO_EVENT = -10000L;

    private static final Set<String> STORES = new HashSet<>(Arrays.asList(
            "com.taobao.taobao", "com.tmall.wireless", "com.jingdong.app.mall",
            "com.xunmeng.pinduoduo", "com.sankuai.meituan", "com.suning.mobile.ebuy"
    ));
    private static final Set<String> BROWSERS = new HashSet<>(Arrays.asList(
            "com.android.chrome", "com.chrome.beta", "org.mozilla.firefox", "com.microsoft.emmx",
            "com.sec.android.app.sbrowser", "com.android.browser"
    ));

    private RedirectPolicy() {}

    static boolean isAdActivity(CharSequence value) {
        if (value == null) {
            return false;
        }
        String name = value.toString();
        name = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        return name.contains("splashad") || name.contains("adsplash")
                || name.contains("appopenad") || name.contains("startupad")
                || name.equals("ttfullscreensplashactivity");
    }

    static boolean isKnownDestination(String pkg) {
        return STORES.contains(pkg) || BROWSERS.contains(pkg);
    }

    static boolean shouldReturn(String target, long now, long startedAt, long adSeenAt,
                                long lastUserClickAt, boolean fromHome, boolean protectedTarget) {
        if (now - lastUserClickAt < USER_CLICK_MS) {
            return false;
        }
        boolean recentlySawAd = now - adSeenAt <= AD_SIGNAL_MS;
        if (recentlySawAd && (!protectedTarget || isKnownDestination(target))) {
            return true;
        }
        return fromHome && now - startedAt <= LAUNCH_REDIRECT_MS && STORES.contains(target);
    }
}
