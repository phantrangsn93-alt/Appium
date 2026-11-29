package vn.bsc.automation.screens;

import io.appium.java_client.android.AndroidDriver;
import io.qameta.allure.Step;
import org.openqa.selenium.By;
import org.openqa.selenium.WebElement;
import vn.bsc.automation.core.base.BaseScreen;
import vn.bsc.automation.core.config.AppConfig;
import vn.bsc.automation.core.driver.DeviceActions;
import vn.bsc.automation.core.utils.Locators;

import java.util.List;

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

    /** Package in front (Android): the permission controller while the location dialog is shown. */
    public String frontPackage() {
        return driver() instanceof AndroidDriver a ? a.getCurrentPackage() : AppConfig.appId();
    }

    /** Taps "Từ chối" on the location permission dialog; returns whether the dialog was shown. */
    @Step("Mạng lưới - từ chối quyền vị trí (nếu được hỏi)")
    public boolean denyLocationIfAsked() {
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
}
