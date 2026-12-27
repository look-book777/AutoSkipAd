package com.autoskip.adskip;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

public class SkipAdService extends AccessibilityService {
    public static final String PREFS = "ad_skip_prefs";
    public static final String KEY_ENABLED = "enabled";
    public static final String KEY_ANTI_SHAKE = "anti_shake";

    private static final long ACTIVE_DURATION_MS = 8000L;
    private static final long AFTER_SKIP_DURATION_MS = 1500L;
    private static final long[] SCAN_DELAYS_MS = {30L, 70L, 130L, 220L, 350L, 520L, 750L, 1050L, 1500L, 2100L, 2900L, 3900L, 5100L, 6600L};
    private static final long SCAN_THROTTLE_MS = 50L;
    private static final long CLICK_COOLDOWN_MS = 200L;
    private static final int MAX_CLICKS_PER_LAUNCH = 4;
    private static final long BOUNCE_DELAY_MS = 120L;
    private static final long BOUNCE_SUPPRESS_MS = 2500L;
    private static final int MAX_BOUNCES_PER_LAUNCH = 2;
    private static final long USER_CLICK_EXEMPT_MS = 1500L;
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final String[] SKIP_EXCLUDES = {"片头", "片尾", "教程", "引导", "动画"};
    private static final Set<String> IGNORED_BOUNCE_PACKAGES = new HashSet<>();

    static {
        IGNORED_BOUNCE_PACKAGES.add("com.android.permissioncontroller");
        IGNORED_BOUNCE_PACKAGES.add("com.google.android.permissioncontroller");
        IGNORED_BOUNCE_PACKAGES.add("com.android.packageinstaller");
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Set<String> imePackages = new HashSet<>();
    private final Set<String> systemPackages = new HashSet<>();
    private final Set<String> nonSystemPackages = new HashSet<>();
    private final Runnable scanTask = new Runnable() {
        @Override
        public void run() {
            scanIfActive();
        }
    };
    private final Runnable bounceTask = new Runnable() {
        @Override
        public void run() {
            performBounceBack();
        }
    };

    private SharedPreferences prefs;
    private PowerManager powerManager;
    private KeyguardManager keyguardManager;
    private String homePackage;
    private String foregroundPackage;
    private long activeUntil;
    private long lastScanTime;
    private long lastClickTime;
    private long lastUserClickTime;
    private int clickCount;
    private boolean gestureInFlight;
    private String bouncedPackage;
    private String pendingBouncePackage;
    private long bouncedAt;
    private int bounceCount;
    private boolean bouncePending;

    private static class Candidate {
        final AccessibilityNodeInfo node;
        final Rect bounds;
        final int priority;

        Candidate(AccessibilityNodeInfo node, Rect bounds, int priority) {
            this.node = node;
            this.bounds = bounds;
            this.priority = priority;
        }
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        loadImePackages();
        loadHomePackage();
    }

    private void loadImePackages() {
        imePackages.clear();
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            for (InputMethodInfo info : imm.getEnabledInputMethodList()) {
                imePackages.add(info.getPackageName());
            }
        }
    }

