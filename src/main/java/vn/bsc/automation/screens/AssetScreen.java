package vn.bsc.automation.screens;

import org.openqa.selenium.By;
import vn.bsc.automation.core.base.BaseScreen;
import vn.bsc.automation.core.utils.Locators;
import vn.bsc.automation.core.utils.UiNode;

import java.util.List;

/** "Tài sản" - NAV, performance, asset breakdown. */
public class AssetScreen extends BaseScreen {

    public static final String[] BREAKDOWN_ITEMS = {"Tiền tại BSC", "Phải thu", "Chứng khoán", "Phải trả", "Thặng dư ký quỹ"};
    public static final String[] PERIODS = {"1M", "3M", "6M", "1Y", "YTD"};

    private final By summary = Locators.descStartsWith("Giá trị tài sản ròng");

    @Override
    protected By anchor() {
        return summary;
    }

    public String getSummaryText() {
        return getDesc(summary);
    }

    public boolean isBreakdownItemVisible(String item) {
        return isVisible(Locators.descStartsWith(item));
    }

    public boolean isPeriodVisible(String period) {
        return isVisible(Locators.a11y(period));
    }

    /** Margin sub-account (header "MR..." - only these show "Thặng dư ký quỹ"). */
    public boolean isMarginSubAccount() {
        return UiNode.snapshot(driver().getPageSource()).stream()
                .anyMatch(n -> n.desc().matches("(?s)(.*\\n)?MR[^\\n]* - [0-9]+"));
    }

    /** Value printed under / after a figure label ("Tiền tại BSC\n1,314,587"); "" when the label is absent. */
    public String figure(String label) {
        List<String> l = screenLines();
        for (int i = 0; i < l.size(); i++) {
            if (l.get(i).equals(label) || l.get(i).startsWith(label + ":")) {
                String rest = l.get(i).contains(":") ? l.get(i).substring(l.get(i).indexOf(':') + 1).trim() : "";
                return !rest.isEmpty() ? rest : (i + 1 < l.size() ? l.get(i + 1) : "");
            }
        }
        return "";
    }
}
