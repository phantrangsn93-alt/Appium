# BSC Mobile Trading – Appium Autotest

Framework kiểm thử tự động cho app **BSC Mobile Trading** (`com.bsc.mobiletrading`, Flutter, Android)
viết bằng **Java 17 + Appium (UiAutomator2) + TestNG + Allure**.

> ⚠️ **App giao dịch THẬT.** Framework không có hàm nào gửi lệnh thật. Nút MUA/BÁN chỉ được bấm khi
> khối lượng = 0 (để kiểm tra validate), và `OrderFormScreen.tapSubmitExpectingValidation()` sẽ ném
> `IllegalStateException` nếu khối lượng > 0 (`order.submit.enabled=false`). Không bấm "Huỷ tất cả" / "Chọn lệnh Huỷ".

---

## 1. Yêu cầu môi trường

| Thành phần | Phiên bản đã kiểm chứng |
|---|---|
| JDK | 17 |
| Maven | 3.9.x |
| Node.js | 20.x |
| Appium server | 3.9.0 (`npm i -g appium@3.9.0`) |
| UiAutomator2 driver | 8.7.3 (`appium driver install uiautomator2@8.7.3`) |
| Android SDK platform-tools | adb trong PATH, biến `ANDROID_HOME` |
| Thiết bị | Android 10 – Xiaomi Mi MIX 2S (`dabfffa4`) |

```bash
export JAVA_HOME=<jdk17>
export ANDROID_HOME=$HOME/Library/Android/sdk
adb devices            # thiết bị phải ở trạng thái "device"
```

## 2. Cấu hình

1. Copy `.env.example` → `.env` và điền tài khoản test (file `.env` đã nằm trong `.gitignore`):
   ```
   BSC_USERNAME=...
   BSC_PASSWORD=...
   ```
2. Cấu hình chung: `src/main/resources/config/config.properties` (+ `config-<env>.properties`).
   Thứ tự ưu tiên: `-Dkey=value` > biến môi trường / `.env` (`KEY_NAME`) > `config-<env>` > `config`.

| Key | Mặc định | Ý nghĩa |
|---|---|---|
| `appium.server.url` | `http://127.0.0.1:4723` | Appium server |
| `appium.server.autostart` | `true` | Tự khởi động Appium (bind 127.0.0.1) nếu chưa chạy |
| `device.udid` | `dabfffa4` | Serial thiết bị |
| `app.package` / `app.activity` | `com.bsc.mobiletrading` / `.MainActivity` | App cần test |
| `no.reset` | `true` | Giữ dữ liệu app (phiên đăng nhập) giữa các session |
| `retry.max.count` | `1` | Số lần retry test lỗi |
| `video.on.failure` | `true` | Quay màn hình, đính kèm video khi fail |
| `order.submit.enabled` | `false` | **Giữ false** – khoá an toàn chống đặt lệnh thật |

## Tài khoản theo nhóm chức năng (.env)

| Nhóm | Khoá .env | Lớp test |
|---|---|---|
| Mặc định | `BSC_USERNAME`, `BSC_PASSWORD`, `BSC_ORDER_PIN` | Dự phòng cho nhóm nào để trống USERNAME |
| Cơ sở | `STOCK_USERNAME`, `STOCK_PASSWORD`, `STOCK_ORDER_PIN` (+ `STOCK_SUBACCOUNT_*`) | MỌI lớp không thuộc CCQ: Thị trường, Bảng giá, Tìm kiếm, Chi tiết mã, Điều hướng, Đăng nhập, lệnh cơ sở, giao dịch tiền/CK Menu, Sổ lệnh/Danh mục/Tài sản, Quản lý TK, Sao kê, đối chiếu |
| Phái sinh | `DERIVATIVE_USERNAME`, `DERIVATIVE_PASSWORD`, `DERIVATIVE_ORDER_PIN` (+ `DERIVATIVE_SUBACCOUNT_PHAISINH`) | `DerivativeOrderTest` (dòng PS_* của orders.csv / order_actions.csv) |
| Chứng chỉ quỹ | `FUND_USERNAME`, `FUND_PASSWORD`, `FUND_ORDER_PIN` | `FundTabsTest`, `FundOrderTest` |
| Môi giới | `BROKER_*` | `BrokerLoginTest`, `BrokerOrderTest` |

