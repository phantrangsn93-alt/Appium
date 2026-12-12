package vn.bsc.automation.screens.components;

import io.qameta.allure.Step;
import org.openqa.selenium.By;
import org.openqa.selenium.WebElement;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import vn.bsc.automation.core.config.AppConfig;
import vn.bsc.automation.core.driver.DeviceActions;
import vn.bsc.automation.core.driver.DriverManager;
import vn.bsc.automation.core.config.Platform;
import vn.bsc.automation.core.utils.AllureUtils;
import vn.bsc.automation.core.utils.Locators;
import vn.bsc.automation.core.utils.WaitUtils;

import java.time.Duration;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A web page the app opens OUTSIDE its own screens.
 * <ul>
 *   <li>Android (surveyed 25/11/2026): the system "Mở bằng" chooser (Chrome / iCheck / Zalo) and Chrome - a normal
 *   tab with an address bar, or a Custom Tab without one (BSC Mtrader). The chooser is answered with Chrome ONCE
 *   ("Nhớ lựa chọn của tôi" is never ticked).</li>
 *   <li>iOS: Safari (another app in front: {@code mobile: activeAppInfo}) or an in-app browser
 *   (SFSafariViewController / WKWebView: the app stays in front and shows a web view). An "Mở trong …?" prompt is
 *   answered with "Mở".</li>
 * </ul>
 */
public final class ExternalBrowser {

    private static final Logger LOG = LoggerFactory.getLogger(ExternalBrowser.class);

    public static final String CHROME = "com.android.chrome";
    public static final String SAFARI = "com.apple.mobilesafari";
    private static final By CHOOSER = By.xpath("//*[@text='Mở bằng' or @text='Open with']");
    private static final By CHROME_OPTION = By.xpath("//*[@text='Chrome']");
    private static final By URL_BAR = By.id("com.android.chrome:id/url_bar");
    /** iOS "Mở trong 'X'?" / "Open in 'X'?" prompt button. */
    private static final By IOS_OPEN = Locators.descMatchesAny("Mở", "Open");
    /** iOS in-app browser close button. */
    private static final By IOS_DONE = Locators.descMatchesAny("Xong", "Done", "Đóng", "Close");
    /** Safari / SFSafariViewController address bar. */
    private static final By IOS_ADDRESS_BAR =
            io.appium.java_client.AppiumBy.iOSNsPredicateString("name IN {'URL', 'Address', 'TabBarItemTitle'}");
    /** Safari / SFSafariViewController address: element named URL / Address / TabBarItemTitle with a value. */
    private static final Pattern IOS_ADDRESS = Pattern.compile(
            "<XCUIElementType\\w+[^>]*?(?:value=\"([^\"]{3,})\"[^>]*?name=\"(?:URL|Address|TabBarItemTitle)\""
                    + "|name=\"(?:URL|Address|TabBarItemTitle)\"[^>]*?value=\"([^\"]{3,})\")");

    /**
     * What was opened: left the app, in the expected browser (Chrome / Safari or the iOS in-app browser), the address
     * (or a note when there is none), an error page, the package / bundle id in front.
     */
    public record Page(boolean leftApp, boolean inBrowser, String url, boolean errorPage, String packageName) {
    }

    private ExternalBrowser() {
    }

    /** Waits for the app to hand over, answers the chooser / open prompt and waits for the page to render. */
    @Step("Mở trang web bên ngoài app")
    public static Page awaitPage(String label) {
        return Platform.ios() ? awaitPageIos(label) : awaitPageAndroid(label);
    }

    private static Page awaitPageAndroid(String label) {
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
        return new Page(left, inChrome, url, errorPage(), frontPackage());
    }

    private static Page awaitPageIos(String label) {
        // Safari takes the front, or the app presents an in-app browser over itself
        WaitUtils.condition(() -> !ownAppInFront() || iosWebViewShown() || iosOpenPrompt(), Duration.ofSeconds(10));
        if (iosOpenPrompt()) {
            AllureUtils.attachScreenshot(label + " - hỏi mở bằng ứng dụng khác");
            List<WebElement> open = DriverManager.getDriver().findElements(IOS_OPEN);
            if (!open.isEmpty()) {
                open.get(0).click();
            }
            WaitUtils.condition(() -> !ownAppInFront() || iosWebViewShown(), Duration.ofSeconds(10));
        }
        boolean left = !ownAppInFront();
        boolean browser = WaitUtils.condition(() -> SAFARI.equals(frontPackage()) || iosWebViewShown(), Duration.ofSeconds(5));
        String url = "";
        if (browser) {
            WaitUtils.condition(() -> !iosAddress().isBlank() || webPageRendered(), Duration.ofSeconds(15));
            WaitUtils.pause(Duration.ofSeconds(3)); // page renders
            String address = iosAddress();
            url = !address.isBlank() ? address
                    : webPageRendered() ? "(trình duyệt trong app - trang đã hiển thị)" : "";
        }
        return new Page(left, browser, url, errorPage(), frontPackage());
    }