    private void loadHomePackage() {
        try {
            Intent intent = new Intent(Intent.ACTION_MAIN);
            intent.addCategory(Intent.CATEGORY_HOME);
            ResolveInfo info = getPackageManager().resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY);
            if (info != null && info.activityInfo != null) {
                homePackage = info.activityInfo.packageName;
            }
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) {
            return;
        }
        if (prefs == null) {
            prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        }
        if (!prefs.getBoolean(KEY_ENABLED, true)) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        int type = event.getEventType();
        if (type == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            lastUserClickTime = now;
            return;
        }
        if (!isDeviceReady()) {
            if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                resetSession(null);
            }
            return;
        }
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            CharSequence pkgChars = event.getPackageName();
            if (pkgChars == null) {
                return;
            }
            String pkg = pkgChars.toString();
            if (isIgnoredPackage(pkg)) {
                return;
            }
            if (pkg.equals(homePackage)) {
                resetSession(pkg);
                return;
            }
            if (pkg.equals(foregroundPackage)) {
                if (now < activeUntil && !gestureInFlight && now - lastScanTime >= SCAN_THROTTLE_MS) {
                    scanIfActive();
                }
                return;
            }
            if (bouncePending && pkg.equals(bouncedPackage)) {
                return;
            }
            if (shouldBounce(pkg, now)) {
                bounceBack(pkg, now);
                return;
            }
            startSession(pkg, now);
            return;
        }
        if (type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            if (now < activeUntil && !gestureInFlight && now - lastScanTime >= SCAN_THROTTLE_MS) {
                scanIfActive();
            }
        }
    }

    private boolean isDeviceReady() {
        try {
            if (powerManager == null) {
                powerManager = (PowerManager) getSystemService(Context.POWER_SERVICE);
            }
            if (keyguardManager == null) {
                keyguardManager = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
            }
            if (powerManager != null && !powerManager.isInteractive()) {
                return false;
            }
            return keyguardManager == null || !keyguardManager.isKeyguardLocked();
        } catch (Exception ignored) {
            return true;
        }
    }

    private void startSession(String pkg, long now) {
        cancelPendingTasks();
        foregroundPackage = pkg;
        activeUntil = now + ACTIVE_DURATION_MS;
        clickCount = 0;
        bounceCount = 0;
        lastScanTime = 0L;
        lastClickTime = 0L;
        bouncedPackage = null;
        bouncePending = false;
        pendingBouncePackage = null;
        scanIfActive();
        for (long delay : SCAN_DELAYS_MS) {
            handler.postDelayed(scanTask, delay);
        }
    }

    private void resetSession(String pkg) {
        cancelPendingTasks();
        foregroundPackage = pkg;
        activeUntil = 0L;
        clickCount = 0;
        bounceCount = 0;
        bouncedPackage = null;
        bouncePending = false;
        pendingBouncePackage = null;
    }

    private void cancelPendingTasks() {
        handler.removeCallbacks(scanTask);
        handler.removeCallbacks(bounceTask);
    }

    private void clearBounceState() {
        bouncePending = false;
        pendingBouncePackage = null;
    }

    private boolean shouldBounce(String pkg, long now) {
        if (!prefs.getBoolean(KEY_ANTI_SHAKE, true)) {
            return false;
        }
        if (bounceCount >= MAX_BOUNCES_PER_LAUNCH) {
            return false;
        }
        if (now - lastUserClickTime < USER_CLICK_EXEMPT_MS) {
            return false;
        }
        if (foregroundPackage == null || foregroundPackage.equals(homePackage)) {
            return false;
        }
        if (now >= activeUntil) {
            return false;
        }
        if (pkg.equals(bouncedPackage) && now - bouncedAt <= BOUNCE_SUPPRESS_MS) {
            return false;
        }
        return !isSystemOrProtectedPackage(pkg);
    }

    private boolean isSystemOrProtectedPackage(String pkg) {
        if (IGNORED_BOUNCE_PACKAGES.contains(pkg)) {
            return true;
        }
        if (systemPackages.contains(pkg)) {
            return true;
        }
        if (nonSystemPackages.contains(pkg)) {
            return false;
        }
        try {
            ApplicationInfo info = getPackageManager().getApplicationInfo(pkg, 0);
            boolean system = (info.flags & ApplicationInfo.FLAG_SYSTEM) != 0
                    || (info.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0;
            if (system) {
                systemPackages.add(pkg);
            } else {
                nonSystemPackages.add(pkg);
            }
            return system;
        } catch (Exception ignored) {
            return true;
        }
    }

    private void bounceBack(String pkg, long now) {
        if (!isDeviceReady()) {
            return;
        }
        bounceCount++;
        bouncedPackage = pkg;
        pendingBouncePackage = pkg;
        bouncedAt = now;
        bouncePending = true;
        handler.removeCallbacks(bounceTask);
        handler.postDelayed(bounceTask, BOUNCE_DELAY_MS);
    }

    private void performBounceBack() {
        String target = pendingBouncePackage;
        if (target == null) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (!prefs.getBoolean(KEY_ANTI_SHAKE, true) || !isDeviceReady() || now - bouncedAt > 1500L) {
            clearBounceState();
            return;
        }
        String activePkg = null;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root != null && root.getPackageName() != null) {
            activePkg = root.getPackageName().toString();
        }
        if (target.equals(activePkg)) {
            clearBounceState();
            performGlobalAction(GLOBAL_ACTION_BACK);
            if (activeUntil - now < 2000L) {
                activeUntil = now + 2000L;
                handler.postDelayed(scanTask, 250L);
                handler.postDelayed(scanTask, 600L);
                handler.postDelayed(scanTask, 1200L);
            }
            return;
        }
        handler.postDelayed(bounceTask, 50L);
    }

    private boolean isIgnoredPackage(String pkg) {
        return pkg.equals(getPackageName()) || pkg.equals("com.android.systemui")
                || pkg.equals("android") || IGNORED_BOUNCE_PACKAGES.contains(pkg)
                || imePackages.contains(pkg);
    }

    private void scanIfActive() {
        if (prefs == null || !prefs.getBoolean(KEY_ENABLED, true)) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (now >= activeUntil || gestureInFlight || clickCount >= MAX_CLICKS_PER_LAUNCH) {
            return;
        }
        if (now - lastClickTime < CLICK_COOLDOWN_MS || !isDeviceReady()) {
            return;
        }
        lastScanTime = now;
        Candidate candidate = findCandidate();
        if (candidate != null) {
            click(candidate);
        }
    }

    private Candidate findCandidate() {
        Candidate best = null;
        AccessibilityNodeInfo activeRoot = getRootInActiveWindow();
        int activeWindowId = -1;
        if (matchesForeground(activeRoot)) {
            activeWindowId = activeRoot.getWindowId();
            best = searchNode(activeRoot, 0, best);
            if (best != null && best.priority >= 2) {
                return best;
            }
        }
        try {
            List<AccessibilityWindowInfo> windows = getWindows();
            if (windows != null) {
                for (AccessibilityWindowInfo window : windows) {
                    if (window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) {
                        continue;
                    }
                    if (window.getId() == activeWindowId) {
                        continue;
                    }
                    AccessibilityNodeInfo root = window.getRoot();
                    if (!matchesForeground(root)) {
                        continue;
                    }
                    best = searchNode(root, 0, best);
                    if (best != null && best.priority >= 2) {
                        break;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return best;
    }

    private boolean matchesForeground(AccessibilityNodeInfo root) {
        if (root == null || foregroundPackage == null) {
            return false;
        }
        CharSequence pkg = root.getPackageName();
        return pkg != null && pkg.toString().equals(foregroundPackage);
    }

    private Candidate searchNode(AccessibilityNodeInfo node, int depth, Candidate best) {
        if (node == null || depth > 40) {
            return best;
        }
        CharSequence pkg = node.getPackageName();
        if (pkg != null && pkg.toString().equals(getPackageName())) {
            return best;
        }
        if (node.isVisibleToUser()) {
            int priority = Math.max(matchOne(node.getText()), matchOne(node.getContentDescription()));
            if (priority > 0) {
                Rect bounds = new Rect();
                node.getBoundsInScreen(bounds);
                int screenW = getResources().getDisplayMetrics().widthPixels;
                int screenH = getResources().getDisplayMetrics().heightPixels;
                boolean sizeOk = priority >= 2
                        || (bounds.width() <= screenW * 0.3f && bounds.height() <= screenH * 0.12f);
                if (bounds.width() > 0 && bounds.height() > 0 && sizeOk) {
                    if (best == null || priority > best.priority) {
                        best = new Candidate(node, bounds, priority);
                    }
                    if (best.priority >= 2) {
                        return best;
                    }
                }
            }
        }
        int childCount = node.getChildCount();
        for (int i = 0; i < childCount; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) {
                continue;
            }
            best = searchNode(child, depth + 1, best);
            if (best != null && best.priority >= 2) {
                return best;
            }
        }
        return best;
    }

    private int matchOne(CharSequence chars) {
        if (chars == null) {
            return 0;
        }
        String text = chars.toString().trim();
        if (text.isEmpty() || text.length() > 16) {
            return 0;
        }
        String compact = WHITESPACE.matcher(text).replaceAll("");
        if (compact.isEmpty()) {
            return 0;
        }
        if (compact.contains("跳过") || compact.contains("跳過")) {
            for (String word : SKIP_EXCLUDES) {
                if (text.contains(word)) {
                    return 0;
                }
            }
            return 2;
        }
        if (compact.equals("关闭") || compact.equals("關閉")) {
            return 1;
        }
        char first = text.charAt(0);
        if (first == 's' || first == 'S' || first == 'c' || first == 'C'
                || first == 'x' || first == 'X' || first == '×'
                || first == '✕' || first == '✖' || first == '✘') {
            String lower = compact.toLowerCase(Locale.ROOT);
            if (lower.startsWith("skip")) {
                return 2;
            }
            if (compact.equals("close")) {
                return 1;
            }
            if (compact.equals("x") || compact.equals("×") || compact.equals("✕")
                    || compact.equals("✖") || compact.equals("✘")) {
                return 1;
            }
        }
        return 0;
    }

    private void click(Candidate candidate) {
        lastClickTime = SystemClock.uptimeMillis();
        clickCount++;
        if (candidate.priority >= 2) {
            activeUntil = Math.min(activeUntil, SystemClock.uptimeMillis() + AFTER_SKIP_DURATION_MS);
        }
        Path path = new Path();
        path.moveTo(candidate.bounds.centerX(), candidate.bounds.centerY());
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0L, 35L))
                .build();
        gestureInFlight = true;
        boolean dispatched = false;
        try {
            dispatched = dispatchGesture(gesture, new GestureResultCallback() {
                @Override
                public void onCompleted(GestureDescription gestureDescription) {
                    gestureInFlight = false;
                }

                @Override
                public void onCancelled(GestureDescription gestureDescription) {
                    gestureInFlight = false;
                    fallbackClick(candidate.node);
                }
            }, handler);
        } catch (Exception ignored) {
        }
        if (!dispatched) {
            gestureInFlight = false;
            fallbackClick(candidate.node);
        }
    }

    private void fallbackClick(AccessibilityNodeInfo node) {
        AccessibilityNodeInfo current = node;
        for (int i = 0; i < 6 && current != null; i++) {
            if (current.isClickable()) {
                current.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                return;
            }
            current = current.getParent();
        }
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
