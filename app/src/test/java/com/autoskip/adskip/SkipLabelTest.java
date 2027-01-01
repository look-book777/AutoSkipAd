package com.autoskip.adskip;

public final class SkipLabelTest {
    public static void main(String[] args) {
        check("跳过广告", SkipLabel.AD);
        check("跳過廣告（3秒）", SkipLabel.AD);
        check("SKIP THIS AD", SkipLabel.AD);
        check("跳过 3", SkipLabel.GENERIC);
        check("3s Skip", SkipLabel.GENERIC);
        check("skip\u00a0(5s)", SkipLabel.GENERIC);
        check("跳过片头", SkipLabel.NONE);
        check("跳過教學", SkipLabel.NONE);
        check("Skip tutorial", SkipLabel.NONE);
        check("Skipping", SkipLabel.NONE);
        check("Skip address", SkipLabel.NONE);
        check("关闭", SkipLabel.NONE);
        check("×", SkipLabel.NONE);
        check(null, SkipLabel.NONE);
    }

    private static void check(String label, int expected) {
        int actual = SkipLabel.match(label);
        if (actual != expected) {
            throw new AssertionError(label + ": expected " + expected + ", got " + actual);
        }
    }
}
