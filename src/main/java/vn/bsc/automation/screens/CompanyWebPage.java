package vn.bsc.automation.screens;

import io.qameta.allure.Step;
import org.openqa.selenium.By;
import vn.bsc.automation.core.base.BaseScreen;
import vn.bsc.automation.core.driver.DeviceActions;
import vn.bsc.automation.core.utils.GestureUtils;
import vn.bsc.automation.core.utils.Locators;
import vn.bsc.automation.core.utils.WaitUtils;
import vn.bsc.automation.screens.components.ExternalBrowser;

import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * "Chi tiết mã chứng khoán" on bsc.com.vn, opened by the (i) next to the symbol of a stock detail (surveyed
 * 29/11/2026 on iOS: in-app browser with "Xong"): TỔNG QUAN / TÀI CHÍNH / KỸ THUẬT / TIN TỨC / BIỂU ĐỒ GIÁ,
 * PHÂN TÍCH CƠ BẢN, PHÂN TÍCH KỸ THUẬT (Bán mạnh ... Mua mạnh), CƠ CẤU CỔ ĐÔNG, LỊCH SỬ GIAO DỊCH,
 * CỔ PHIẾU CÙNG NGÀNH. Android may route it through the "Mở bằng" chooser / Chrome.
 */
public class CompanyWebPage extends BaseScreen {

    private static final By DONE = Locators.a11y("Xong");
    private final String title;

    public CompanyWebPage(String title) {
        this.title = title;
    }

    @Override
    protected By anchor() {
        return Locators.descContains(title);
    }

    /** Waits for the page (answers the Android chooser with Chrome if it shows); true once the title is read. */
    public boolean awaitLoaded(Duration timeout) {
        if (!DeviceActions.isAppInForeground()) {
            ExternalBrowser.awaitPage(title);
        }
        return WaitUtils.condition(() -> screenLines().stream().anyMatch(l -> l.contains(title)), timeout);
    }

    /** Scrolls the page down to collect its labels (the page is long). */
    public Set<String> collectLines(int screens) {
        Set<String> out = new LinkedHashSet<>(screenLines());
        for (int i = 0; i < screens; i++) {
            GestureUtils.scrollDown();
            out.addAll(screenLines());
        }
        return out;
    }

    @Step("Đóng trang Chi tiết mã chứng khoán")
    public void close() {
        if (!isVisible(DONE, Duration.ofSeconds(1)) && DeviceActions.isAppInForeground()) {
            GestureUtils.scrollUp(); // iOS hides the browser bar ("Xong") once the page is scrolled down
        }
        if (isVisible(DONE, Duration.ofSeconds(2))) {
            tap(DONE); // iOS in-app browser
        } else if (!DeviceActions.isAppInForeground()) {
            ExternalBrowser.backToApp();
        } else {
            pressBack();
        }
    }
}