- USERNAME của nhóm để trống → nhóm đó dùng tài khoản mặc định `BSC_*` (cả 3 giá trị cùng một tài khoản). Môi giới không bao giờ dùng `BSC_*`.
- Khi sang lớp test của nhóm khác, framework kiểm tra header: tài khoản khác thì tự đăng xuất và đăng nhập đúng tài khoản.
- Có `DERIVATIVE_USERNAME`: lệnh phái sinh chạy riêng ở `DerivativeOrderTest`; không có: chạy chung trong `ExcelOrderTest` như trước.
- Production (`credentials.disabled=true`): mọi tài khoản/PIN vẫn do người kiểm thử nhập tay.
- Tài khoản CCQ chỉ dùng cho `FundTabsTest` / `FundOrderTest`.
- Chống khoá tài khoản: app báo sai mật khẩu -> không thử lại tài khoản đó trong cả lần chạy; ô mật khẩu có số ký tự khác mật khẩu cần nhập -> dừng trước khi bấm Đăng nhập.

## Chạy theo luồng chức năng (`tools/run-flow.sh`)

| Luồng | Suite | Nội dung | Lệnh |
|---|---|---|---|
| **KH - Giao dịch** | `suites/kh-giao-dich.xml` | Đăng nhập; lệnh cơ sở (đặt/sửa/huỷ, điều kiện, TP/SL); giao dịch tiền / CK trong Menu; màn cần điều kiện (cho vay, quyền mua, IPO, voucher, xác nhận lệnh); Sổ lệnh / Danh mục / Tài sản; Quản lý TK, Tiện ích, Cài đặt (chỉ xem); Sao kê tiền / CK; đối chiếu sau giao dịch; Chứng chỉ quỹ | `tools/run-flow.sh kh-giao-dich` (chỉ xem)<br>`tools/run-flow.sh kh-giao-dich --submit` (giao dịch thật) |
| **Thị trường** (1 luồng, KH) | `suites/thi-truong.xml` | Điều hướng, Thị trường (5 tab, bản đồ nhiệt, tin tức), Bảng giá, Tìm kiếm, Chi tiết mã - chỉ xem | `tools/run-flow.sh thi-truong` |
| **MG - Giao dịch** | `suites/mg-giao-dich.xml` | Đăng nhập MG (sai / đúng), chọn KH, đặt/sửa/huỷ lệnh cho KH | `tools/run-flow.sh mg-giao-dich` (chỉ đăng nhập)<br>`tools/run-flow.sh mg-giao-dich --submit` |
| Cả 3 | | thi-truong → kh-giao-dich → mg-giao-dich | `tools/run-flow.sh tat-ca [--submit]` |

Tuỳ chọn: `--android`, `--env uat`, `--periodic` (đăng ký CCQ định kỳ thật), thêm `-D...` để lọc (vd. `-Dorders.include='EX02_LO'`).
`--submit` hỏi gõ `YES`; không có nó thì mọi cờ giao dịch thật được đặt `false` (kể cả trên prod). Luồng giao dịch không retry.
Độ phủ so với "Testcase mặc định APP.xlsx": `python3 tools/testcases/coverage_default_app.py` → `docs/testcases/Testcase mặc định APP - Độ phủ auto.xlsx`.

## 3. Chạy test

```bash
mvn test                                        # Thị trường – Bảng giá (suites/testng-market.xml, chỉ đọc)
mvn test -Dsuite=testng-transaction.xml         # Giao dịch: đăng nhập → lệnh → sửa/huỷ → lệnh ĐK/TP-SL → Menu → kiểm tra sau GD
mvn test -Dsuite=testng-orders.xml              # Chỉ đặt / sửa / huỷ lệnh (-Dorders.include=EX02_LO -Dactions.include=none)
mvn test -Dsuite=testng-menu-tx.xml -Dorder.submit.enabled=true  # Giao dịch Menu THẬT + màn giao dịch cần điều kiện
mvn test -Dsuite=testng-cleanup.xml             # Công cụ huỷ các lệnh do test tạo còn treo
mvn test -Dsuite=testng-broker.xml -Dbroker.order.submit.enabled=true  # Môi giới: đăng nhập MG -> chọn KH -> đặt/sửa/huỷ lệnh cho KH
mvn test -Dsuite=testng-unit.xml                # Unit test framework + quy tắc giao dịch (không cần thiết bị)
mvn checkstyle:check                            # Quy ước code (cũng chạy tự động ở mỗi lần build)
mvn test -Denv=prod -Dplatform.name=iOS ...     # Ghi đè cấu hình / chạy trên iPhone (xem mục iOS)
./run-both.sh testng-market.xml                 # Android + iOS song song
mvn allure:serve                                # Xem báo cáo Allure
node tools/report/compare-devices.js --ios <allure-results> --android <allure-results>   # báo cáo iOS | Android kèm ảnh
```

