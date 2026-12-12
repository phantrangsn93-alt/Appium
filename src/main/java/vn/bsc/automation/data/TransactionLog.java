package vn.bsc.automation.data;

import java.time.LocalDate;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Menu money / securities transactions that succeeded in this run, with the receiving sub-account of internal
 * transfers, so the post-transaction checks can find them in the statements of both sub-accounts.
 */
public final class TransactionLog {

    /**
     * @param receiver receiving sub-account ("MR90 BSC ĐB - 0101098819"), null when not an internal transfer
     * @param sender   sub-account the transaction was made from (as shown on the form), null when unknown
     * @param symbol   symbol of a stock transfer, null for money transactions
     * @param date     day the transaction was made (a check running after midnight still finds its posting)
     */
    public record Entry(MenuTransactionCase c, String receiver, String sender, String symbol, LocalDate date) {
    }

    private static final Map<String, Entry> DONE = Collections.synchronizedMap(new LinkedHashMap<>());

    private TransactionLog() {
    }

    public static void succeeded(MenuTransactionCase c, String receiver, String sender, String symbol) {
        DONE.put(c.id(), new Entry(c, receiver, sender, symbol, LocalDate.now()));
    }

    public static Map<String, Entry> all() {
        synchronized (DONE) {
            return new LinkedHashMap<>(DONE);
        }
    }
}
