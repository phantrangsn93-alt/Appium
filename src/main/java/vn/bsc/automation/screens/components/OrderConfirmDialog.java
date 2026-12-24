package vn.bsc.automation.screens.components;

import org.openqa.selenium.By;
import vn.bsc.automation.core.base.BaseScreen;
import vn.bsc.automation.core.config.AppConfig;
import vn.bsc.automation.core.config.Platform;
import vn.bsc.automation.core.utils.AllureUtils;
import vn.bsc.automation.core.utils.Locators;
import vn.bsc.automation.core.utils.ManualInput;
import vn.bsc.automation.core.utils.WaitUtils;

import java.time.Duration;
import java.text.NumberFormat;
import java.util.Locale;
import java.util.regex.Pattern;
import org.openqa.selenium.WebElement;
import vn.bsc.automation.core.driver.DeviceActions;
import vn.bsc.automation.core.utils.GestureUtils;

/**
 * Order confirmation dialog (place / modify / cancel): order summary + PIN field + "Xác nhận".
 * <p>
 * The PIN comes from BSC_ORDER_PIN in .env (git-ignored) or, if unset, is typed by the TESTER on the phone
 * ({@link ManualInput}). It is never logged.
 * <p>
 * NOTE: locators for this dialog were derived from the Excel steps ("Nhập Pin", "Chạm vào nút Xác nhận") and
 * could not be verified on the device yet (real orders are blocked during batch). Screenshot + page source
 * are attached on every appearance so they can be finalised from the first real run.
 */
public class OrderConfirmDialog extends BaseScreen {

    /**
     * Sheet title "Xác nhận đặt lệnh" / "Huỷ lệnh\nĐã xác thực" / "Sửa lệnh...". Used as the anchor: the
     * "Xác nhận" BUTTON is not in the accessibility tree while it is disabled (before the PIN is typed).
     */
    private final By title = Locators.descRegex("(?:" + Locators.anyForm("Xác nhận ") + "|" + Locators.anyForm("Huỷ lệnh")
            + "|" + Locators.anyForm("Hủy lệnh") + "|" + Locators.anyForm("Sửa lệnh") + ").*");
    private final By confirmButton = Locators.a11y("Xác nhận");
    /** "Nhập mật khẩu đặt lệnh" (PIN method) - a masked EditText. */
    private final By pinField = Locators.pinField();

    @Override
    protected By anchor() {
        return title;
    }

    public void attachEvidence(String label) {
        attachEvidence(label, driver().getPageSource());
    }

    /** Screenshot + the page source already read (returned NFC-normalised for the caller's checks). */
    private String attachEvidence(String label, String src) {
        AllureUtils.attachScreenshot("Xác nhận lệnh - " + label);
        AllureUtils.attachPageSource("Xác nhận lệnh - " + label + " (page source)", src);
        return nfc(src);
    }

    /**
     * Excel steps "Nhập Pin" + "Xác nhận". With BSC_ORDER_PIN set in .env the PIN is typed automatically;
     * otherwise waits for the tester to type it on the phone. If the sheet has no PIN field (PIN remembered
     * for the session) only "Xác nhận" is tapped.
     */
    public void enterPinAndConfirm(String context) {
        String src = attachEvidence(context, driver().getPageSource());
        String pin = AppConfig.orderPin();
        if (pin == null && src.contains("Đã xác thực") && !OTP_MARKER.matcher(src).find()
                && !src.contains("SecureTextField") && !src.contains("android.widget.EditText")) {
            // decided from the ONE source already read (19/19 sheets of 06/12/2026 showed "Đã xác thực"):
            // no 4 s OTP poll + 2 s PIN-field wait
            log.info("Đã xác thực - bấm Xác nhận luôn: {}", context);
        } else if (pin != null) {
            if (isVisible(pinField, Duration.ofSeconds(3)) || revealPinField(context)) {
                log.info("Nhập PIN tự động (từ .env) cho: {}", context); // never log the PIN itself
                typePin(pin, context);
                closeKeyboardWithoutBack();
            } else {
                log.warn("Không thấy ô nhập PIN trên màn xác nhận ({})", context);
            }
        } else if (otpRequired()) {
            // Production: SMS/Zalo/Viber OTP (first order of the session). The tester picks the channel, taps
            // "Lấy OTP" and types the code; the test then taps "Xác nhận" (or the tester already did).
            ManualInput.waitForUser("Chọn kênh OTP, bấm Lấy OTP và nhập mã OTP trên điện thoại cho: " + context,
                    () -> otpTyped() || (sheetReallyClosed() && !otpOnScreen()));
            closeKeyboardWithoutBack();
        } else if (!isVisible(pinField, Duration.ofSeconds(2))) {
            log.info("Không có ô PIN/OTP (Đã xác thực) - bấm Xác nhận luôn: {}", context);
        } else {
            ManualInput.waitForUser("Nhập mã PIN trên điện thoại cho: " + context + " (rồi ẩn bàn phím hoặc tự bấm Xác nhận)",
                    () -> isPinTyped() || sheetReallyClosed());
            closeKeyboardWithoutBack();
        }
        tapConfirmWhenEnabled(context);
        if (!WaitUtils.waitInvisible(title, Duration.ofSeconds(15))) {
            // the result / order book decides; leave evidence that the sheet did not close after "Xác nhận"
            log.warn("Màn xác nhận vẫn mở 15s sau khi bấm Xác nhận ({}) - lệnh có thể CHƯA được gửi", context);
            AllureUtils.attachScreenshot("Màn xác nhận chưa đóng - " + context);
        }
    }

