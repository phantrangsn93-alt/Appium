package vn.bsc.automation.screens;

import org.openqa.selenium.By;
import vn.bsc.automation.core.base.BaseScreen;
import vn.bsc.automation.core.driver.DeviceActions;
import vn.bsc.automation.core.utils.Locators;
import vn.bsc.automation.core.utils.WaitUtils;
import vn.bsc.automation.screens.components.ContentInspector;

import java.time.Duration;

/**
 * Full-screen technical chart (TradingView in a WebView) opened by the expand icon of a stock's intraday chart
 * (surveyed 29/11/2026): drawing tools on the left, "BSI · 1D · HOSE", price, candles and a "Volume" pane,
 * "Phạm vi Ngày" at the bottom. No AppBar: the way back is the round "←" at the bottom-right
 * ({@link DeviceActions#back()} handles it).
 */
public class TechnicalChartScreen extends BaseScreen {

    @Override
    protected By anchor() {
        return Locators.a11y("Volume");
    }

    /** Coloured share of the candle area once drawn (blank plot ~0). */
    public double candlesRatio() {
        WaitUtils.pause(Duration.ofSeconds(3)); // WebView chart: no UI signal to wait on
        return new ContentInspector().colouredRatioOfWindow(0.12, 0.62);
    }

    public void close() {
        DeviceActions.back();
    }
}
