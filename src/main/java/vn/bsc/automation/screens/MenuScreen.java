package vn.bsc.automation.screens;

import io.qameta.allure.Step;
import vn.bsc.automation.core.driver.DeviceActions;
import org.openqa.selenium.By;
import org.openqa.selenium.Rectangle;
import org.openqa.selenium.WebElement;
import vn.bsc.automation.core.base.BaseScreen;
import vn.bsc.automation.core.config.Platform;
import vn.bsc.automation.core.utils.GestureUtils;
import vn.bsc.automation.core.utils.Locators;
import vn.bsc.automation.screens.components.AlertDialog;

import java.util.Comparator;
import java.time.Duration;
import java.util.Arrays;
import java.util.Optional;
import org.openqa.selenium.Dimension;
import vn.bsc.automation.core.utils.WaitUtils;
import vn.bsc.automation.screens.components.ActionSheet;

/** Hamburger menu: profile + logout icon + feature groups. */
public class MenuScreen extends BaseScreen {

    public static final String[] ITEMS = {
            "Giao dịch tiền", "Giao dịch chứng khoán", "Tiện ích", "Quản lý tài khoản",
            "Bảo mật", "Cài đặt", "Hỗ trợ", "Ý kiến đóng góp", "Thông tin phần mềm", "Chứng chỉ quỹ", "BSC Mtrader"
    };

    private final By titleBar = Locators.classWithDesc("android.widget.Button", "Menu");
    private final By descLessImages = Locators.xpath("//android.widget.ImageView[@clickable='true' and not(@content-desc)]"
            + " | //android.widget.ImageView[@clickable='true' and @content-desc='']");

    @Override
    protected By anchor() {
        return titleBar;
    }

    /** Guest mode: big "Đăng nhập" button at the top of the menu. */
    @Step("Chạm vào nút Đăng nhập (Menu)")
    public void tapLogin() {
        tap(Locators.classWithDesc("android.widget.Button", "Đăng nhập"));
    }

    public boolean isItemVisible(String item) {
        return isVisibleWithScroll(Locators.a11y(item));
    }

    /** True when any child row of the group is shown (groups are accordions: one tap expands, next collapses). */
    public boolean isGroupExpanded(MenuItem.Group group) {
        String[] children = Arrays.stream(MenuItem.values())
                .filter(i -> i.group == group).map(i -> i.label).toArray(String[]::new);
        return isVisible(Locators.descMatchesAny(children), Duration.ofMillis(800));
    }

    /** Expands a group (no-op when already expanded) - e.g. to check a row that must never be tapped. */
    @Step("Menu > mở nhóm {group}")
    public void expand(MenuItem.Group group) {
        for (int i = 0; i < 2 && !isGroupExpanded(group); i++) {
            By header = scrollFullyIntoView(Locators.a11y(group.label));
            waitUntilStill(header); // a tap while the list still glides is ignored
            tap(header);
            // the accordion animates: wait for a child row before going on (else re-tap once)
            WaitUtils.condition(() -> isGroupExpanded(group), Duration.ofSeconds(3));
        }
    }

    /**
     * Opens a menu entry: expands its group if needed, scrolls it fully into view and taps it.
     * Returns nothing - callers continue with the screen object matching {@link MenuItem#kind}
     * ({@link ActionSheet} for SHEET, {@link TransactionFormScreen} /
     * {@link MenuTargetScreen} for SCREEN).
     */
    @Step("Menu > {item}")
    public void open(MenuItem item) {
        if (item.group != null) {
            expand(item.group);
        }
        By target = scrollFullyIntoView(Locators.a11y(item.label));
        waitUntilStill(target); // a tap during the expand animation is ignored by Flutter
        tap(target);
    }

    /** Waits until the element stops moving (two consecutive reads 300 ms apart give the same position). */
    private void waitUntilStill(By by) {
        Rectangle[] last = {null};
        WaitUtils.condition(() -> {
            Rectangle now = find(by).getRect();
            boolean still = now.equals(last[0]);
            last[0] = now;
            return still;
        }, Duration.ofSeconds(5));
    }

    /**
     * Scrolls until the element is visible AND its centre lies in the upper 85% of the window: a menu row cut by
     * the bottom edge reports its centre under the Android navigation bar, where a tap presses system HOME.
     */
    private By scrollFullyIntoView(By by) {
        Dimension win = DeviceActions.windowSize();
        // down first, then up (a previous screen may have left the menu scrolled to its end); at the end of the list
        // a row may stay low: accept it when its centre is above the Android navigation bar area (92%)
        // iOS has no navigation bar - only the home indicator (bottom ~4%)
        double endLimit = Platform.ios() ? 0.95 : 0.92;
        for (boolean down : new boolean[]{true, false}) {
            Integer previousY = null;
            for (int i = 0; i < 6; i++) {
                if (isVisible(by, Duration.ofSeconds(1))) {
                    Rectangle r = find(by).getRect();
                    int centre = r.getY() + r.getHeight() / 2;
                    if (centre < win.getHeight() * 0.85) {
                        return by;
                    }
                    // end of the list: the row did not move after a scroll. Compared by the row's position, not the
                    // page source: on iOS the source changes after every scroll (06/12/2026: "BSC Mtrader" was never
                    // accepted and the menu was scrolled down and up 12 times)
                    if (previousY != null && Math.abs(previousY - r.getY()) < 5 && centre < win.getHeight() * endLimit) {
                        return by;
                    }
                    previousY = r.getY();
                } else {
                    previousY = null;
                }
                if (down) {
                    GestureUtils.scrollDown();
                } else {
                    GestureUtils.scrollUp();
                }
            }
        }
        throw new AssertionError("Menu entry not reachable: " + by);
    }

    public boolean showsProfile(String username) {
        return isVisible(Locators.descContains(username));
    }

    /** The "X" icon is drawn at the right end of the title bar (no own semantics node). */
    @Step("Đóng menu")
    public void close() {
        Rectangle r = find(titleBar).getRect();
        // X icon sits half a bar-height from the right edge (relative -> works on any density)
        GestureUtils.tap(r.getX() + r.getWidth() - r.getHeight() / 2, r.getY() + r.getHeight() / 2);
    }

    /**
     * Logout icon has no content-desc: it is the description-less ImageView on the profile row
     * (right-most clickable image directly below the title bar).
     */
    private WebElement logoutIcon() {
        Rectangle title = find(titleBar).getRect();
        int titleBottom = title.getY() + title.getHeight();
        int rowLimit = titleBottom + 3 * title.getHeight(); // relative to title height -> density independent
        return findAll(descLessImages).stream()
                .filter(e -> e.getRect().getY() > titleBottom && e.getRect().getY() < rowLimit)
                .max(Comparator.comparingInt(e -> e.getRect().getX()))
                .orElseThrow(() -> new AssertionError("Logout icon not found on menu"));
    }

    @Step("Bấm icon Đăng xuất")
    public AlertDialog tapLogout() {
        GestureUtils.tapCenter(logoutIcon());
        return new AlertDialog().waitUntilLoaded();
    }

    /** "Version x.y.z" row shown after tapping "Thông tin phần mềm" (waits up to 5 s); empty when absent. */
    public Optional<String> versionText() {
        String[] found = {null};
        WaitUtils.condition(() -> {
            found[0] = screenLines().stream().filter(l -> l.matches("Version\\s+\\d+\\.\\d+(\\.\\d+)+.*"))
                    .findFirst().orElse(null);
            return found[0] != null;
        }, Duration.ofSeconds(5));
        return Optional.ofNullable(found[0]);
    }
}