    /**
     * Long sheets (OCO: LO + Stop Limit legs, 18/12/2026) put the PIN field below the fold - only its "Pin" label shows
     * at the bottom edge. Drag the sheet content up (a drag from the middle of the sheet, never a tap) until the field
     * is on screen. Returns true when it is.
     */
    private boolean revealPinField(String context) {
        org.openqa.selenium.Dimension w = DeviceActions.windowSize();
        for (int i = 0; i < 3 && isDisplayed(Duration.ofMillis(300)); i++) {
            GestureUtils.swipe(new org.openqa.selenium.Point(w.width / 2, (int) (w.height * 0.62)),
                    new org.openqa.selenium.Point(w.width / 2, (int) (w.height * 0.32)), Duration.ofMillis(600));
            if (isVisible(pinField, Duration.ofSeconds(1))) {
                log.info("Ô PIN hiện ra sau khi cuộn màn xác nhận ({})", context);
                return true;
            }
        }
        return false;
    }

    /**
     * SAFETY before PIN / "Xác nhận" of a modify / cancel: the sheet must show the order's symbol and quantity
     * (e.g. cancel sheet "BÁN | BSI | 100 | 28.70"). Otherwise the sheet is closed and nothing is confirmed.
     */
    public void verifyShows(String symbol, long quantity, String context) {
        String src = nfc(driver().getPageSource());
        boolean sym = Pattern.compile("(?<![A-Z0-9])" + Pattern.quote(symbol) + "(?![A-Z0-9])")
                .matcher(src).find();
        String grouped = NumberFormat.getIntegerInstance(Locale.US).format(quantity);
        boolean qty = Pattern.compile("(?<![0-9.,])(?:" + Pattern.quote(grouped) + "|"
                + quantity + ")(?![0-9.,]?[0-9])").matcher(src).find();
        if (!sym || !qty) {
            attachEvidence("KHÔNG khớp lệnh - " + context);
            dismiss();
            throw new AssertionError("DỪNG AN TOÀN: màn xác nhận không hiển thị " + symbol + " KL " + quantity
                    + " (" + context + ") - không xác nhận");
        }
    }

    /**
     * OTP step markers: the channel picker, the "Lấy OTP" button, or the selected channel field ("SMS-OTP" ...).
     * After the tester picks a channel the code is sent at once and "Lấy OTP" is replaced by a countdown
     * ("00:51"), so the channel field is the only marker left (iOS prod 06/12/2026: missing it made the test tap
     * "Xác nhận" with an empty OTP field).
     */
    private static final Pattern OTP_MARKER = Pattern.compile(
            "Chọn kênh nhận mã|Lấy OTP|Lấy mã OTP|Nhập OTP|(?:SMS|Zalo|Viber|Smart)-OTP");

    /** OTP step on the sheet (see {@link #OTP_MARKER}). */
    private boolean otpRequired() {
        // the OTP step can render a moment after the sheet; labels mix NFC/NFD forms -> normalize the raw source
        // (the picker / "Lấy OTP" nodes are not always kept by UiNode's filters on iOS)
        return WaitUtils.condition(this::otpOnScreen, Duration.ofSeconds(4));
    }

    private boolean otpOnScreen() {
        return OTP_MARKER.matcher(nfc(driver().getPageSource())).find();
    }

    private static String nfc(String s) {
        return s == null ? "" : Locators.nfc(s).trim(); // also strips zero-width chars
    }

    /** A 6-digit code is in the OTP field and the channel picker is closed. */
    private boolean otpTyped() {
        String src = nfc(driver().getPageSource());
        if (src.contains("Chọn kênh nhận mã")) {
            return false;
        }
        // OTP field: value="123456" (iOS) / text="123456" (Android)
        return Pattern.compile("(?:value|text)=\"[0-9]{6}\"").matcher(src).find();
    }

