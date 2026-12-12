package vn.bsc.automation.screens;

import io.qameta.allure.Step;
import vn.bsc.automation.core.driver.DeviceActions;
import org.openqa.selenium.By;
import org.openqa.selenium.Point;
import vn.bsc.automation.core.base.BaseScreen;
import vn.bsc.automation.core.utils.GestureUtils;
import vn.bsc.automation.core.utils.Locators;
import vn.bsc.automation.core.utils.UiNode;
import vn.bsc.automation.screens.components.ContentInspector;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * List screen opened by a Tổng quan section's "Xem thêm" ("Danh sách tin tức", "Danh sách tin phân tích",
 * "Lịch sự kiện"): an optional scrollable tab bar ("Tin BSC\nTab 3 trong tổng số 7") over a list of rows.
 */
public class MarketListScreen extends BaseScreen {

    private static final String TAB_MARK = "trong tổng số";

    private final String title;
    private final ContentInspector inspector = new ContentInspector();

    public MarketListScreen(String title) {
        this.title = title;
    }

    @Override
    protected By anchor() {
        return Locators.a11y(title);
    }

    /** Taps a tab; an off-screen tab is revealed by swiping the bar left. False when the tab never shows fully. */
    @Step("{this.title} - tab {tab}")
    public boolean openTab(String tab) {
        int w = DeviceActions.windowSize().getWidth();
        for (int i = 0; i < 3; i++) {
            Optional<UiNode> t = inspector.content().stream()
                    .filter(n -> n.desc().startsWith(tab + "\n") && n.desc().contains(TAB_MARK)).findFirst();
            if (t.isPresent() && t.get().x() >= 0 && t.get().x() + t.get().width() <= w + 2) {
                GestureUtils.tap(t.get());
                return true;
            }
            Optional<UiNode> bar = inspector.content().stream().filter(n -> n.desc().contains(TAB_MARK)).findFirst();
            if (bar.isEmpty()) {
                return false;
            }
            int y = bar.get().centerY();
            GestureUtils.swipe(new Point((int) (w * 0.85), y), new Point((int) (w * 0.15), y), Duration.ofMillis(400));
        }
        return false;
    }

    /** Rows under the tab bar (or under the title when the screen has no tabs), waiting up to {@code timeout}. */
    public List<UiNode> rows(Duration timeout) {
        int below = inspector.content().stream()
                .filter(n -> n.desc().contains(TAB_MARK) || n.desc().equals(title))
                .mapToInt(n -> n.y() + n.height()).max().orElse(0);
        return inspector.waitForRows(below, timeout);
    }
}
