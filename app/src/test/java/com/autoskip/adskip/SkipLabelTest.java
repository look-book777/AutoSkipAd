package com.autoskip.adskip;

public final class SkipLabelTest {
    public static void main(String[] args) {
        check("跳过广告", SkipLabel.AD);
        check("跳過廣告（3秒）", SkipLabel.AD);
        check("SKIP THIS AD", SkipLabel.AD);
        check("跳过 3", SkipLabel.TIMED);
        check("3s Skip", SkipLabel.TIMED);
        check("skip\u00a0(5s)", SkipLabel.TIMED);
        check("跳过片头", SkipLabel.NONE);
        check("跳過教學", SkipLabel.NONE);
        check("Skip tutorial", SkipLabel.NONE);
        check("Skipping", SkipLabel.NONE);
        check("Skip address", SkipLabel.NONE);
        check("关闭", SkipLabel.NONE);
        check("×", SkipLabel.NONE);
        check(null, SkipLabel.NONE);
        check("跳过", SkipLabel.GENERIC);
        check("跳过｜３秒", SkipLabel.TIMED);
        check("５秒後跳過", SkipLabel.TIMED);
        check("Skip ad in 5 seconds", SkipLabel.AD);
        check("Skip | 5s", SkipLabel.TIMED);
        check("skip ad settings", SkipLabel.NONE);
        check("查看广告", SkipLabel.NONE);
        check("5", SkipLabel.NONE);
        check("跳过引导 | 3s", SkipLabel.NONE);
        checkId("demo:id/tt_splash_skip_btn", true);
        checkId("demo:id/ksad_splash_skip_view", true);
        checkId("demo:id/splashSkipButton", true);
        checkId("demo:id/btn_skip_ad", true);
        checkId("demo:id/splash_close_btn", true);
        checkId("demo:id/tutorial_skip", false);
        checkId("demo:id/skip_button", false);
        checkId("demo:id/skip_ad_preferences", false);
    }

    private static void checkId(String id, boolean expected) {
        if (SkipLabel.isAdSkipId(id) != expected) {
            throw new AssertionError("Unexpected decision for " + id);
        }
    }

    private static void check(String label, int expected) {
        int actual = SkipLabel.match(label);
        if (actual != expected) {
            throw new AssertionError(label + ": expected " + expected + ", got " + actual);
        }
    }
}