    /**
     * Flutter password fields ignore UiAutomator2's setText (the field looks filled but the app reads it as
     * empty: "Chưa nhập mã xác thực"). Focus the field and type real key events, then verify the number of
     * "•" equals the PIN length; fall back to sendKeys once.
     */
    private void typePin(String pin, String context) {
        WebElement field = find(pinField);
        DeviceActions.tap(field);
        DeviceActions.typeKeys(field, pin);
        if (!WaitUtils.condition(() -> pinLength() == pin.length(), Duration.ofSeconds(3))) {
            log.warn("PIN not registered by key events ({} chars) - retrying with sendKeys", pinLength());
            field = find(pinField);
            DeviceActions.tap(field);
            DeviceActions.clear(field);
            field.sendKeys(pin);
        }
        if (pinLength() != pin.length()) {
            AllureUtils.attachScreenshot("PIN không nhập được - " + context);
            throw new AssertionError("Không nhập được PIN vào ô mật khẩu đặt lệnh (" + context + ")");
        }
    }

    private int pinLength() {
        try {
            String t = getText(pinField);
            return t == null ? 0 : t.length();
        } catch (Exception | AssertionError e) {
            return -1;
        }
    }

    /**
     * NEVER driver.hideKeyboard() here: on Android it sends BACK, which dismisses the bottom sheet and the
     * order is silently not sent. Use the keyboard's own "done" action, then tap the sheet title if needed.
     */
    private void closeKeyboardWithoutBack() {
        try {
            if (DeviceActions.isKeyboardShown()) {
                DeviceActions.keyboardDone();
            }
            if (DeviceActions.isKeyboardShown()) {
                tapCenter(title);
            }
        } catch (Exception e) {
            log.info("Keyboard close: {}", e.getMessage());
        }
    }

    /** The button appears in the tree once enabled; it sits at the bottom of the sheet (may need a small scroll). */
    private void tapConfirmWhenEnabled(String context) {
        if (!isDisplayed(Duration.ofSeconds(1))) {
            return; // tester already confirmed, or the sheet closed
        }
        for (int i = 0; i < 3; i++) {
            if (isVisible(confirmButton, Duration.ofSeconds(i == 0 ? 3 : 1))) {
                tap(confirmButton);
                return;
            }
            GestureUtils.scrollBy(0.15);
        }
        AllureUtils.attachScreenshot("Nút Xác nhận không bấm được - " + context);
        throw new ConfirmDisabledException("Nút 'Xác nhận' không khả dụng sau khi nhập PIN (" + context + ")");
    }

    /**
     * The sheet is gone for good: not displayed, no dialog on top of it (e.g. "Đã gửi OTP" after "Lấy OTP" hides the
     * sheet's semantics), and still gone 1.5 s later.
     */
    private boolean sheetReallyClosed() {
        AlertDialog overlay = new AlertDialog();
        if (isDisplayed(Duration.ofMillis(300)) || overlay.isShown(Duration.ofMillis(300))) {
            return false;
        }
        WaitUtils.pause(Duration.ofMillis(1500));
        return !isDisplayed(Duration.ofMillis(300)) && !overlay.isShown(Duration.ofMillis(300));
    }

    /** The app keeps "Xác nhận" disabled: it refuses the order (e.g. MTL outside the continuous session). */
    public static class ConfirmDisabledException extends AssertionError {
        public ConfirmDisabledException(String message) {
            super(message);
        }
    }

    /** Closes the confirmation sheet without confirming (chevron at its top-right, else Back). */
    public void dismiss() {
        if (!isDisplayed(Duration.ofMillis(500))) {
            return;
        }
        if (Platform.ios()) {
            // iOS has no Back for a bottom sheet: tap its chevron, drawn at the right end of the title row
            // (12/12/2026: after "OMS-Không đủ sức mua" + "Đóng" the modify sheet stayed open and blocked the test)
            WebElement t = find(title);
            org.openqa.selenium.Rectangle r = t.getRect();
            GestureUtils.tap((int) (DeviceActions.windowSize().width * 0.935), r.getY() + r.getHeight() / 2);
            if (WaitUtils.waitInvisible(title, Duration.ofSeconds(3))) {
                return;
            }
        }
        pressBack();
    }

    private boolean isPinTyped() {
        if (findAll(pinField).isEmpty()) {
            return false; // no PIN field (e.g. PIN remembered for the session) -> tester taps Xác nhận
        }
        String t = getText(pinField);
        return t != null && !t.isBlank() && !DeviceActions.isKeyboardShown();
    }
}
