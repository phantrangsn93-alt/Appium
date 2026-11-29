package vn.bsc.automation.screens;

import io.qameta.allure.Step;
import org.openqa.selenium.By;
import vn.bsc.automation.core.base.BaseScreen;
import vn.bsc.automation.core.utils.Locators;
import vn.bsc.automation.core.utils.WaitUtils;
import vn.bsc.automation.screens.components.ContentInspector;

import java.time.Duration;

/** "Biểu đồ nhiệt khối ngoại" (Tổng quan > Xem bản đồ nhiệt): exchange filters over a canvas heat map. */
public class HeatmapScreen extends BaseScreen {

    private final String title;
    private final ContentInspector inspector = new ContentInspector();

    public HeatmapScreen(String title) {
        this.title = title;
    }

    @Override
    protected By anchor() {
        return Locators.a11y(title);
    }

    /** Taps an exchange filter (Tất cả / HOSE / HNX / UPCOM); false when the filter is not on screen. */
    @Step("Bản đồ nhiệt - lọc {filter}")
    public boolean selectFilter(String filter) {
        if (!inspector.tapVisible(filter)) {
            return false;
        }
        WaitUtils.pause(Duration.ofSeconds(3)); // canvas re-draw: no UI signal to wait on
        return true;
    }

    /** Coloured share of the heat-map area (blank map ~0). */
    public double colouredRatio() {
        return inspector.colouredRatioOfWindow(0.25, 0.85);
    }
}
