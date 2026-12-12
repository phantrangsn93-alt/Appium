package vn.bsc.automation.screens.components;

import org.openqa.selenium.By;
import vn.bsc.automation.core.base.BaseScreen;
import vn.bsc.automation.core.utils.Locators;
import vn.bsc.automation.core.utils.UiNode;

import java.util.Comparator;
import java.util.List;
import java.time.Duration;
import vn.bsc.automation.core.utils.GestureUtils;
import vn.bsc.automation.core.utils.WaitUtils;

/**
 * The app's own numeric keypad (opened by tapping the price / quantity value on the order form):
 * <pre>
 *                                     [Đóng]
 *   7   8   9   -0.5  +0.5
 *   4   5   6   -0.1  +0.1
 *   1   2   3   -0.05 +0.05
 *   .   0   00  &lt;ref&gt; [⌫]
 * </pre>
 * Keys expose their label as content-desc; the backspace key has none (bottom-right key).
 */
public class NumericKeypad extends BaseScreen {
    private final By digitKey = Locators.a11y("5");

    @Override
    protected By anchor() {
        return digitKey;
    }

    /** Clears the current value (12 backspaces: length unknown) then types {@code value}, then closes the keypad. */
    public void enter(String value) {
        enter(value, CLEAR_TAPS);
    }

    /**
     * Clears {@code clearTaps} characters then types {@code value}, then closes the keypad. The caller passes the
     * length of the value on the form + 1 (06/12/2026: 12 blind backspaces cost ~10 s per field on iOS).
     * All keys (digits, backspace, "Đóng") are located from ONE page source and tapped by coordinates - one request
     * per key: batching them in one actions request dropped keys ("100" -> "10,010"), and finding each key again
     * cost 3-4 round trips per key on iOS. The caller reads the field back.
     */
    public void enter(String value, int clearTaps) {
        List<UiNode> nodes = UiNode.snapshot(driver().getPageSource());
        UiNode backspace = backspace(nodes);
        List<UiNode> keys = new java.util.ArrayList<>();
        for (char c : value.toCharArray()) {
            UiNode key = key(nodes, String.valueOf(c));
            if (key == null) { // unexpected layout: locate key by key (the slow, proven path)
                clear(Math.max(1, Math.min(clearTaps, CLEAR_TAPS)));
                for (char k : value.toCharArray()) {
                    tap(Locators.a11y(String.valueOf(k)));
                }
                close();
                return;
            }
            keys.add(key);
        }
        for (int i = 0; i < Math.max(1, Math.min(clearTaps, CLEAR_TAPS)); i++) {
            tapCenterOf(backspace);
        }
        keys.forEach(this::tapCenterOf);
        close(closeKey(nodes));
    }

    /** The clickable key labelled {@code label} (the lowest one: the keypad sits at the bottom); null when absent. */
    private static UiNode key(List<UiNode> nodes, String label) {
        return nodes.stream().filter(n -> label.equals(n.desc()) && n.clickable())
                .max(Comparator.comparingInt(UiNode::y)).orElse(null);
    }

    /** The keypad's "Đóng" is the LOWEST one: other "Đóng" (e.g. a sheet closed earlier) may linger in the tree. */
    private static UiNode closeKey(List<UiNode> nodes) {
        return nodes.stream().filter(n -> "Đóng".equals(n.desc())).max(Comparator.comparingInt(UiNode::y)).orElse(null);
    }

    private static final int CLEAR_TAPS = 12;

    public void clear() {
        clear(CLEAR_TAPS);
    }

    /** {@code taps} backspaces (located once: 1 page-source call). */
    private void clear(int taps) {
        UiNode backspace = backspace();
        for (int i = 0; i < taps; i++) {
            tapCenterOf(backspace);
        }
    }

    /** Closes the keypad and waits until it is gone (while closing it still hides the form's semantics). */
    public void close() {
        close(null);
    }

    /** {@code known}: the "Đóng" key from a snapshot already read (first try without reading the page again). */
    private void close(UiNode known) {
        for (int i = 0; i < 3; i++) {
            UiNode close = i == 0 && known != null ? known : closeKey(UiNode.snapshot(driver().getPageSource()));
            if (close == null) {
                return;
            }
            tapCenterOf(close);
            if (WaitUtils.waitInvisible(digitKey, Duration.ofSeconds(3))) {
                return;
            }
        }
        throw new AssertionError("Không đóng được bàn phím số");
    }

    /** Backspace = right-most key of the lowest key row (no content-desc). */
    private UiNode backspace() {
        return backspace(UiNode.snapshot(driver().getPageSource()));
    }

    private static UiNode backspace(List<UiNode> nodes) {
        int digit0Y = nodes.stream().filter(n -> "0".equals(n.desc()) && n.clickable())
                .mapToInt(UiNode::y).max().orElseThrow(() -> new AssertionError("Keypad not shown"));
        return nodes.stream()
                .filter(n -> n.clickable() && Math.abs(n.y() - digit0Y) < 20 && n.desc().isEmpty())
                .max(Comparator.comparingInt(UiNode::x))
                .orElseThrow(() -> new AssertionError("Backspace key not found"));
    }

    private void tapCenterOf(UiNode n) {
        GestureUtils.tap(n);
    }
}
