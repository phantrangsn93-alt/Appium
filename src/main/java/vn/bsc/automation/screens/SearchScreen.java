package vn.bsc.automation.screens;

import io.qameta.allure.Step;
import org.openqa.selenium.By;
import vn.bsc.automation.core.base.BaseScreen;
import vn.bsc.automation.core.utils.GestureUtils;
import vn.bsc.automation.core.utils.Locators;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.openqa.selenium.WebElement;
import vn.bsc.automation.core.driver.DeviceActions;
import vn.bsc.automation.core.utils.UiNode;
import vn.bsc.automation.core.utils.WaitUtils;
import vn.bsc.automation.screens.components.ContentInspector;

/** "Tìm kiếm": global search with categories Chứng khoán / Tin tức / Chức năng. */
public class SearchScreen extends BaseScreen {

    public static final String[] CATEGORIES = {"Chứng khoán", "Tin tức", "Chức năng"};

    private final By input = Locators.editText(0);

    @Override
    protected By anchor() {
        return Locators.a11y("Chức năng");
    }

    private static By stockResult(String symbol) {
        return Locators.xpath("//android.view.View[starts-with(@content-desc,'" + symbol + "\n') and contains(@content-desc,'|')]");
    }

    @Step("Tìm kiếm: {keyword}")
    public SearchScreen search(String keyword) {
        type(input, keyword);
        return this;
    }

    public boolean isStockResultVisible(String symbol) {
        return isVisible(stockResult(symbol), Duration.ofSeconds(10));
    }

    public String getStockResultText(String symbol) {
        return getDesc(stockResult(symbol));
    }

    /** Taps a stock result ("MÃ\n | SÀN\nTên") and returns its detail screen. */
    @Step("Mở chi tiết mã {symbol}")
    public StockDetailScreen openStock(String symbol) {
        hideKeyboard();
        if (!isStockResultVisible(symbol)) {
            openCategory("Chứng khoán"); // the screen keeps the group used last (e.g. Tin tức): stock rows are under Chứng khoán
        }
        tap(stockResult(symbol));
        return new StockDetailScreen().waitUntilLoaded();
    }

    @Step("Tìm kiếm - nhóm {category}")
    public SearchScreen openCategory(String category) {
        if (!new ContentInspector().tapVisible(category)) {
            throw new AssertionError("Không thấy nhóm " + category);
        }
        return this;
    }

    /** Clears the box and types a new keyword. */
    @Step("Tìm kiếm: {keyword} (xoá từ khoá cũ)")
    public SearchScreen searchFresh(String keyword) {
        WebElement el = find(input);
        DeviceActions.tap(el);
        DeviceActions.clear(el);
        el.sendKeys(keyword);
        String now = find(input).getText();
        if (now != null && !Locators.nfc(now).equals(Locators.nfc(keyword))
                && DriverManagerAccess.driver() instanceof io.appium.java_client.android.AndroidDriver android) {
            // clear() leaves the previous keyword in this Flutter field on Android (17/12/2026): native DEL keys
            DeviceActions.tap(find(input));
            for (int i = 0; i < now.length() + 2; i++) {
                android.pressKey(new io.appium.java_client.android.nativekey.KeyEvent(
                        io.appium.java_client.android.nativekey.AndroidKey.DEL));
            }
            find(input).sendKeys(keyword); // element input: Vietnamese letters (W3C key events cannot type them)
        }
        return this;
    }

    /** Driver access for the Android-only branch above. */
    private static final class DriverManagerAccess {
        static org.openqa.selenium.WebDriver driver() {
            return vn.bsc.automation.core.driver.DriverManager.getDriver();
        }
    }

    /**
     * Labels of the results listed under the category chips, waiting up to {@code timeout} for at least one.
     * Empty list = no result.
     */
    public List<String> results(Duration timeout) {
        ContentInspector ci = new ContentInspector();
        List<String> out = new ArrayList<>();
        WaitUtils.condition(() -> {
            out.clear();
            List<UiNode> nodes = ci.content();
            int chipsBottom = nodes.stream().filter(n -> Arrays.asList(CATEGORIES).contains(n.desc()))
                    .mapToInt(n -> n.y() + n.height()).max().orElse(0);
            nodes.stream().filter(n -> n.clickable() && n.y() >= chipsBottom
                            && !Arrays.asList(CATEGORIES).contains(n.desc()) && !n.desc().startsWith("Tìm kiếm"))
                    .map(UiNode::desc).forEach(out::add);
            return !out.isEmpty();
        }, timeout);
        return out;
    }

    /** Taps the first result whose label contains {@code text} (Chức năng results open the function itself). */
    @Step("Tìm kiếm - mở kết quả \"{text}\"")
    public void openResult(String text) {
        hideKeyboard();
        ContentInspector ci = new ContentInspector();
        UiNode hit = ci.content().stream()
                .filter(n -> n.clickable() && n.desc().contains(text) && !Arrays.asList(CATEGORIES).contains(n.desc()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Không có kết quả \"" + text + "\" để bấm"));
        GestureUtils.tap(hit);
    }
}
