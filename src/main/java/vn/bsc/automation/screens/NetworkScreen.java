package vn.bsc.automation.screens;

import io.qameta.allure.Step;
import org.openqa.selenium.By;
import org.openqa.selenium.WebElement;
import vn.bsc.automation.core.base.BaseScreen;
import vn.bsc.automation.core.config.Platform;
import vn.bsc.automation.core.driver.DeviceActions;
import vn.bsc.automation.core.utils.Locators;

import java.util.List;
import java.util.Map;

/**
 * Menu > Hỗ trợ > "Mạng lưới" (surveyed 25/11/2026): in-app map with the branch list (Hội sở chính, Phòng giao
 * dịch ...); on first use Android asks for the LOCATION permission over it.
 */
public class NetworkScreen extends BaseScreen {

    private static final By DENY = By.xpath("//*[@text='Không cho phép' or @text='Từ chối' or @text=\"Don't allow\""
            + " or @text='Deny' or @text='KHÔNG CHO PHÉP' or @text='TỪ CHỐI']");

    @Override
    protected By anchor() {
        return Locators.a11y("Mạng lưới");
    }

    /** Package (Android: the permission controller while the location dialog is shown) / bundle id (iOS) in front. */
    public String frontPackage() {
        return DeviceActions.frontPackage();
    }

    /** Taps "Từ chối" on the location permission dialog; returns whether the dialog was shown. */
    @Step("Mạng lưới - từ chối quyền vị trí (nếu được hỏi)")
    public boolean denyLocationIfAsked() {
        if (Platform.ios()) {
            return denyLocationIos();
        }
        List<WebElement> deny = driver().findElements(DENY);
        boolean asked = !deny.isEmpty() || frontPackage().contains("permission");
        if (!deny.isEmpty()) {
            deny.get(0).click();
        }
        if (!DeviceActions.isAppInForeground()) {
            DeviceActions.activateApp();
        }
        return asked;
    }

    /**
     * iOS: the location prompt is a system alert (the session may already auto-dismiss alerts). Only an alert about
     * the LOCATION is answered - "Không cho phép" / "Don't Allow" via {@code mobile: alert}; any other alert is left
     * alone. Returns whether the location prompt was shown.
     */
    @SuppressWarnings("unchecked")
    private boolean denyLocationIos() {
        try {
            String text = Locators.nfc(driver().switchTo().alert().getText());
            if (!text.matches("(?is).*(vị trí|location).*")) {
                return false; // another system alert: not ours to answer
            }
            Object buttons = driver().executeScript("mobile: alert", Map.of("action", "getButtons"));
            String deny = buttons instanceof List<?> labels ? ((List<Object>) labels).stream().map(String::valueOf)
                    .filter(l -> l.matches("(?i)Không cho phép|Don.t Allow|Từ chối")).findFirst().orElse(null) : null;
            if (deny != null) {
                driver().executeScript("mobile: alert", Map.of("action", "accept", "buttonLabel", deny));
            } else {
                driver().executeScript("mobile: alert", Map.of("action", "dismiss"));
            }
            return true;
        } catch (RuntimeException e) {
            // no alert on screen
        }
        if (!DeviceActions.isAppInForeground()) {
            DeviceActions.activateApp();
        }
        return false;
    }
}
