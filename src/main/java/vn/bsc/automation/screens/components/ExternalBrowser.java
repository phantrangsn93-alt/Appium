package vn.bsc.automation.screens.components;

import io.appium.java_client.android.AndroidDriver;
import io.qameta.allure.Step;
import org.openqa.selenium.By;
import org.openqa.selenium.WebElement;
import vn.bsc.automation.core.config.AppConfig;
import vn.bsc.automation.core.driver.DeviceActions;
import vn.bsc.automation.core.driver.DriverManager;
import vn.bsc.automation.core.utils.AllureUtils;
import vn.bsc.automation.core.utils.WaitUtils;

import java.time.Duration;
import java.util.List;

/**
 * A web page the app opens OUTSIDE itself (Android, surveyed 25/11/2026): the system "Mở bằng" chooser
 * (Chrome / iCheck / Zalo) and Chrome - a normal tab with an address bar, or a Custom Tab without one (BSC Mtrader).
 * The chooser is answered with Chrome ONCE ("Nhớ lựa chọn của tôi" is never ticked).
 */
public final class ExternalBrowser {

    public static final String CHROME = "com.android.chrome";
    private static final By CHOOSER = By.xpath("//*[@text='Mở bằng' or @text='Open with']");
    private static final By CHROME_OPTION = By.xpath("//*[@text='Chrome']");
    private static final By URL_BAR = By.id("com.android.chrome:id/url_bar");

    /** What was opened: left the app, in Chrome, the address (or a Custom Tab note), an error page, the package. */
    public record Page(boolean leftApp, boolean inChrome, String url, boolean errorPage, String packageName) {
    }

    private ExternalBrowser() {
    }

    /** Waits for the app to hand over, answers the chooser with Chrome and waits for the page to render. */
    @Step("Mở trang web bên ngoài app")
    public static Page awaitPage(String label) {
        boolean left = WaitUtils.condition(() -> !DeviceActions.isAppInForeground(), Duration.ofSeconds(10));
        if (WaitUtils.isVisible(CHOOSER, Duration.ofSeconds(3))) {
            AllureUtils.attachScreenshot(label + " - hộp Mở bằng");
            DriverManager.getDriver().findElement(CHROME_OPTION).click();
        }
        boolean inChrome = WaitUtils.condition(() -> CHROME.equals(frontPackage()), Duration.ofSeconds(10));
        String url = "";
        if (inChrome) {
            // a normal tab shows the address; a Custom Tab has none -> a rendered WebView is the proof
            WaitUtils.condition(() -> !urlBar().isBlank() || webPageRendered(), Duration.ofSeconds(15));
            WaitUtils.pause(Duration.ofSeconds(3)); // page renders
            url = !urlBar().isBlank() ? urlBar() : webPageRendered() ? "(Chrome Custom Tab - trang đã hiển thị)" : "";
        }
        String src = DriverManager.getDriver().getPageSource();
        boolean error = src.contains("ERR_") || src.contains("Không thể truy cập trang web")
                || src.contains("This site can") || src.contains("Webpage not available");
        return new Page(left, inChrome, url, error, frontPackage());
    }

    /** Back to the app under test without touching the browser. */
    public static void backToApp() {
        DeviceActions.activateApp();
        WaitUtils.condition(DeviceActions::isAppInForeground, Duration.ofSeconds(5));
    }

    private static String frontPackage() {
        return DriverManager.getDriver() instanceof AndroidDriver a ? a.getCurrentPackage() : AppConfig.appId();
    }

    private static String urlBar() {
        List<WebElement> bar = DriverManager.getDriver().findElements(URL_BAR);
        return bar.isEmpty() ? "" : bar.get(0).getText().trim();
    }

    private static boolean webPageRendered() {
        String src = DriverManager.getDriver().getPageSource();
        int web = src.indexOf("android.webkit.WebView");
        return web >= 0 && src.substring(web).matches("(?s).*text=\"[^\"]{3,}\".*");
    }
}
