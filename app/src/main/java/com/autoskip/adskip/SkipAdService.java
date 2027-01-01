package com.autoskip.adskip;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;

import java.util.HashSet;
import java.util.Set;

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
    private static final long USER_SCAN_PAUSE_MS = 450L;
    private static final int MAX_SCAN_NODES = 500;
    private static final int MAX_SCAN_DEPTH = 40;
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
    private int scanRemaining;
    private boolean sawSkipControl;
    private String bouncedPackage;
    private String pendingBouncePackage;
    private long bouncedAt;
    private int bounceCount;
    private boolean bouncePending;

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
            resetSession(null);
            return;
        }
        long now = SystemClock.uptimeMillis();
        int type = event.getEventType();
        if (type == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            lastUserClickTime = now;
            return;
        }
        if (!isDeviceReady()) {
            resetSession(null);
            return;
        }
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            CharSequence pkgChars = event.getPackageName();
            if (pkgChars == null) {
                return;
            }
            String pkg = pkgChars.toString();
            if (pkg.equals(homePackage) || isIgnoredPackage(pkg)) {
                resetSession(pkg);
                return;
            }
            if (pkg.equals(foregroundPackage)) {
                if (now < activeUntil && now - lastScanTime >= SCAN_THROTTLE_MS) {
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
            if (foregroundPackage != null && event.getPackageName() != null
                    && foregroundPackage.contentEquals(event.getPackageName())
                    && now < activeUntil && now - lastScanTime >= SCAN_THROTTLE_MS) {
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
            return false;
        }
    }

    private void startSession(String pkg, long now) {
        cancelPendingTasks();
        foregroundPackage = pkg;
        activeUntil = now + ACTIVE_DURATION_MS;
        clickCount = 0;
        bounceCount = 0;
        sawSkipControl = false;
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
        sawSkipControl = false;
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
        if (!sawSkipControl || !prefs.getBoolean(KEY_ANTI_SHAKE, false)) {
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
        if (!prefs.getBoolean(KEY_ENABLED, true) || !prefs.getBoolean(KEY_ANTI_SHAKE, false)
                || !isDeviceReady() || now >= activeUntil || now - bouncedAt > 1500L
                || now - lastUserClickTime < USER_CLICK_EXEMPT_MS) {
            clearBounceState();
            return;
        }
        String activePkg = null;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root != null && root.getPackageName() != null) {
            activePkg = root.getPackageName().toString();
        }
        if (root != null) {
            root.recycle();
        }
        if (target.equals(activePkg)) {
            clearBounceState();
            if (!performGlobalAction(GLOBAL_ACTION_BACK)) {
                startSession(target, now);
                return;
            }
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
        if (prefs == null || !prefs.getBoolean(KEY_ENABLED, true) || !isDeviceReady()) {
            resetSession(null);
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (now >= activeUntil || clickCount >= MAX_CLICKS_PER_LAUNCH
                || now - lastClickTime < CLICK_COOLDOWN_MS
                || now - lastUserClickTime < USER_SCAN_PAUSE_MS) {
            return;
        }
        lastScanTime = now;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) {
            return;
        }
        try {
            if (!belongsToForeground(root)) {
                return;
            }
            Rect window = new Rect();
            root.getBoundsInScreen(window);
            if (window.isEmpty()) {
                return;
            }
            scanRemaining = MAX_SCAN_NODES;
            if (clickSkipControl(root, null, window, 0)) {
                lastClickTime = now;
                clickCount++;
                activeUntil = Math.min(activeUntil, now + AFTER_SKIP_DURATION_MS);
                if (clickCount >= MAX_CLICKS_PER_LAUNCH) {
                    handler.removeCallbacks(scanTask);
                }
            }
        } finally {
            root.recycle();
        }
    }

    private boolean belongsToForeground(AccessibilityNodeInfo node) {
        CharSequence pkg = node.getPackageName();
        return foregroundPackage != null && pkg != null && foregroundPackage.contentEquals(pkg);
    }

    private boolean clickSkipControl(AccessibilityNodeInfo node, AccessibilityNodeInfo clickTarget,
                                     Rect window, int depth) {
        if (scanRemaining <= 0 || depth > MAX_SCAN_DEPTH) {
            return false;
        }
        scanRemaining--;
        if (!node.isVisibleToUser() || !belongsToForeground(node) || node.isEditable()) {
            return false;
        }
        if (node.isClickable()) {
            clickTarget = node;
        }
        if (clickTarget != null && clickTarget.isEnabled()) {
            int label = Math.max(SkipLabel.match(node.getText()), SkipLabel.match(node.getContentDescription()));
            if (label != SkipLabel.NONE) {
                Rect bounds = new Rect();
                clickTarget.getBoundsInScreen(bounds);
                boolean smallControl = !bounds.isEmpty() && window.contains(bounds)
                        && bounds.width() <= window.width() * 0.35f
                        && bounds.height() <= window.height() * 0.18f;
                boolean nearCorner = (bounds.centerX() <= window.left + window.width() * 0.25f
                        || bounds.centerX() >= window.right - window.width() * 0.25f)
                        && (bounds.centerY() <= window.top + window.height() * 0.25f
                        || bounds.centerY() >= window.bottom - window.height() * 0.25f);
                if (smallControl && (label == SkipLabel.AD || nearCorner)) {
                    sawSkipControl = true;
                    if (clickTarget.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        return true;
                    }
                }
            }
        }
        for (int i = 0; i < node.getChildCount() && scanRemaining > 0; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                try {
                    if (clickSkipControl(child, clickTarget, window, depth + 1)) {
                        return true;
                    }
                } finally {
                    child.recycle();
                }
            }
        }
        return false;
    }

    @Override
    public void onInterrupt() {
        resetSession(null);
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
