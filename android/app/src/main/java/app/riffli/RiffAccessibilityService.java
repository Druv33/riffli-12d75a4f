package app.riffli;

import android.accessibilityservice.AccessibilityService;
import android.os.Bundle;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayList;
import java.util.List;

/** Reads visible chat text only on demand (when the user taps the bubble). Never sends anything. */
public class RiffAccessibilityService extends AccessibilityService {
    public static RiffAccessibilityService instance;
    public static String lastPackage = "";

    @Override protected void onServiceConnected() { instance = this; }
    @Override public void onDestroy() { instance = null; super.onDestroy(); }
    @Override public void onInterrupt() {}

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e.getPackageName() != null && !e.getPackageName().toString().equals(getPackageName()))
            lastPackage = e.getPackageName().toString();
    }

    /** Last ~20 visible text lines of the chat app window. */
    public String readVisibleChat() {
        AccessibilityNodeInfo root = null;
        for (android.view.accessibility.AccessibilityWindowInfo w : getWindows()) {
            AccessibilityNodeInfo r = w.getRoot();
            if (r != null && r.getPackageName() != null && !r.getPackageName().toString().equals(getPackageName())
                    && w.getType() == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION) { root = r; break; }
        }
        if (root == null) root = getRootInActiveWindow();
        if (root == null) return "";
        List<String> lines = new ArrayList<>();
        collect(root, lines);
        int from = Math.max(0, lines.size() - 20);
        return String.join("\n", lines.subList(from, lines.size()));
    }

    private void collect(AccessibilityNodeInfo n, List<String> out) {
        if (n == null) return;
        if (n.isPassword() || n.isEditable()) return;
        CharSequence t = n.getText();
        if (t != null && t.toString().trim().length() > 0 && t.length() < 600) out.add(t.toString().trim());
        for (int i = 0; i < n.getChildCount(); i++) collect(n.getChild(i), out);
    }

    /** Puts the chosen reply into the chat's message box. The user presses Send themselves. */
    public boolean insertIntoMessageBox(String text) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        AccessibilityNodeInfo box = root == null ? null : findEditable(root);
        if (box == null) return false;
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        box.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
        return box.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
    }

    private AccessibilityNodeInfo findEditable(AccessibilityNodeInfo n) {
        if (n == null) return null;
        if (n.isEditable() && !n.isPassword()) return n;
        for (int i = 0; i < n.getChildCount(); i++) { AccessibilityNodeInfo f = findEditable(n.getChild(i)); if (f != null) return f; }
        return null;
    }
}
