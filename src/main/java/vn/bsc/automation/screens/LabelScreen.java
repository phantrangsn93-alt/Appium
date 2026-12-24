package vn.bsc.automation.screens;

import org.openqa.selenium.By;
import org.openqa.selenium.Keys;
import org.openqa.selenium.interactions.Actions;
import vn.bsc.automation.core.driver.DeviceActions;
import vn.bsc.automation.core.utils.GestureUtils;
import vn.bsc.automation.core.utils.Locators;
import vn.bsc.automation.core.utils.UiNode;
import vn.bsc.automation.core.utils.WaitUtils;
import vn.bsc.automation.screens.components.AlertDialog;
import vn.bsc.automation.screens.fund.FundScreen;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * Generic screen identified by a label (title / first line), with the snapshot helpers of {@link FundScreen}:
 * read lines, tap by label, read the message of the app's dialog ("&lt;message&gt;" + "Đóng"), type into a field.
 * For the small read-only / validation checks of "Testcase mặc định APP" (17/12/2026).
 */
public class LabelScreen extends FundScreen {

    private final String anchorLabel;

    public LabelScreen(String anchorLabel) {
        this.anchorLabel = anchorLabel;
    }

    @Override
    protected By anchor() {
        return Locators.descStartsWith(anchorLabel);
    }

    public List<UiNode> all() {
        return nodes();
    }

    public Optional<UiNode> find(String firstLine) {
        return nodeByFirstLine(firstLine);
    }

    public Optional<UiNode> findStarting(String prefix) {
        return nodeStartingWith(prefix);
    }

    public UiNode await(String firstLine, Duration timeout) {
        return waitFirstLine(firstLine, timeout);
    }

    public void tap(UiNode n) {
        tapNode(n);
    }

    public void tapLabel(String firstLine) {
        tapNode(waitFirstLine(firstLine, LOAD));
    }

    public void tapXY(int x, int y) {
        GestureUtils.tap(x, y);
    }

    /** All label lines of the screen (multi-line labels split, "|" separators dropped). */
    public List<String> allLines() {
        return nodes().stream().flatMap(n -> lines(n).stream()).toList();
    }

    public static List<String> linesOf(UiNode n) {
        return lines(n);
    }

    /** Message of the app dialog shown within {@code timeout} (closed with "Đóng"), empty when none. */
    public static Optional<String> dialogMessage(Duration timeout) {
        AlertDialog d = new AlertDialog();
        if (!d.isShown(timeout)) {
            return Optional.empty();
        }
        String msg = d.getMessage();
        if (d.hasButton(AlertDialog.BTN_CLOSE)) {
            d.close();
        }
        return Optional.ofNullable(msg).map(String::trim);
    }

    /** Coordinate tap on a field node, delete its content, type {@code text} (key events), hide the keyboard. */
    public void typeInto(UiNode field, String text) {
        GestureUtils.tap(field);
        WaitUtils.condition(DeviceActions::isKeyboardShown, Duration.ofSeconds(3));
        String old = field.text() == null ? "" : field.text();
        int deletes = old.length() + 4;
        if (driver() instanceof io.appium.java_client.android.AndroidDriver android) {
            // W3C BACK_SPACE key actions do not delete in this app on Android (17/12/2026): native DEL key
            for (int i = 0; i < deletes; i++) {
                android.pressKey(new io.appium.java_client.android.nativekey.KeyEvent(
                        io.appium.java_client.android.nativekey.AndroidKey.DEL));
            }
            new Actions(driver()).sendKeys(text).perform();
        } else {
            Actions keys = new Actions(driver());
            for (int i = 0; i < deletes; i++) {
                keys.sendKeys(Keys.BACK_SPACE);
            }
            keys.sendKeys(text).perform();
        }
        DeviceActions.hideKeyboard();
    }
}
