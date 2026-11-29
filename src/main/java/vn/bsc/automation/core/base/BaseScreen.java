package vn.bsc.automation.core.base;

import io.appium.java_client.AppiumDriver;
import vn.bsc.automation.core.config.Platform;
import vn.bsc.automation.core.driver.DeviceActions;
import io.qameta.allure.Allure;
import org.openqa.selenium.By;
import org.openqa.selenium.StaleElementReferenceException;
import org.openqa.selenium.WebElement;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import vn.bsc.automation.core.config.AppConfig;
import vn.bsc.automation.core.driver.DriverManager;
import vn.bsc.automation.core.utils.GestureUtils;
import vn.bsc.automation.core.utils.Locators;
import vn.bsc.automation.core.utils.UiNode;
import vn.bsc.automation.core.utils.WaitUtils;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.function.Supplier;
import org.openqa.selenium.TimeoutException;
import vn.bsc.automation.core.utils.AllureUtils;

/**
 * Base for every screen / component object.
 * Wraps raw Appium calls with explicit waits, stale-element retry and logging so that
 * screen objects contain only locators and business actions.
 */
public abstract class BaseScreen {

    protected final Logger log = LoggerFactory.getLogger(getClass());

    protected AppiumDriver driver() {
        return DriverManager.getDriver();
    }

    /** Unique element proving this screen is displayed. */
    protected abstract By anchor();

    public boolean isDisplayed() {
        return isDisplayed(AppConfig.explicitTimeout());
    }

    public boolean isDisplayed(Duration timeout) {
        return WaitUtils.isVisible(anchor(), timeout);
    }

    /** Waits until screen is loaded; fails with a clear message otherwise. */
    @SuppressWarnings("unchecked")
    public <T extends BaseScreen> T waitUntilLoaded() {
        if (!isDisplayed()) {
            throw new AssertionError(getClass().getSimpleName() + " is not displayed (anchor: " + anchor() + ")");
        }
        return (T) this;
    }

    // ---------------------------------------------------------------- element access

    protected WebElement find(By by) {
        return WaitUtils.visible(by);
    }

    protected List<WebElement> findAll(By by) {
        return driver().findElements(by);
    }

    protected boolean isVisible(By by) {
        return WaitUtils.isVisible(by, AppConfig.shortTimeout());
    }

    protected boolean isVisible(By by, Duration timeout) {
        return WaitUtils.isVisible(by, timeout);
    }

    /**
     * Scrolls the screen until the element is visible (small screens push content below the fold).
     * Device-independent: swipes are proportional to the window size.
     */
    protected WebElement scrollTo(By by) {
        for (int i = 0; i <= 5; i++) {
            if (WaitUtils.isVisible(by, Duration.ofSeconds(i == 0 ? 2 : 1))) {
                return find(by);
            }
            GestureUtils.scrollDown();
        }
        throw new AssertionError("Element not found after scrolling: " + by);
    }

    protected boolean isVisibleWithScroll(By by) {
        try {
            scrollTo(by);
            return true;
        } catch (AssertionError e) {
            return false;
        }
    }

    // ---------------------------------------------------------------- actions

    protected void tap(By by) {
        step("Tap " + by, () -> retryOnStale(() -> {
            WebElement el;
            try {
                el = WaitUtils.clickable(by);
            } catch (TimeoutException e) {
                evidence("Không bấm được: " + by);
                throw e;
            }
            DeviceActions.tap(el);
        }));
    }

    /** Coordinate tap on the element centre - for Flutter widgets without accessibility action. */
    protected void tapCenter(By by) {
        step("Tap centre of " + by, () -> retryOnStale(() -> GestureUtils.tapCenter(find(by))));
    }

    protected void type(By by, String text) {
        step("Type into " + by, () -> retryOnStale(() -> {
            WebElement el = WaitUtils.clickable(by);
            DeviceActions.tap(el);
            if (Platform.ios()) {
                // a focused obscured Flutter field turns from TextField into SecureTextField (new element)
                el = WaitUtils.visible(by, AppConfig.shortTimeout());
            }
            DeviceActions.clear(el);
            el.sendKeys(text);
        }));
    }