* Listener (ảnh / page source / video khi lỗi, log PASS/FAIL, retry) được đăng ký cho **mọi** cách chạy qua
  `src/test/resources/META-INF/services/org.testng.ITestNGListener` - kể cả `-Dtest=...`; suite không khai báo lại.

* `LoginTest` cần `.env`; nếu thiếu, suite đăng nhập được **skip** (không đăng xuất được thì không chạy).
* Các suite sau đăng nhập dùng `LoginFlow.ensureLoggedIn()`: nếu app đã đăng nhập thì dùng luôn,
  nếu chưa thì đăng nhập bằng tài khoản trong `.env`.

## 4. Cấu trúc

```
suites/                 TestNG suites (-Dsuite=<tên file>)
docs/                   locator khảo sát; docs/testcases/ = file kịch bản Excel (nguồn + bộ tự động)
src/main/resources/config   config.properties + config-<env>.properties, sessions.properties
src/test/resources/testdata dữ liệu test (CSV / JSON)
tools/report            sinh báo cáo ISTQB (.docx / .html) từ kết quả TestNG/Allure
tools/testcases         sinh "docs/testcases/Kịch bản kiểm thử tự động - BSC.xlsx"
```

```
src/main/java/vn/bsc/automation
├── core
│   ├── config      ConfigReader (properties + .env + -D), AppConfig, Platform (Android / iOS)
│   ├── driver      CapabilityBuilder, DriverFactory, DriverManager (ThreadLocal), DevicePool, DeviceActions
│   ├── base        BaseScreen (chờ, chạm, đọc text, shows / screenLines / hasLine, bằng chứng khi lỗi)
│   └── utils       Locators (mọi dạng Unicode), WaitUtils, GestureUtils (W3C), UiNode (snapshot), ManualInput
├── screens         Page Object từng màn (MarketScreen, PriceBoardScreen, OrderFormScreen, OrderBookScreen,
│                   TransactionFormScreen, MenuScreen, MenuTargetScreen, AssetScreen, HeatmapScreen,
│                   MarketListScreen, HotlineScreen, NetworkScreen, FundCertificateScreen ...)
│   └── components  BottomNavBar, AppHeader, AlertDialog, ActionSheet, OrderConfirmDialog, DatePicker,
│                   ContentInspector, ExternalBrowser (hộp "Mở bằng" + Chrome)
├── flows           LoginFlow, Navigator, OrderFlow, OrderResultReader
└── data            OrderCase, OrderSpec, MenuTransactionCase, MenuTransactionRules (quy tắc giao dịch),
                    TransactionLog, TestDataReader
src/test/java/vn/bsc/automation
├── base            BaseTest (vòng đời driver, chặn an toàn iOS), LoggedInBaseTest, MenuSequenceBaseTest
├── listeners       TestListener, RetryAnalyzer, RetryTransformer
├── tests           login / navigation / market / priceboard / search / order / excel / menu / tools
└── unit            unit test không cần thiết bị (Locators, dữ liệu lệnh, sổ lệnh, thông báo, quy tắc giao dịch)
src/test/resources/testdata   orders.csv, order_actions.csv, menu_transactions*.csv, account_screens.json,
                              menu_screens.json, market_data.json, search.json, login.json
config/checkstyle.xml         quy ước code (import sạch, cấm Thread.sleep / System.out, độ dài dòng)
```

Nguyên tắc: **test chỉ gọi Page Object / flow** (không đọc page source, không chạm toạ độ); nhãn và kỳ vọng nằm
trong `testdata/`; chờ bằng điều kiện (`WaitUtils.condition`), `WaitUtils.pause` chỉ khi app không có tín hiệu.

## 5. Danh sách test case

