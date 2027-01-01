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
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;
import android.view.Display;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;

import java.util.HashSet;
import java.util.Set;

public class SkipAdService extends AccessibilityService {
    public static final String PREFS = "ad_skip_prefs";
    public static final String KEY_ENABLED = "enabled";
    public static final String KEY_ANTI_SHAKE = "anti_shake";

    private static final String TAG = "AutoSkipAd";
    private static final long FAILURE_LOG_INTERVAL_MS = 5000L;
    private static boolean connected;

    static boolean isConnected() {
        return connected;
    }

    private static final long ACTIVE_DURATION_MS = 8000L;
    private static final long AFTER_SKIP_DURATION_MS = 1500L;
    private static final long[] SCAN_DELAYS_MS = {30L, 70L, 130L, 220L, 350L, 520L, 750L, 1050L, 1500L, 2100L, 2900L, 3900L, 5100L, 6600L};
    private static final long SCAN_THROTTLE_MS = 100L;
    private static final long CLICK_COOLDOWN_MS = 250L;
    private static final long USER_SCAN_PAUSE_MS = 450L;
    private static final long OWN_CLICK_EVENT_MS = 450L;
    private static final int MAX_CLICKS_PER_LAUNCH = 4;
    private static final int MAX_SCAN_NODES = 650;
    private static final int MAX_SCAN_DEPTH = 40;
    private static final long BOUNCE_TIMEOUT_MS = 650L;
    private static final int MAX_BOUNCES_PER_LAUNCH = 2;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Set<String> imePackages = new HashSet<>();
    private final Set<String> attemptedDestinations = new HashSet<>();
    private final Runnable scanTask = this::scanIfActive;
    private final Runnable bounceTask = () -> runSafely(this::performBounceBack);
    private final Rect actionBounds = new Rect();

    private SharedPreferences prefs;
    private PowerManager powerManager;
    private KeyguardManager keyguardManager;
    private String homePackage;
    private String foregroundPackage;
    private boolean launchedFromHome;
    private boolean adActivity;
    private long startedAt = RedirectPolicy.NO_EVENT;
    private long scanUntil;
    private long adSeenAt = RedirectPolicy.NO_EVENT;
    private long lastScanTime = RedirectPolicy.NO_EVENT;
    private long lastClickTime = RedirectPolicy.NO_EVENT;
    private long lastUserClickTime = RedirectPolicy.NO_EVENT;
    private int ownClickWindowId = -1;
    private int clickCount;
    private int scanRemaining;
    private String pendingDestination;
    private int pendingWindowId;
    private long pendingSince;
    private long lastFailureAt = RedirectPolicy.NO_EVENT;

    private static final class Candidate {
        final AccessibilityNodeInfo action;
        final Rect bounds;
        final int score;
        final boolean allowGesture;

        Candidate(AccessibilityNodeInfo action, Rect bounds, int score, boolean allowGesture) {
            this.action = action == null ? null : AccessibilityNodeInfo.obtain(action);
            this.bounds = bounds;
            this.score = score;
            this.allowGesture = allowGesture;
        }

        void recycle() {
            if (action != null) {
                action.recycle();
            }
        }
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        powerManager = (PowerManager) getSystemService(Context.POWER_SERVICE);
        keyguardManager = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
        runSafely(this::loadExcludedPackages);
        connected = true;
    }

