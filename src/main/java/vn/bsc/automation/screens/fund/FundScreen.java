package vn.bsc.automation.screens.fund;

import vn.bsc.automation.core.base.BaseScreen;
import vn.bsc.automation.core.driver.DeviceActions;
import vn.bsc.automation.core.utils.GestureUtils;
import vn.bsc.automation.core.utils.Locators;
import vn.bsc.automation.core.utils.UiNode;
import vn.bsc.automation.core.utils.WaitUtils;

import java.time.Duration;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Common helpers of the CCQ module (Menu > Chứng chỉ quỹ, surveyed on iPhone 16/12/2026). Flutter exposes most
 * rows as multi-line labels ("Phương thức thanh toán\nTài khoản chứng khoán"), so screens work on one page-source
 * snapshot and match labels by their lines (NFC).
 */
public abstract class FundScreen extends BaseScreen {

    protected static final Duration LOAD = Duration.ofSeconds(20);

    /**
     * {@code iosPoints} (survey on iPhone 16 Pro: 402 points wide) in the device's unit: iOS points stay as they are,
     * Android pixels scale with the screen width (1080 px -> x2.69). Every coordinate threshold of the CCQ screens
     * goes through it (18/12/2026: the CCQ tests failed on Android because "y &lt; 120" meant points).
     */
    public static int pt(int iosPoints) {
        return (int) Math.round(iosPoints * DeviceActions.windowSize().getWidth() / 402.0);
    }

    protected List<UiNode> nodes() {
        return UiNode.snapshot(driver().getPageSource());
    }

    /**
     * Lines of a node label without blanks and "|" separators: an order row reads
     * "DFVN-FIX\n|\nMua\n100,000 \n₫\nNgày giao dịch: ...\nĐang xử lý" (16/12/2026 - the "|" made every row unreadable).
     */
    protected static List<String> lines(UiNode n) {
        // zero-width spaces: dropdown values read "\u200bT\u200bấ\u200bt..." (17/12/2026)
        return Arrays.stream(Locators.nfc(n.label()).replace("\u200b", "").split("\n")).map(String::trim)
                .filter(s -> !s.isEmpty() && !s.matches("[|│¦]+")).toList();
    }

    protected static String firstLine(UiNode n) {
        List<String> l = lines(n);
        return l.isEmpty() ? "" : l.get(0);
    }

    /** Smallest node matching the predicate (the most specific widget, not its container). */
    protected Optional<UiNode> node(Predicate<UiNode> p) {
        return nodes().stream().filter(p).min(Comparator.comparingInt(n -> n.width() * n.height()));
    }

    protected Optional<UiNode> nodeByFirstLine(String first) {
        String f = Locators.nfc(first);
        return node(n -> firstLine(n).equals(f));
    }

    protected Optional<UiNode> nodeStartingWith(String prefix) {
        String f = Locators.nfc(prefix);
        return node(n -> firstLine(n).startsWith(f));
    }

    protected UiNode waitNode(Predicate<UiNode> p, Duration timeout, String what) {
        UiNode[] found = {null};
        WaitUtils.condition(() -> {
            found[0] = node(p).orElse(null);
            return found[0] != null;
        }, timeout);
        if (found[0] == null) {
            evidence("Không thấy: " + what);
            throw new AssertionError("Không thấy " + what);
        }
        return found[0];
    }

    protected UiNode waitFirstLine(String first, Duration timeout) {
        String f = Locators.nfc(first);
        return waitNode(n -> firstLine(n).equals(f), timeout, "\"" + first + "\"");
    }

    protected void tapNode(UiNode n) {
        step("Tap \"" + firstLine(n) + "\"", () -> GestureUtils.tap(n));
    }

    /** Second line of a "Label\nValue" row, e.g. "Phương thức thanh toán" -> "Tài khoản chứng khoán". */
    protected Optional<String> rowValue(String label) {
        return nodeByFirstLine(label).map(FundScreen::lines).filter(l -> l.size() > 1).map(l -> l.get(1));
    }

    /**
     * Value of a two-column row (dialogs / result screens): the node on the same line as the label node, to its right.
     */
    protected Optional<String> columnValue(String label) {
        List<UiNode> all = nodes();
        String f = Locators.nfc(label);
        Optional<UiNode> key = all.stream().filter(n -> firstLine(n).equals(f) && lines(n).size() == 1)
                .min(Comparator.comparingInt(n -> n.width() * n.height()));
        if (key.isEmpty()) {
            return Optional.empty();
        }
        UiNode k = key.get();
        return all.stream()
                .filter(n -> n != k && n.x() > k.x() + k.width() / 2 && Math.abs(n.y() - k.y()) <= pt(6) && n.height() < pt(80))
                .min(Comparator.comparingInt(UiNode::x))
                .map(n -> String.join(" ", lines(n)).replace(" ₫", "").trim());
    }

    /**
     * Hides the keyboard and takes the focus off the field by tapping a neutral label: Flutter applies some field
     * values only on focus loss (CCQ: the "Đặt lệnh - Mua ..." label). iOS numeric keyboards have no done key.
     */
    protected void closeKeyboard(String neutralLabel) {
        DeviceActions.hideKeyboard();
        nodeByFirstLine(neutralLabel).ifPresent(GestureUtils::tap);
        WaitUtils.condition(() -> !DeviceActions.isKeyboardShown(), Duration.ofSeconds(3));
    }

    /** "1,040,336" / "100,000 ₫" -> 1040336. */
    public static long amountOf(String s) {
        String digits = s.replaceAll("[^0-9]", "");
        if (digits.isEmpty()) {
            throw new IllegalArgumentException("Không có số trong \"" + s + "\"");
        }
        return Long.parseLong(digits);
    }
}
