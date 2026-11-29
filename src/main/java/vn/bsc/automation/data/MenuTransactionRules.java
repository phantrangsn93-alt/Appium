package vn.bsc.automation.data;

import java.time.LocalTime;
import java.util.regex.Pattern;

/**
 * What the app SHOULD answer to a menu transaction, before it is sent (account owner's rules, 25/11/2026).
 * Pure logic - unit tested without a device (MenuTransactionRulesTest).
 * <ol>
 *   <li>CCP margin deposit below the minimum (default 500,000): refused, the fee + VAT would exceed it.</li>
 *   <li>Money transfer at / after the cut-off (default 19:00): refused, out of hours.</li>
 *   <li>Amount above the available balance: refused, not enough money.</li>
 *   <li>Otherwise: the transaction must succeed.</li>
 * </ol>
 */
public final class MenuTransactionRules {

    /** Expected answer of the app, with the message pattern a correct refusal matches. */
    public enum Expected {
        CCP_BELOW_FEE(Pattern.compile("(?i)phải lớn hơn số tiền phí")),
        OUT_OF_HOURS(Pattern.compile("(?i)ngoài giờ giao dịch|ngoài thời gian giao dịch")),
        INSUFFICIENT(Pattern.compile("(?i)không đủ|vượt quá|nhỏ hơn hoặc bằng số tiền tối đa"
                + "|lớn hơn số (dư|tiền) (khả dụng|tối đa|có thể)|số dư không đủ|insufficient")),
        SUCCESS(null);

        private final Pattern message;

        Expected(Pattern message) {
            this.message = message;
        }

        /** True when {@code text} is the refusal this expectation stands for (never true for SUCCESS). */
        public boolean matches(String text) {
            return message != null && text != null && message.matcher(text).find();
        }
    }

    private final long ccpMinimum;
    private final LocalTime transferCutoff;

    public MenuTransactionRules(long ccpMinimum, LocalTime transferCutoff) {
        this.ccpMinimum = ccpMinimum;
        this.transferCutoff = transferCutoff;
    }

    /**
     * @param menuItem menu entry (CHUYEN_TIEN, NOP_RUT_TIEN_CCP, ...)
     * @param option   sheet option (NOP_KY_QUY_CCP, CHUYEN_TIEN_NOI_BO, ...; "" when none)
     * @param amount   amount / quantity of the case
     * @param balance  available balance read on the form
     * @param now      time the transaction is sent
     */
    public Expected expected(String menuItem, String option, long amount, long balance, LocalTime now) {
        if ("NOP_KY_QUY_CCP".equals(option) && amount < ccpMinimum) {
            return Expected.CCP_BELOW_FEE;
        }
        if ("CHUYEN_TIEN".equals(menuItem) && !now.isBefore(transferCutoff)) {
            return Expected.OUT_OF_HOURS;
        }
        if (amount > balance) {
            return Expected.INSUFFICIENT;
        }
        return Expected.SUCCESS;
    }

    public long ccpMinimum() {
        return ccpMinimum;
    }

    public LocalTime transferCutoff() {
        return transferCutoff;
    }
}
