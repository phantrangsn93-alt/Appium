package vn.bsc.automation.screens;

import org.openqa.selenium.By;
import vn.bsc.automation.core.base.BaseScreen;
import vn.bsc.automation.core.utils.Locators;

import java.util.List;

/**
 * Menu > Hỗ trợ > "Tổng đài" (surveyed 25/11/2026): "Hotline Miền Bắc : (024) 3926 4660",
 * "Hotline Miền Nam : (028) 3821 8889". Tapping a NUMBER places a real call - this object never taps.
 */
public class HotlineScreen extends BaseScreen {

    private static final String PHONE = "\\(0\\d{2}\\)\\s*\\d{4}\\s*\\d{4}";

    @Override
    protected By anchor() {
        return Locators.descStartsWith("Hotline");
    }

    /** "Hotline ..." labels in screen order. */
    public List<String> hotlines() {
        return screenLines().stream().filter(l -> l.startsWith("Hotline")).toList();
    }

    /** Phone numbers shown, formatted "(0xx) xxxx xxxx". */
    public List<String> phoneNumbers() {
        return screenLines().stream().filter(l -> l.matches(PHONE)).toList();
    }
}
