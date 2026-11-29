package vn.bsc.automation.tests.search;

import com.fasterxml.jackson.databind.JsonNode;
import io.qameta.allure.Description;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import org.assertj.core.api.SoftAssertions;
import org.testng.annotations.Test;
import vn.bsc.automation.base.LoggedInBaseTest;
import vn.bsc.automation.core.utils.AllureUtils;
import vn.bsc.automation.data.TestDataReader;
import vn.bsc.automation.screens.SearchScreen;
import vn.bsc.automation.screens.MenuTargetScreen;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tìm kiếm - 2 cases (owner review 29/11/2026): a symbol in "Chứng khoán" and "Tin tức", and a function in
 * "Chức năng" whose result opens that function. Data: testdata/search.json.
 */
@Epic("BSC Mobile Trading")
@Feature("Tìm kiếm")
public class SearchTest extends LoggedInBaseTest {

    private static final Duration LOAD = Duration.ofSeconds(10);

    @Test(groups = {"smoke", "regression"})
    @Severity(SeverityLevel.CRITICAL)
    @Description("TC_SEARCH_01 - Tìm mã BSI: nhóm Chứng khoán có đúng mã và tên công ty, nhóm Tin tức có kết quả")
    public void searchStockAndNews() {
        JsonNode d = TestDataReader.read("search.json").get("stock");
        String keyword = d.get("keyword").asText();
        String symbol = d.get("symbol").asText();
        SearchScreen search = navigator.openSearch();
        search.openCategory("Chứng khoán").searchFresh(keyword);
        SoftAssertions soft = new SoftAssertions();
        soft.assertThat(search.isStockResultVisible(symbol)).as("[TC_SEARCH_01] Chứng khoán: có mã %s", symbol).isTrue();
        if (search.isStockResultVisible(symbol)) {
            soft.assertThat(search.getStockResultText(symbol)).as("[TC_SEARCH_01] Chứng khoán: tên công ty của %s", symbol)
                    .contains(d.get("companyContains").asText());
        }
        AllureUtils.attachScreenshot("Tìm kiếm Chứng khoán - " + keyword);
        search.openCategory("Tin tức"); // same keyword, news results
        List<String> news = search.results(LOAD);
        AllureUtils.attachScreenshot("Tìm kiếm Tin tức - " + keyword);
        soft.assertThat(news).as("[TC_SEARCH_01] Tin tức: có kết quả cho \"%s\"", keyword).isNotEmpty();
        soft.assertAll();
    }

    @Test(groups = {"regression"})
    @Severity(SeverityLevel.CRITICAL)
    @Description("TC_SEARCH_02 - Chức năng: tìm \"chuyển tiền\" có Chuyển tiền nội bộ / ra ngoài; bấm kết quả mở đúng màn chức năng")
    public void searchFunctionOpensIt() {
        JsonNode d = TestDataReader.read("search.json").get("function");
        String keyword = d.get("keyword").asText();
        SearchScreen search = navigator.openSearch();
        search.openCategory("Chức năng").searchFresh(keyword);
        search.openCategory("Chức năng"); // the list refreshes for the selected group
        List<String> results = search.results(LOAD);
        AllureUtils.attachScreenshot("Tìm kiếm Chức năng - " + keyword);
        SoftAssertions soft = new SoftAssertions();
        d.get("results").forEach(r -> soft.assertThat(results)
                .as("[TC_SEARCH_02] Chức năng \"%s\": có kết quả \"%s\"", keyword, r.asText())
                .anySatisfy(x -> assertThat(x).contains(r.asText())));
        soft.assertAll();
        String open = d.get("open").asText();
        search.openResult(open);
        MenuTargetScreen opened = new MenuTargetScreen(d.get("opensTitle").asText());
        boolean shown = opened.isDisplayed(LOAD) && opened.hasLine(d.get("opensField").asText());
        AllureUtils.attachScreenshot("Kết quả \"" + open + "\" đã mở");
        assertThat(shown).as("[TC_SEARCH_02] Bấm \"%s\" mở màn %s (có \"%s\")", open, d.get("opensTitle").asText(),
                d.get("opensField").asText()).isTrue();
        opened.pressBack(); // leave the form untouched: no transaction
    }
}
