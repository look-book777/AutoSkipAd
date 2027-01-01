package com.autoskip.adskip;

import java.util.Locale;
import java.util.regex.Pattern;

final class SkipLabel {
    static final int NONE = 0;
    static final int GENERIC = 1;
    static final int AD = 2;

    private static final String TIMER = "(?:[\\(（]?\\d{1,2}\\s*(?:s|秒)?[\\)）]?)";
    private static final String GENERIC_SKIP = "(?:跳[过過]|skip)";
    private static final String AD_SKIP = "(?:跳[过過]\\s*(?:广告|廣告)|skip\\s+(?:this\\s+)?ads?)";
    private static final Pattern AD_LABEL = withOptionalTimer(AD_SKIP);
    private static final Pattern GENERIC_LABEL = withOptionalTimer(GENERIC_SKIP);

    private SkipLabel() {}

    private static Pattern withOptionalTimer(String label) {
        return Pattern.compile("(?:" + TIMER + "\\s*)?" + label + "(?:\\s*" + TIMER + ")?");
    }

    static int match(CharSequence value) {
        if (value == null || value.length() > 40) {
            return NONE;
        }
        String label = value.toString().replace('\u00a0', ' ').trim().toLowerCase(Locale.ROOT);
        if (AD_LABEL.matcher(label).matches()) {
            return AD;
        }
        return GENERIC_LABEL.matcher(label).matches() ? GENERIC : NONE;
    }
}
