package vn.bsc.automation.screens.components;

import org.openqa.selenium.By;
import org.openqa.selenium.WebElement;
import vn.bsc.automation.core.base.BaseScreen;
import vn.bsc.automation.core.utils.Locators;
import vn.bsc.automation.core.utils.WaitUtils;

import java.time.Duration;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Generic Flutter modal dialog of the app, e.g.
 * <pre>
 *   [Thông báo]                                   (optional title)
 *   Số lượng không thể bỏ trống hoặc phải lớn hơn 0
 *   [Đóng]   |   [Không] [Có]
 * </pre>
 * While a modal is open Flutter hides the semantics of the page below and adds a
 * barrier node with content-desc "Bỏ qua" - used as anchor.
 */
public class AlertDialog extends BaseScreen {

    public static final String BTN_CLOSE = "Đóng";
    public static final String BTN_YES = "Có";
    public static final String BTN_NO = "Không";
    private static final String TITLE = "Thông báo";

    /** Any non-button View with text: the modal hides the semantics of the page below it. */
    private final By textNodes = Locators.xpath("//android.view.View[string-length(@content-desc)>0]");
    private static final String BARRIER = "Bỏ qua";
    /** Either the modal barrier or one of the standard dialog buttons (some dialogs have no barrier node). */
    /**
     * A real dialog = one of its BUTTONS ("Đóng", "Có", "Không", "Bỏ qua") is shown. Matching any node with these
     * labels gave false positives (e.g. the numeric keypad's "Đóng" key + any header Button).
     */
    private final By anyDialogMarker = Locators.classWithDescAny("android.widget.Button", "Bỏ qua", BTN_CLOSE, BTN_YES, BTN_NO);

    @Override
    protected By anchor() {
        return anyDialogMarker;
    }

    private static By button(String label) {
        return Locators.classWithDesc("android.widget.Button", label);
    }

    public boolean isShown(Duration timeout) {
        return WaitUtils.isVisible(anyDialogMarker, timeout);
    }

    /** Message text (title "Thông báo" excluded). */
    public String getMessage() {
        // the dialog may re-render while it is read (18/12/2026: StaleElementReference right after a sub-account
        // switch): read it again from a fresh lookup
        for (int attempt = 1; ; attempt++) {
            try {
                List<WebElement> nodes = findAll(textNodes);
                return nodes.stream()
                        .map(this::getDesc)
                        .filter(t -> !TITLE.equals(t) && !BARRIER.equals(t))
                        .collect(Collectors.joining("\n"))
                        .trim();
            } catch (org.openqa.selenium.StaleElementReferenceException e) {
                if (attempt >= 3) {
                    return "";
                }
                WaitUtils.pause(java.time.Duration.ofMillis(300));
            }
        }
    }

    /**
     * A button of the dialog that is ALREADY shown (callers check {@link #isShown} first): its buttons render with it,
     * so 1 s is enough. The default 5 s cost 5 s for every absent button (e.g. LoginFlow trying Đóng / Không / Để sau
     * / Bỏ qua: ~15 s per popup).
     */
    public boolean hasButton(String label) {
        return WaitUtils.isVisible(button(label), Duration.ofSeconds(1));
    }

    public void tapButton(String label) {
        tap(button(label));
        WaitUtils.waitInvisible(button(label), Duration.ofSeconds(5));
    }

    public void close() {
        tapButton(BTN_CLOSE);
    }
}