    /** Returned text is NFC-normalised (app mixes NFC/NFD Vietnamese). */
    protected String getText(By by) {
        return Locators.nfc(retryOnStaleGet(() -> find(by).getText()));
    }

    /** Flutter puts visible text into content-desc rather than text. NFC-normalised. */
    protected String getDesc(By by) {
        return Locators.nfc(retryOnStaleGet(() -> find(by).getAttribute(Platform.labelAttr())));
    }

    protected String getDesc(WebElement el) {
        return Locators.nfc(el.getAttribute(Platform.labelAttr()));
    }

    protected boolean isSelected(By by) {
        return Boolean.parseBoolean(find(by).getAttribute("selected"));
    }

    /**
     * Taps a Flutter tab and waits until it reports selected=true
     * (the page transition animation finishes after the tap returns).
     */
    protected void tapTab(By tab) {
        tap(tab);
        if (!WaitUtils.condition(() -> isSelected(tab), Duration.ofSeconds(4))) {
            // a tab at the edge of a scrollable tab bar: the first tap may only scroll the bar - tap once more
            GestureUtils.tapCenter(find(tab));
            WaitUtils.condition(() -> isSelected(tab), Duration.ofSeconds(4));
        }
    }

    protected boolean isChecked(By by) {
        // iOS: Flutter maps the checked state of radios/checkboxes to the selected trait
        return Boolean.parseBoolean(find(by).getAttribute(Platform.checkedAttr()));
    }

    public void hideKeyboard() {
        DeviceActions.hideKeyboard();
    }

    public void pressBack() {
        DeviceActions.back(); // iOS: AppBar back button or edge swipe
    }

    // ---------------------------------------------------------------- helpers

    /** Screenshot + page source into the report (and target/evidence/) when an interaction fails. */
    protected void evidence(String title) {
        try {
            AllureUtils.attachScreenshot(title);
            String src = driver().getPageSource();
            Allure.addAttachment(title + " (page source)", "text/xml", src, ".xml");
            Path dir = Paths.get(System.getProperty("results.dir", "target"), "evidence");
            Files.createDirectories(dir);
            Files.writeString(dir.resolve(System.currentTimeMillis() + ".xml"), src);
        } catch (Exception ignored) {
            // evidence is best effort
        }
    }

    protected void step(String name, Runnable action) {
        log.info(name);
        Allure.step(name, action::run);
    }

    private void retryOnStale(Runnable r) {
        for (int i = 0; ; i++) {
            try {
                r.run();
                return;
            } catch (StaleElementReferenceException e) {
                if (i >= 2) {
                    throw e;
                }
            }
        }
    }

    private <T> T retryOnStaleGet(Supplier<T> s) {
        for (int i = 0; ; i++) {
            try {
                return s.get();
            } catch (StaleElementReferenceException e) {
                if (i >= 2) {
                    throw e;
                }
            }
        }
    }

    /** True when an element labelled {@code label} (any Unicode form) is on screen within {@code timeout}. */
    public boolean shows(String label, Duration timeout) {
        return isVisible(Locators.a11y(label), timeout);
    }

    /** Every text line on screen (content-desc / iOS label, else text / value), split on line breaks, in order. */
    public List<String> screenLines() {
        List<String> out = new ArrayList<>();
        for (UiNode n : UiNode.snapshot(driver().getPageSource())) {
            for (String line : n.label().split("\n")) {
                if (!line.trim().isEmpty()) {
                    out.add(line.trim());
                }
            }
        }
        return out;
    }

    /** True when a line of the screen equals {@code label} or starts with it ("label: value", "label 123"). */
    public boolean hasLine(String label) {
        return screenLines().stream().anyMatch(l -> l.equals(label) || l.startsWith(label + " ") || l.startsWith(label + ":")
                || l.startsWith(label + "\u00a0"));
    }
}