    /** Back to the app under test without touching the page (iOS in-app browser: its "Xong" / "Done"). */
    public static void backToApp() {
        DeviceActions.activateApp();
        WaitUtils.condition(DeviceActions::isAppInForeground, Duration.ofSeconds(5));
        closeInAppBrowser();
    }

    /**
     * iOS: an in-app browser (BSC Mtrader, 06/12/2026) stays presented over the app after activateApp - close it
     * with its "Xong", only when its address bar is shown (never a "Xong" of the app's own screens). No-op elsewhere.
     */
    public static void closeInAppBrowser() {
        if (!Platform.ios() || !DriverManager.hasDriver()) {
            return;
        }
        String address = iosAddress(); // ONE page source when nothing is open (runs before every menu test)
        for (int i = 0; i < 2 && !address.isBlank(); i++) {
            WebElement done = doneNextToAddressBar();
            LOG.info("Trình duyệt trong app đang mở ({}) - đóng bằng Xong: {}", address, done != null);
            if (done == null) {
                break;
            }
            // element click() did not close the in-app browser (06/12/2026) -> tap its centre by coordinates
            vn.bsc.automation.core.utils.GestureUtils.tapCenter(done);
            String[] now = {address};
            WaitUtils.condition(() -> (now[0] = iosAddress()).isBlank(), Duration.ofSeconds(3));
            address = now[0];
        }
    }

    /**
     * The browser's "Xong" / "Done": on the same row as its address bar (|dy| &lt; 60 pt). A "Xong" / "Đóng" of the
     * app's screens underneath is never chosen. Null when none.
     */
    private static WebElement doneNextToAddressBar() {
        List<WebElement> bar = DriverManager.getDriver().findElements(IOS_ADDRESS_BAR);
        if (bar.isEmpty()) {
            return null;
        }
        int barY = bar.get(0).getRect().getY();
        return DriverManager.getDriver().findElements(IOS_DONE).stream()
                .filter(e -> Math.abs(e.getRect().getY() - barY) < 60)
                .findFirst().orElse(null);
    }

    private static String frontPackage() {
        return DeviceActions.frontPackage();
    }

    private static boolean ownAppInFront() {
        return AppConfig.appId().equals(frontPackage());
    }

    /**
     * The system "Mở trong 'X'?" alert shown OVER the app. Not the "Mở trong ứng dụng Zalo – MỞ" banner a web page
     * shows inside Safari: tapping that would leave for Zalo (06/12/2026 iOS run).
     */
    private static boolean iosOpenPrompt() {
        if (!ownAppInFront()) {
            return false;
        }
        String src = Locators.nfc(DriverManager.getDriver().getPageSource());
        return src.contains("XCUIElementTypeAlert") && (src.contains("Mở trong") || src.contains("Open in"));
    }

    private static boolean iosWebViewShown() {
        return DriverManager.getDriver().getPageSource().contains("XCUIElementTypeWebView");
    }

    private static String iosAddress() {
        Matcher m = IOS_ADDRESS.matcher(DriverManager.getDriver().getPageSource());
        if (!m.find()) {
            return "";
        }
        String v = m.group(1) != null ? m.group(1) : m.group(2);
        // Safari prefixes the host with U+200E (left-to-right mark), raw or as an XML entity; decode &amp; etc.
        return v.replace("&#8206;", "").replace("\u200E", "").replace("&amp;", "&").replace("&quot;", "\"")
                .replace("&lt;", "<").replace("&gt;", ">").trim();
    }

    private static String urlBar() {
        List<WebElement> bar = DriverManager.getDriver().findElements(URL_BAR);
        return bar.isEmpty() ? "" : bar.get(0).getText().trim();
    }

    private static boolean webPageRendered() {
        String src = DriverManager.getDriver().getPageSource();
        if (Platform.ios()) { // text inside the web view
            int web = src.indexOf("XCUIElementTypeWebView");
            return web >= 0 && src.substring(web).matches("(?s).*(?:label|value)=\"[^\"]{3,}\".*");
        }
        int web = src.indexOf("android.webkit.WebView");
        return web >= 0 && src.substring(web).matches("(?s).*text=\"[^\"]{3,}\".*");
    }

    private static boolean errorPage() {
        String src = DriverManager.getDriver().getPageSource();
        return src.contains("ERR_") || src.contains("Không thể truy cập trang web")
                || src.contains("This site can") || src.contains("Webpage not available")
                || src.contains("Safari cannot open") || src.contains("Safari không thể mở")
                || src.contains("Safari Can’t Open") || src.contains("Safari can't open");
    }
}
