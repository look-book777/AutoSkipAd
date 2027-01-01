package com.autoskip.adskip;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

final class SkipLabel {
    static final int NONE = 0;
    static final int GENERIC = 1;
    static final int TIMED = 2;
    static final int AD = 3;

    private static final String TIMER = "\\d{1,2}\\s*(?:seconds?|secs?|s|秒)?";
    private static final String GENERIC_SKIP = "(?:跳[过過]|skip)";
    private static final String AD_SKIP = "(?:跳[过過]\\s*(?:广告|廣告)|(?:close|skip)\\s+(?:this\\s+)?ads?|关[闭閉]广告|關閉廣告)";
    private static final Pattern AD_LABEL = withOptionalTimer(AD_SKIP);
    private static final Pattern TIMED_LABEL = withOptionalTimer(GENERIC_SKIP);
    private static final Pattern PLAIN_LABEL = Pattern.compile(GENERIC_SKIP);
    private static final Pattern CLOSE_LABEL = Pattern.compile("(?:关[闭閉]|關閉|close|[x×✕✖✘])");
    private static final Pattern WORD_BOUNDARY = Pattern.compile("([a-z0-9])([A-Z])");
    private static final Pattern AD_VIEW_ID = Pattern.compile(
            "(?:(?:tt|ksad|gdt|baidu|tanx|mbridge|pangle|admob|splashad|ad)_)?"
                    + "(?:(?:splash|app_open)_)?"
                    + "(?:(?:btn|view|text|layout|tv|iv)_)?"
                    + "(?:skip_(?:ad|splash)(?:_(?:btn|button|view|text|layout|tv|iv))?"
                    + "|(?:ad|splash)_skip(?:_(?:btn|button|view|text|layout|tv|iv))?"
                    + "|skip_(?:btn|button|view|text|layout|tv|iv)|skip"
                    + "|(?:ad|splash)_close(?:_(?:btn|button|view|text|layout|tv|iv))?)");
    private static final Pattern AD_WORD = Pattern.compile("(?:^|_)(?:ad|splash|splashad|app_open|tt|ksad|gdt|baidu|tanx|mbridge|pangle|admob)(?:_|$)");

    private SkipLabel() {}

    private static Pattern withOptionalTimer(String label) {
        String separator = "\\s*[:|·,，/\\-]?\\s*";
        String timer = "(?:\\(" + TIMER + "\\)|" + TIMER + ")";
        return Pattern.compile("(?:(?:" + timer + "\\s*[后後]?" + separator + ")" + label
                + "|" + label + separator + "(?:in\\s+)?" + timer + "|" + label + ")");
    }

    static int match(CharSequence value) {
        String label = normalize(value);
        if (AD_LABEL.matcher(label).matches()) {
            return AD;
        }
        if (PLAIN_LABEL.matcher(label).matches()) {
            return GENERIC;
        }
        return TIMED_LABEL.matcher(label).matches() ? TIMED : NONE;
    }

    static boolean isCloseLabel(CharSequence value) {
        return CLOSE_LABEL.matcher(normalize(value)).matches();
    }

    static boolean isAdSkipId(String qualifiedId) {
        if (qualifiedId == null) {
            return false;
        }
        int separator = qualifiedId.lastIndexOf('/');
        String name = WORD_BOUNDARY.matcher(qualifiedId.substring(separator + 1)).replaceAll("$1_$2")
                .toLowerCase(Locale.ROOT);
        return AD_WORD.matcher(name).find() && AD_VIEW_ID.matcher(name).matches();
    }

    private static String normalize(CharSequence value) {
        if (value == null || value.length() > 64) {
            return "";
        }
        return Normalizer.normalize(value, Normalizer.Form.NFKC)
                .trim().toLowerCase(Locale.ROOT);
    }
}