| ID | Mô tả | Nhóm |
|---|---|---|
| TC_LOGIN_01 | Màn đăng nhập đủ thành phần, mật khẩu được che | smoke |
| TC_LOGIN_02..04 | Bỏ trống / tài khoản không tồn tại → thông báo lỗi, không vào app (data-driven) | regression |
|  | ↳ 02: "Không để trống trường tài khoản và mật khẩu" · 03: "Không để trống trường mật khẩu" · 04: app trả "Mã sự kiện không tồn tại" + mã sự kiện (**cần BA xác nhận message mong đợi**) | |
| TC_LOGIN_05 | Đăng nhập thành công, header đúng tài khoản | smoke |
| TC_LOGIN_06 | Huỷ đăng xuất giữ phiên | regression |
| TC_LOGIN_07 | Đăng xuất về màn đăng nhập, nhớ tài khoản | regression |
| TC_NAV_01..06 | Bottom nav, header, tab Thị trường / Giao dịch / Thông báo, Menu | smoke/regression |
| TC_PB_01..03 | Thẻ chỉ số, dòng mã CK (định dạng), sắp xếp, tin tức | smoke/regression |
| TC_ORD_01..08 | Form đặt lệnh: mặc định, Mua/Bán, chọn mã + Trần>TC>Sàn, bước KL/giá, validate KL=0, safety guard | smoke/regression |
| TC_INFO_01..03 | Sổ lệnh / Danh mục / Tài sản (chỉ đọc) | regression |
| TC_SEARCH_01..02 | Nhóm tìm kiếm, tìm theo mã | smoke/regression |
| TC_MK_01..07 | Thị trường: dữ liệu từng tab / sàn, chức năng nổi bật, chỉ số, bản đồ nhiệt, Tin tức / Phân tích / Lịch sự kiện | regression |
| TC_PB_04..05 | Bảng giá: mọi bộ chọn / lựa chọn có dữ liệu, bảng giá chi tiết (Trần ≥ TC ≥ Sàn) | regression |
| TX01..TX10 | Giao dịch Menu THẬT (chuyển tiền, phái sinh, CCP, phong / giải toả BIDV, chuyển CK) - xem mục 8b | real-transaction |
| TX09, TX11..14 | Cho vay, quyền mua, CW IPO, voucher, xác nhận lệnh online: kiểm tra màn (`MenuScreenCheckTest`) | readonly |
| TC_ACC / TC_UTIL / TC_SET | Quản lý tài khoản, Tiện ích, Cài đặt: đủ trường / cột / dữ liệu (`AccountInfoTest`) | readonly |
| TC_ACC_08, TC_INFO_01, TC_HELP_01..05, TC_FEEDBACK_01, TC_MTRADER_01, TC_CCQ_01 | Tài sản, phiên bản, Tổng đài (không bấm số), trang web Hỗ trợ / Ý kiến / Mtrader mở bằng Chrome, Mạng lưới, Chứng chỉ quỹ (`MenuOtherItemsTest`) | readonly |

## 6. Ghi chú kỹ thuật (Flutter)

* App viết bằng **Flutter** → không có `resource-id`; locator dựa trên **content-desc (Semantics)**.
  Đề xuất team dev bổ sung `Semantics(identifier: ...)` / `ValueKey` cho các trường nhập, nút +/−,
  icon đăng xuất để locator ổn định hơn (hiện phải dùng thứ tự EditText / vị trí).