    private void loadExcludedPackages() {
        loadHomePackage();
        imePackages.clear();
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            for (InputMethodInfo info : imm.getEnabledInputMethodList()) {
                imePackages.add(info.getPackageName());
            }
        }
    }

    private void loadHomePackage() {
        Intent intent = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ResolveInfo info = getPackageManager().resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY);
        homePackage = info == null || info.activityInfo == null ? null : info.activityInfo.packageName;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event != null && connected) {
            runSafely(() -> handleAccessibilityEvent(event));
        }
    }

    private void runSafely(Runnable callback) {
        try {
            callback.run();
        } catch (RuntimeException error) {
            long now = SystemClock.uptimeMillis();
            if (now - lastFailureAt >= FAILURE_LOG_INTERVAL_MS) {
                Log.w(TAG, "Accessibility callback failed; cleared the current session ("
                        + error.getClass().getSimpleName() + ")");
                lastFailureAt = now;
            }
            resetSession(null);
        }
    }

    private void handleAccessibilityEvent(AccessibilityEvent event) {
        if (prefs == null) {
            return;
        }
        if (!prefs.getBoolean(KEY_ENABLED, true) || !isDeviceReady()) {
            resetSession(null);
            return;
        }
        CharSequence packageName = event.getPackageName();
        if (packageName == null) {
            return;
        }
        String pkg = packageName.toString();
        long now = SystemClock.uptimeMillis();
        switch (event.getEventType()) {
            case AccessibilityEvent.TYPE_VIEW_CLICKED:
                if ((pkg.equals(foregroundPackage) || pkg.equals(pendingDestination))
                        && !isOwnClick(event, now)) {
                    lastUserClickTime = now;
                }
                break;
            case AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED:
                handleWindowChange(pkg, event.getClassName(), event.getWindowId(), now);
                break;
            case AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED:
                if (pkg.equals(foregroundPackage) && now - lastScanTime >= SCAN_THROTTLE_MS) {
                    scanIfActive();
                }
                break;
            default:
                break;
        }
    }

    private void handleWindowChange(String pkg, CharSequence windowClass, int windowId, long now) {
        if (pkg.equals(homePackage) || isIgnoredPackage(pkg)) {
            resetSession(pkg);
            return;
        }
        if (pkg.equals(foregroundPackage)) {
            if (RedirectPolicy.isAdActivity(windowClass)) {
                adActivity = true;
                adSeenAt = now;
            } else if (windowClass != null && windowClass.toString().endsWith("Activity")) {
                adActivity = false;
            }
            if (now - lastScanTime >= SCAN_THROTTLE_MS) {
                scanIfActive();
            }
            return;
        }
        if (pkg.equals(pendingDestination)) {
            pendingWindowId = windowId;
            return;
        }
        if (shouldBounce(pkg, now)) {
            pendingDestination = pkg;
            pendingWindowId = windowId;
            pendingSince = now;
            attemptedDestinations.add(pkg);
            handler.removeCallbacks(bounceTask);
            handler.postDelayed(bounceTask, 100L);
            return;
        }
        startSession(pkg, windowClass, now);
    }

    private boolean isDeviceReady() {
        return powerManager != null && powerManager.isInteractive()
                && (keyguardManager == null || !keyguardManager.isKeyguardLocked());
    }

    private void startSession(String pkg, CharSequence windowClass, long now) {
        boolean fromHome = homePackage != null && homePackage.equals(foregroundPackage);
        resetSession(pkg);
        launchedFromHome = fromHome;
        startedAt = now;
        scanUntil = now + ACTIVE_DURATION_MS;
        adActivity = RedirectPolicy.isAdActivity(windowClass);
        if (adActivity) {
            adSeenAt = now;
        }
        scanIfActive();
        for (long delay : SCAN_DELAYS_MS) {
            handler.postDelayed(scanTask, delay);
        }
    }

    private void resetSession(String pkg) {
        handler.removeCallbacks(scanTask);
        handler.removeCallbacks(bounceTask);
        foregroundPackage = pkg;
        launchedFromHome = false;
        startedAt = RedirectPolicy.NO_EVENT;
        scanUntil = 0L;
        attemptedDestinations.clear();
        pendingDestination = null;
        clickCount = 0;
        adActivity = false;
        adSeenAt = RedirectPolicy.NO_EVENT;
        lastScanTime = RedirectPolicy.NO_EVENT;
        lastClickTime = RedirectPolicy.NO_EVENT;
        lastUserClickTime = RedirectPolicy.NO_EVENT;
        ownClickWindowId = -1;
    }

    private boolean shouldBounce(String pkg, long now) {
        return prefs.getBoolean(KEY_ANTI_SHAKE, false)
                && foregroundPackage != null && !isIgnoredPackage(foregroundPackage)
                && !foregroundPackage.equals(homePackage) && now - startedAt < ACTIVE_DURATION_MS
                && now - lastUserClickTime >= RedirectPolicy.USER_CLICK_MS
                && attemptedDestinations.size() < MAX_BOUNCES_PER_LAUNCH
                && !attemptedDestinations.contains(pkg)
                && RedirectPolicy.shouldReturn(pkg, now, startedAt, adSeenAt, lastUserClickTime,
                        launchedFromHome, isSystemPackage(pkg));
    }

    private boolean isSystemPackage(String pkg) {
        try {
            ApplicationInfo info = getPackageManager().getApplicationInfo(pkg, 0);
            return (info.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
        } catch (PackageManager.NameNotFoundException | SecurityException ignored) {
            return true;
        }
    }

    private void performBounceBack() {
        String target = pendingDestination;
        if (target == null) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (!prefs.getBoolean(KEY_ENABLED, true) || !isDeviceReady()) {
            resetSession(null);
            return;
        }
        AccessibilityNodeInfo root = getRootInActiveWindow();
        boolean destinationIsActive;
        try {
            destinationIsActive = root != null && target.contentEquals(packageOf(root))
                    && (pendingWindowId < 0 || root.getWindowId() == pendingWindowId)
                    && isActiveApplicationWindow(root, false);
        } finally {
            if (root != null) {
                root.recycle();
            }
        }
        if (!prefs.getBoolean(KEY_ANTI_SHAKE, false)
                || now - lastUserClickTime < RedirectPolicy.USER_CLICK_MS
                || now - pendingSince >= BOUNCE_TIMEOUT_MS) {
            pendingDestination = null;
            if (destinationIsActive && now - lastUserClickTime >= RedirectPolicy.USER_CLICK_MS) {
                startSession(target, null, now);
            } else if (destinationIsActive) {
                resetSession(target);
            }
            return;
        }
        if (!destinationIsActive) {
            handler.postDelayed(bounceTask, 50L);
            return;
        }
        pendingDestination = null;
        if (!performGlobalAction(GLOBAL_ACTION_BACK)) {
            startSession(target, null, now);
            return;
        }
        scanUntil = Math.max(scanUntil, now + AFTER_SKIP_DURATION_MS);
        handler.postDelayed(scanTask, 250L);
        handler.postDelayed(scanTask, 600L);
    }

    private boolean isIgnoredPackage(String pkg) {
        return pkg.equals(getPackageName()) || pkg.equals("com.android.systemui") || pkg.equals("android")
                || pkg.equals("com.android.permissioncontroller") || pkg.equals("com.google.android.permissioncontroller")
                || pkg.equals("com.android.packageinstaller") || pkg.equals("com.google.android.packageinstaller")
                || imePackages.contains(pkg);
    }

    private boolean isOwnClick(AccessibilityEvent event, long now) {
        if (ownClickWindowId < 0 || event.getWindowId() != ownClickWindowId
                || now - lastClickTime > OWN_CLICK_EVENT_MS) {
            return false;
        }
        AccessibilityNodeInfo source = event.getSource();
        if (source == null) {
            return false;
        }
        try {
            Rect bounds = new Rect();
            source.getBoundsInScreen(bounds);
            boolean own = !bounds.isEmpty() && actionBounds.contains(bounds.centerX(), bounds.centerY());
            if (own) {
                ownClickWindowId = -1;
            }
            return own;
        } finally {
            source.recycle();
        }
    }

    private void scanIfActive() {
        runSafely(this::scanActiveWindow);
    }

    private void scanActiveWindow() {
        long now = SystemClock.uptimeMillis();
        if (!connected || now >= scanUntil || clickCount >= MAX_CLICKS_PER_LAUNCH
                || now - lastScanTime < SCAN_THROTTLE_MS
                || now - lastClickTime < CLICK_COOLDOWN_MS
                || now - lastUserClickTime < USER_SCAN_PAUSE_MS) {
            return;
        }
        if (!prefs.getBoolean(KEY_ENABLED, true) || !isDeviceReady()) {
            resetSession(null);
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
            Candidate candidate = findCandidate(root, null, window, 0, null);
            if (candidate == null) {
                return;
            }
            try {
                adSeenAt = candidate.score >= SkipLabel.TIMED ? now : adSeenAt;
                if (click(candidate, root.getWindowId(), now)) {
                    clickCount++;
                    scanUntil = Math.min(scanUntil, now + AFTER_SKIP_DURATION_MS);
                }
            } finally {
                candidate.recycle();
            }
        } finally {
            root.recycle();
        }
    }

    private static CharSequence packageOf(AccessibilityNodeInfo node) {
        CharSequence pkg = node.getPackageName();
        return pkg == null ? "" : pkg;
    }

    private boolean belongsToForeground(AccessibilityNodeInfo node) {
        return foregroundPackage != null && foregroundPackage.contentEquals(packageOf(node));
    }

    private Candidate findCandidate(AccessibilityNodeInfo node, AccessibilityNodeInfo target, Rect window,
                                    int depth, Candidate best) {
        if (scanRemaining <= 0 || depth > MAX_SCAN_DEPTH || !node.isVisibleToUser()
                || !belongsToForeground(node) || node.isEditable()) {
            return best;
        }
        scanRemaining--;
        if (node.isClickable()) {
            target = node;
        }
        int score = Math.max(SkipLabel.match(node.getText()), SkipLabel.match(node.getContentDescription()));
        if (SkipLabel.isAdSkipId(node.getViewIdResourceName())) {
            score = SkipLabel.AD;
        } else if (adActivity && score == SkipLabel.NONE && (SkipLabel.isCloseLabel(node.getText())
                || SkipLabel.isCloseLabel(node.getContentDescription()))) {
            score = SkipLabel.GENERIC;
        }
        if (node.isEnabled() && score > SkipLabel.NONE && (best == null || score >= best.score)) {
            Rect bounds = new Rect();
            node.getBoundsInScreen(bounds);
            if (isSmallControl(bounds, window) && (score == SkipLabel.AD || isNearCorner(bounds, window, score))) {
                Rect targetBounds = new Rect();
                if (target != null) {
                    target.getBoundsInScreen(targetBounds);
                }
                boolean canAct = target != null && target.isEnabled() && isSmallControl(targetBounds, window)
                        && targetBounds.contains(bounds.centerX(), bounds.centerY());
                boolean canTap = (score >= SkipLabel.TIMED || adActivity)
                        && isNearCorner(bounds, window, score);
                boolean improvesBest = best == null || score > best.score || (canAct && best.action == null);
                if ((canAct || canTap) && improvesBest) {
                    if (best != null) {
                        best.recycle();
                    }
                    best = new Candidate(canAct ? target : null, bounds, score, canTap);
                }
            }
        }
        if (best != null && best.score == SkipLabel.AD && best.action != null) {
            return best;
        }
        int count = node.getChildCount();
        for (int i = 0; i < count && scanRemaining > 0; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                try {
                    best = findCandidate(child, target, window, depth + 1, best);
                } finally {
                    child.recycle();
                }
            }
            if (best != null && best.score == SkipLabel.AD && best.action != null) {
                break;
            }
        }
        return best;
    }

    private static boolean isSmallControl(Rect bounds, Rect window) {
        return !bounds.isEmpty() && window.contains(bounds)
                && bounds.width() <= window.width() * 0.35f && bounds.height() <= window.height() * 0.18f;
    }

    private static boolean isNearCorner(Rect bounds, Rect window, int score) {
        float side = score >= SkipLabel.TIMED ? 0.35f : 0.25f;
        return (bounds.centerX() <= window.left + window.width() * side
                || bounds.centerX() >= window.right - window.width() * side)
                && (bounds.centerY() <= window.top + window.height() * 0.25f
                || bounds.centerY() >= window.bottom - window.height() * 0.25f);
    }

    private boolean click(Candidate candidate, int windowId, long now) {
        lastClickTime = now;
        ownClickWindowId = windowId;
        actionBounds.set(candidate.bounds);
        if (candidate.action != null) {
            candidate.action.getBoundsInScreen(actionBounds);
            if (candidate.action.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return true;
            }
            actionBounds.set(candidate.bounds);
        }
        if (candidate.allowGesture && tapActiveWindow(candidate.bounds, windowId)) {
            return true;
        }
        ownClickWindowId = -1;
        return false;
    }

    private boolean tapActiveWindow(Rect bounds, int windowId) {
        AccessibilityNodeInfo active = getRootInActiveWindow();
        if (active == null) {
            return false;
        }
        try {
            if (active.getWindowId() != windowId || !belongsToForeground(active)) {
                return false;
            }
            if (!isActiveApplicationWindow(active, true)) {
                return false;
            }
            GestureDescription.Builder gesture = new GestureDescription.Builder();
            Path path = new Path();
            path.moveTo(bounds.centerX(), bounds.centerY());
            return dispatchGesture(gesture.addStroke(
                    new GestureDescription.StrokeDescription(path, 0L, 35L)).build(), null, null);
        } finally {
            active.recycle();
        }
    }

    private static boolean isActiveApplicationWindow(AccessibilityNodeInfo root, boolean defaultDisplayOnly) {
        AccessibilityWindowInfo window = root.getWindow();
        if (window == null) {
            return false;
        }
        try {
            return window.getType() == AccessibilityWindowInfo.TYPE_APPLICATION && window.isActive()
                    && (!defaultDisplayOnly || Build.VERSION.SDK_INT < Build.VERSION_CODES.R
                        || window.getDisplayId() == Display.DEFAULT_DISPLAY);
        } finally {
            window.recycle();
        }
    }

    @Override
    public void onInterrupt() {
        resetSession(null);
    }

    @Override
    public boolean onUnbind(Intent intent) {
        connected = false;
        resetSession(null);
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        connected = false;
        resetSession(null);
        super.onDestroy();
    }
}
