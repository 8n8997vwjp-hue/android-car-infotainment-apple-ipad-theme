package com.glasshome.launcher;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;

/**
 * Only used for Drive mode: asks Android to put the current app (Google Maps) into split screen,
 * the same as long-pressing the Recents button. Reads nothing on screen.
 */
public class DriveAccess extends AccessibilityService {
    static DriveAccess instance;

    @Override protected void onServiceConnected() { instance = this; }
    @Override public boolean onUnbind(android.content.Intent i) { instance = null; return super.onUnbind(i); }
    @Override public void onAccessibilityEvent(AccessibilityEvent e) {}
    @Override public void onInterrupt() {}

    static boolean toggleSplit() {
        return instance != null && instance.performGlobalAction(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN);
    }
}