* App **trộn nhiều dạng Unicode**: NFC, NFD (`"BÁN"` = `A`+U+0301, `"Đóng"`) và tổ hợp một phần
  (`"Quên mật khẩu?"` có `ậ` = `â`+U+0323). `Locators` sinh regex chấp nhận mọi dạng tương đương chuẩn
  (có unit test `LocatorsTest`); mọi text đọc ra được chuẩn hoá NFC trước khi assert.
  Lưu ý: parser UiSelector **không un-escape `\`** → regex được dựng không dùng backslash.
* App có 3 trạng thái: **đã đăng nhập**, **khách** (header "BIDV Securities", ví dụ khi phiên hết hạn) và
  **màn đăng nhập** (2 biến thể: *nhớ tài khoản* chỉ có ô mật khẩu, và *form đầy đủ*). `LoginFlow` tự xử lý cả ba.
* Màn hình có animation/giá realtime liên tục → `waitForIdleTimeout=0`; đọc nhiều giá trị dùng
  `UiNode.snapshot(pageSource)` để tránh `StaleElementReference`.
* `enforceXPath1=true` vì engine XPath 2.0 mặc định lỗi với biểu thức `(//a/following::b)[n]`.
* Test dữ liệu thị trường chỉ kiểm tra **định dạng / quan hệ** (Trần > TC > Sàn), không so giá trị cụ thể.
* Test sai mật khẩu dùng **tài khoản không tồn tại** để tránh khoá tài khoản thật.

* Khảo sát toàn app (Thị trường, chi tiết mã, Bảng giá, Giao dịch, Tìm kiếm, Thông báo, đăng nhập/phiên, tài khoản &
  tiểu khoản test, phát hiện cho BA): [docs/locators-app.md](docs/locators-app.md).
* Locator toàn bộ Menu phải (☰) và các form Giao dịch tiền / Chuyển chứng khoán: xem
  [docs/locators-menu.md](docs/locators-menu.md) – code: `MenuItem`, `SheetOption`, `MenuScreen.open()`,
  `ActionSheet`, `MenuTargetScreen`, `TransactionFormScreen`.
* Giá trị tiểu khoản chứa **zero-width space (U+200B)** giữa từng ký tự → `Locators.nfc()` đã tự loại bỏ;
  ô "nhãn + giá trị" dùng `Locators.field("Tiểu khoản chuyển")`.

## 7. Chạy song song Android + iOS

`./run-both.sh [suite.xml]` chạy cùng một suite trên Android và iPhone (mỗi nền tảng 1 tiến trình Maven,
kết quả riêng trong `target/<platform>-*`).

## 8. Kịch bản Excel "docs/testcases/Kịch bản kiểm thử sau khi update App.xlsx"

| Excel | Test | Dữ liệu |
|---|---|---|
| No.1 Đăng nhập | `ExcelLoginTest` – Menu → Đăng nhập → TK khác → **người kiểm thử gõ user/pass trên điện thoại** | – |
| Tiểu khoản thường: LO lô chẵn, LO lô lẻ (KL 1), ATO, MTL, ATC (+ HNX, UPCOM, phái sinh, Mua/Bán) | `ExcelOrderTest.placeOrder` (data-driven) | `testdata/orders.csv` |
| LO-GTC (Nhiều ngày) | `ExcelOrderTest.placeOrder` – cột `validity=GTC` | `orders.csv` EX09 |
| Stop limit / Trailing Stop / OCO – trong ngày & nhiều ngày | `ExcelOrderTest.placeOrder` – `orderType`, `triggerPrice` (`HINT+0.5` = giá gợi ý + 0.5), `amplitude`, `priceStep` | `orders.csv` EX10–EX15 |
| Sửa lệnh (KL = 200) / Hủy 1 lệnh / Hủy nhiều lệnh | `ExcelOrderTest.orderAction` (data-driven) – cột `newQuantity` | `testdata/order_actions.csv` |

**Thêm loại lệnh / sàn / mã = thêm 1 dòng CSV, không sửa code.** Mở CSV bằng Excel, lưu "CSV UTF-8".

Cột chính của `orders.csv`: `subAccount` (Thường_BSC, Phaisinh…) · `side` BUY/SELL · `exchange` HOSE/HNX/UPCOM/DERIVATIVE ·
`orderType` LO / ODDLOT (lô lẻ) / ATO / ATC / MTL / MOK / MAK / PLO / MARKET (UPCOM) · `price` REF/CEIL/FLOOR/số ·
`quantity` · `session` (phiên hợp lệ) · `outOfSession` REJECT/ACCEPT/ANY.

Loại lệnh thị trường theo sàn (khảo sát trên app): **HOSE** ATO, ATC, MTL · **HNX** ATC, MTL, MOK, MAK, PLO ·
**UPCOM** không có dropdown – chọn Market giá = trần · **Phái sinh** đặt bằng tiểu khoản *Phaisinh*.

**Quy tắc kết quả:** trong phiên → "đặt lệnh thành công"; **đặt sai phiên → hệ thống báo lỗi → PASS** (ghi lại thông báo).
Khung giờ phiên cấu hình tại `src/main/resources/config/sessions.properties` (kèm ngày nghỉ lễ).

```bash
mvn test -Dsuite=testng-orders.xml                            # bị SKIP khi chưa mở khoá
mvn test -Dsuite=testng-orders.xml -Dorder.submit.enabled=true  # chạy lệnh THẬT: người kiểm thử nhập PIN/OTP khi test dừng chờ
```

An toàn khi đặt lệnh thật:
* Chỉ chạy khi có `-Dorder.submit.enabled=true`; PIN do người kiểm thử gõ, không lưu.
* Test validate (KL = 0) **luôn** từ chối bấm MUA/BÁN khi KL > 0, bất kể cờ trên.
* **Huỷ tất cả** chỉ thực hiện khi mọi lệnh chờ đều do test tạo; có lệnh khác → dừng an toàn, không huỷ.
* Cuối class, mọi lệnh do test tạo còn chờ sẽ được tự huỷ (safety net).
* Form được đối chiếu trước khi gửi (Mua/Bán, tiểu khoản, mã, KL, giá); màn xác nhận phải hiện đúng mã + KL trước PIN.
* Sổ lệnh là nguồn đối chiếu: chỉ coi là đặt / sửa / huỷ được khi dòng lệnh xuất hiện đúng trạng thái.

## 8b. Giao dịch Menu (`MenuTransactionTest`, `testdata/menu_transactions_prod.csv`)

Production: chỉ 10.000đ / 1 CP mỗi giao dịch (chủ tài khoản cho phép). Mỗi case:
1. Chọn tiểu khoản (phong / giải toả BIDV: tiểu khoản **Thường**; chuyển CK: mã **đang có** trong tiểu khoản chuyển).
2. Đọc **số dư trên form** (nhãn khác nhau theo form: `TransactionFormScreen.BALANCE_LABELS`). Không đọc được → **không gửi**.
3. Gửi; người kiểm thử nhập OTP khi log hiện "CẦN THAO TÁC" (tool chỉ chạy tiếp khi app hiện kết quả).
4. Kết luận theo `MenuTransactionRules` (có unit test):

| Trường hợp | Kỳ vọng |
|---|---|
| Nộp ký quỹ CCP dưới `menu.tx.ccp.min` (500.000) | App báo "Số tiền phải lớn hơn số tiền phí và VAT" → PASS |
| Chuyển tiền từ `menu.tx.transfer.cutoff` (19:00) | App báo "Ngoài giờ giao dịch" → PASS |
| Số tiền > số dư khả dụng | App báo không đủ tiền / vượt mức tối đa → PASS |
| Còn lại | Thành công, mở lại form: số dư giảm **đúng** số tiền (nội bộ) / **ít nhất** số tiền (có phí) |

`PostTransactionCheckTest` (chạy sau) đối chiếu sao kê / lịch sử với các giao dịch đã thành công (`TransactionLog`) -
hai class này **phụ thuộc thứ tự** trong suite giao dịch.

## 8c. iPhone (XCUITest)

* WebDriverAgent ký bằng Apple ID (Personal Team) - build vào thư mục bền `~/.cache/bsc-wda-dd`:
  `xcodebuild build-for-testing -project WebDriverAgent.xcodeproj -scheme WebDriverAgentRunner -destination 'id=<udid>'
  -allowProvisioningUpdates DEVELOPMENT_TEAM=<team> PRODUCT_BUNDLE_IDENTIFIER=vn.bsc.qa.WebDriverAgentRunner -derivedDataPath ~/.cache/bsc-wda-dd`
  (trong `~/.appium/node_modules/appium-xcuitest-driver/node_modules/appium-webdriveragent`). Profile miễn phí hết hạn
  sau 7 ngày → đăng nhập lại Xcode > Settings > Accounts, build lại, "Tin cậy" trên iPhone.
* **Ký lại tự động (không mở Xcode):** `tools/ios/rebuild-wda.sh` - đọc hạn của bản build sẵn, chỉ build lại khi còn
  < 2 ngày (`--days N` đổi ngưỡng, `--force` ép build). Team ID lấy từ `IOS_XCODE_ORG_ID` trong `.env`, UDID từ
  `ios.udid`. Cần iPhone cắm cáp + mở khoá; Apple ID vẫn phải đăng nhập trong Xcode > Settings > Accounts.
  Nên chạy trước mỗi lượt iOS: `tools/ios/rebuild-wda.sh && mvn test -Dplatform.name=iOS ...`.
  Tài khoản Apple Developer trả phí (99 USD/năm): chỉ đổi `IOS_XCODE_ORG_ID` sang Team ID đó - profile có hạn 1 năm.
* Chạy: `-Dplatform.name=iOS -Dios.use.prebuilt.wda=true -Dios.derived.data.path=$HOME/.cache/bsc-wda-dd -Dios.wda.bundle.id=vn.bsc.qa.WebDriverAgentRunner`.
* Popup hệ thống (Face ID, quyền) được tự đóng; nếu màn hệ thống che app (hộp nhập mật mã iPhone) test **dừng an toàn**
  và chờ người kiểm thử. Nên tắt đăng nhập bằng Face ID trong app khi chạy tự động.

## 9. Tối ưu thời gian chạy

* **Một Appium session dùng chung cho cả suite** (`session.shared=true`, kiểm tra sống trước khi dùng lại), giữ đăng nhập (`noReset`).
* Mỗi màn chỉ mở **một lần** cho mọi lựa chọn của nó (bản đồ nhiệt / sàn, tab Tin tức, chip Bảng giá); cuộn / vuốt dừng
  ngay khi nội dung không còn thay đổi.
* Explicit wait + polling 300 ms, không `sleep`; đọc nhiều giá trị bằng 1 snapshot page source.
* **Chạy song song nhiều thiết bị** – `DevicePool` + `-Ddevices=dabfffa4:8200,emulator-5554:8201` (thêm
  `parallel="classes"` vào suite): mỗi class mượn 1 thiết bị rảnh. `LoginTest` (đăng xuất) và `ExcelOrderTest`
  (1 sổ lệnh) nên chạy tuần tự. Android + iOS song song: `./run-both.sh`.
* Tắt quay video khi không cần: `-Dvideo.on.failure=false`.

## 10. Phát hiện trên app khi chạy thực tế (cần BA/Dev xem xét)

| # | Hiện tượng | Ghi chú |
|---|---|---|
| 1 | Đăng nhập tài khoản không tồn tại → "Mã sự kiện không tồn tại" + mã sự kiện | Thông báo khó hiểu với người dùng |
| 2 | Trong giờ batch, chọn mã/tiểu khoản → "Lỗi :ACCOUNTID_NOT_EXIT" | Có lỗi chính tả EXIT/EXIST; nên có thông báo "hệ thống đang xử lý cuối ngày" |
| 3 | Chuyển Limit → Market đôi khi ô "Giá" (loại lệnh) để **trống**, không có giá trị mặc định | Framework tự mở dropdown để chọn |
| 4 | Chuyển Market → Limit thì giá về 0 | Người dùng phải nhập lại giá |
| 5 | App trộn Unicode NFC/NFD/tổ hợp một phần trong nhãn | Ảnh hưởng accessibility / screen reader |
| 6 | Phiên đăng nhập hết hạn → app về chế độ khách không báo trước | 06/11/2026: hết phiên 2 lần trong ngày |
| 7 | Mua từ chi tiết mã: form Đặt lệnh hiện Trần/TC/Sàn khác chi tiết mã (TLD 8.66/8.10/7.54 vs 8.45/7.90/7.35) và tự đổi tiểu khoản | Chi tiết xem docs/locators-app.md §10 |
| 8 | Thông báo còn biến mẫu `[Customer name]` chưa thay | |

| 9 | Chứng chỉ quỹ: cả 3 loại quỹ "0 quỹ - Không tìm thấy chứng chỉ quỹ phù hợp" (25/11/2026 tối) | Kiểm tra lại trong giờ; có thể do bộ lọc khẩu vị |
| 10 | 22h50: Sao kê CK / Đăng ký dịch vụ báo "Không tìm thấy thông tin tiểu khoản / tài khoản" (mất khi chạy lại) | Có thể do xử lý cuối ngày |
| 11 | Nút "+" Chỉ số thị trường, icon bảng giá chi tiết, nút "←" màn Đồ thị (iOS) không có nhãn accessibility | Test phải định vị gần đúng; đề xuất gắn Semantics label |

Kiểm chứng trên thiết bị: đặt / sửa / huỷ lệnh thật (iOS + Android, production); Thị trường / Bảng giá và các màn
Menu chỉ đọc trên Android. Giao dịch Menu theo quy tắc mục 8b: cần chạy thật trong giờ giao dịch.


## Môi giới (suites/testng-broker.xml)

Luồng: **MG01** đăng nhập tài khoản MG → **MG02** chọn tài khoản KH → đặt / sửa / huỷ / huỷ tất cả lệnh cho KH
(cùng dữ liệu `orders.csv`, `order_actions.csv` và cùng tiêu chí kiểm tra như luồng KH) → tự huỷ lệnh test → đăng xuất MG.

| Cấu hình (.env) | Ý nghĩa |
|---|---|
| `BROKER_USERNAME`, `BROKER_PASSWORD` | Tài khoản MG (trống = người kiểm thử nhập tay). Không bao giờ dùng `BSC_*` của KH |
| `BROKER_ORDER_PIN` | PIN đặt lệnh của MG (trống = nhập tay) |
| `BROKER_CUSTOMER_ACCOUNT` | Tài khoản KH được chọn để giao dịch, vd. `002C123456` (bắt buộc) |
| `BROKER_SUBACCOUNT_COSO/_MARGIN/_PHAISINH`, `BROKER_ORDER_SUBACCOUNT_SELL` | Tiểu khoản của KH đó (trống = giá trị chung) |

- Mọi khoá cấu hình khác cũng ghi đè được bằng `broker.<khoá>` (vd. `-Dbroker.orders.include=EX02_LO`).
- Đặt lệnh thật cho KH chỉ khi `-Dbroker.order.submit.enabled=true`; MG không bao giờ retry (`broker.retry.max.count=0`).
- Màn chọn khách hàng **chưa khảo sát** (`BrokerCustomerScreen`): test thử tự động (mở header → tìm mã TK → chọn),
  không được thì dừng chờ người kiểm thử chọn tay; kết quả luôn kiểm tra header hiển thị đúng mã TK KH.

## Chứng chỉ quỹ (suites/testng-fund.xml)

**Tab (chỉ xem)** - `FundTabsTest`: Trang chủ (danh sách quỹ, tìm kiếm, lọc loại quỹ, Đang nắm giữ), Sổ lệnh (Lệnh thường,
Lịch sử, Chương trình định kỳ), Tiện ích (Sao kê, Lãi lỗ đã thực hiện, Xác nhận lệnh), Tài sản (tổng giá trị, lãi/lỗ).

**Lệnh** - `FundOrderTest`, dữ liệu `testdata/fund_orders.csv` (1 dòng = 1 testcase):

| Loại | Testcase | Gửi lệnh thật |
|---|---|---|
| Mua thường (TKCK / CK thủ công) | `buyAndCancel`: form, xác nhận, thông báo, Sổ lệnh, huỷ, Lịch sử "Đã hủy" | `--submit` |
| Mua định kỳ - Hàng tuần / 2 tuần 1 lần / Hàng tháng / Hàng quý | `periodicForm` (Chu kỳ, Lặp vào theo chu kỳ, PT thanh toán khoá TKCK) | không |
| | `periodicRegisterAndCancel` (TẠM: bước huỷ làm tay) | `--submit --periodic` |
| Bán / Chuyển đổi | `sellSwitchForm` (form, danh sách mã chỉ gồm quỹ đang nắm giữ) | không |
| | `sellSwitchAndCancel` (TẠM, cần đang nắm giữ mã - không có thì Bỏ qua) | `--submit` |

Mã người giới thiệu: cột `referral` của dòng; trống = `fund.referral.code` (.env `FUND_REFERRAL_CODE`); `NONE` = không nhập.

### Chạy lệnh từ file import (Excel / CSV) - `tools/run-orders.sh`

```bash
tools/run-orders.sh template fund ~/Desktop/lenh_ccq.xlsx      # file mẫu: dữ liệu hiện tại + sheet "Huong dan"
tools/run-orders.sh check fund ~/Desktop/lenh_ccq.xlsx         # chỉ kiểm tra dữ liệu
tools/run-orders.sh fund ~/Desktop/lenh_ccq.xlsx               # chạy, KHÔNG gửi lệnh (kiểm tra form)
tools/run-orders.sh fund ~/Desktop/lenh_ccq.xlsx --submit --include 'CCQ0[12].*' --referral BSC001
tools/run-orders.sh stock ~/Desktop/lenh_coso.xlsx --actions ~/Desktop/sua_huy.xlsx --submit   # lệnh cơ sở
```
Thêm loại lệnh = thêm dòng vào file (Excel lưu .xlsx hoặc CSV UTF-8). Script đổi Excel sang CSV (`target/import/`),
kiểm tra cột / giá trị, hỏi xác nhận `YES` trước khi gửi lệnh thật, rồi chạy Maven (iOS mặc định, `--android`, `--env`).
Tương đương Maven: `-Dfund.orders.file=` / `-Dorders.file=` / `-Dorder.actions.file=` (đường dẫn file trên máy).
Chỉ huỷ lệnh do chính lần chạy tạo ra (khớp Số hiệu lệnh trên màn xác nhận huỷ); lệnh còn sót được huỷ cuối lớp test.
