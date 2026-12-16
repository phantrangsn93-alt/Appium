#!/usr/bin/env python3
"""Import / check / template for order data files (used by tools/run-orders.sh).

  import_orders.py convert  <in.xlsx|in.csv> <out.csv> [sheet]   Excel -> CSV UTF-8 (first sheet by default)
  import_orders.py check    <fund|stock> <file.csv>               validate columns and values, print the rows
  import_orders.py template <fund|stock> <out.xlsx>               Excel template = current test data + a guide sheet

Python standard library + openpyxl (only for .xlsx).
"""
import csv
import io
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
DATA = {
    "fund": os.path.join(ROOT, "src/test/resources/testdata/fund_orders.csv"),
    "stock": os.path.join(ROOT, "src/test/resources/testdata/orders.csv"),
}
FUND_COLUMNS = ["id", "enabled", "side", "mode", "fund", "toFund", "payment", "amount", "quantity", "cycle",
                "repeatOn", "repeatDay", "subAccount", "referral", "description"]
STOCK_REQUIRED = ["id", "enabled", "subAccount", "side", "exchange", "symbol", "orderType", "quantity"]
CYCLES = ["Hàng tuần", "2 tuần 1 lần", "Hàng tháng", "Hàng quý"]


def read_csv(path):
    """(comment lines, rows as dicts) - '#' lines are the guide, kept for the template."""
    with open(path, encoding="utf-8-sig") as f:
        text = f.read()
    comments = [l for l in text.splitlines() if l.lstrip().startswith("#")]
    body = "\n".join(l for l in text.splitlines() if l.strip() and not l.lstrip().startswith("#"))
    sep = ";" if body.split("\n", 1)[0].count(";") > body.split("\n", 1)[0].count(",") else ","
    return comments, list(csv.DictReader(io.StringIO(body), delimiter=sep))


def convert(src, out, sheet=None):
    if src.lower().endswith((".xlsx", ".xlsm")):
        from openpyxl import load_workbook
        wb = load_workbook(src, data_only=True, read_only=True)
        ws = wb[sheet] if sheet else wb.worksheets[0]
        rows = [["" if v is None else (str(int(v)) if isinstance(v, float) and v.is_integer() else str(v)).strip()
                 for v in r] for r in ws.iter_rows(values_only=True)]
        rows = [r for r in rows if any(r)]
    else:
        _, dicts = read_csv(src)
        rows = [list(dicts[0].keys())] + [list(d.values()) for d in dicts] if dicts else []
    if not rows:
        sys.exit(f"✘ {src}: không có dữ liệu")
    width = max(i + 1 for i, h in enumerate(rows[0]) if h)  # drop trailing empty header columns
    os.makedirs(os.path.dirname(os.path.abspath(out)), exist_ok=True)
    with open(out, "w", encoding="utf-8", newline="") as f:
        w = csv.writer(f)
        for r in rows:
            w.writerow((r + [""] * width)[:width])
    print(f"✔ {src} -> {out} ({len(rows) - 1} dòng)")


def check(kind, path):
    _, rows = read_csv(path)
    errors = []
    cols = list(rows[0].keys()) if rows else []
    if kind == "fund":
        missing = [c for c in ["id", "fund"] if c not in cols]
        unknown = [c for c in cols if c not in FUND_COLUMNS]
        if missing:
            errors.append(f"thiếu cột {missing}")
        if unknown:
            errors.append(f"cột không dùng {unknown} (các cột: {FUND_COLUMNS})")
    else:
        missing = [c for c in STOCK_REQUIRED if c not in cols]
        if missing:
            errors.append(f"thiếu cột {missing}")
    ids = set()
    enabled = 0
    for i, r in enumerate(rows, start=2):
        g = lambda k: (r.get(k) or "").strip()
        rid = g("id") or f"(dòng {i})"
        if rid in ids:
            errors.append(f"{rid}: trùng id")
        ids.add(rid)
        if g("enabled").lower() in ("", "true"):
            enabled += 1
        if kind != "fund":
            continue
        side, mode, pay = (g("side") or "BUY").upper(), (g("mode") or "NORMAL").upper(), (g("payment") or "TKCK").upper()
        if side not in ("BUY", "SELL", "SWITCH"):
            errors.append(f"{rid}: side '{side}' (BUY | SELL | SWITCH)")
        if mode not in ("NORMAL", "PERIODIC"):
            errors.append(f"{rid}: mode '{mode}' (NORMAL | PERIODIC)")
        if pay not in ("TKCK", "MANUAL"):
            errors.append(f"{rid}: payment '{pay}' (TKCK | MANUAL)")
        if mode == "PERIODIC":
            if side != "BUY" or pay != "TKCK":
                errors.append(f"{rid}: định kỳ chỉ có ở BUY + TKCK")
            if g("cycle") not in CYCLES:
                errors.append(f"{rid}: cycle '{g('cycle')}' ({' | '.join(CYCLES)})")
            if g("cycle") == "Hàng quý" and g("repeatOn") and not g("repeatOn").startswith("Tháng thứ"):
                errors.append(f"{rid}: Hàng quý -> repeatOn 'Tháng thứ 1..3', repeatDay 'Ngày N'")
        if side == "SWITCH" and not g("toFund"):
            errors.append(f"{rid}: SWITCH cần toFund")
        if side in ("SELL", "SWITCH") and not g("quantity"):
            errors.append(f"{rid}: {side} cần quantity (số CCQ | MIN | ALL)")
        amount = g("amount").replace(",", "")
        if side == "BUY" and amount and amount.upper() != "MIN" and not amount.isdigit():
            errors.append(f"{rid}: amount '{g('amount')}' (số tiền | MIN)")
    for r in rows:
        print("  " + " | ".join(f"{k}={v}" for k, v in r.items() if v))
    if errors:
        print("✘ Dữ liệu không hợp lệ:\n  - " + "\n  - ".join(errors))
        sys.exit(1)
    print(f"✔ {path}: {len(rows)} dòng, {enabled} dòng bật")


def template(kind, out):
    from openpyxl import Workbook
    from openpyxl.styles import Font, PatternFill
    comments, rows = read_csv(DATA[kind])
    wb = Workbook()
    ws = wb.active
    ws.title = "Lenh" if kind == "fund" else "orders"
    header = list(rows[0].keys())
    ws.append(header)
    for c in ws[1]:
        c.font = Font(bold=True, color="FFFFFF")
        c.fill = PatternFill("solid", fgColor="1F6F43")
    for r in rows:
        ws.append([r[h] for h in header])
    for col in ws.columns:
        ws.column_dimensions[col[0].column_letter].width = max(10, min(60, max(len(str(c.value or "")) for c in col) + 2))
    guide = wb.create_sheet("Huong dan")
    for line in comments:
        guide.append([line.lstrip("# ").rstrip()])
    guide.column_dimensions["A"].width = 140
    wb.save(out)
    print(f"✔ Mẫu {kind}: {out} (sheet 1 = dữ liệu, sheet 'Huong dan' = giải thích cột)")


if __name__ == "__main__":
    a = sys.argv[1:]
    if len(a) >= 3 and a[0] == "convert":
        convert(a[1], a[2], a[3] if len(a) > 3 else None)
    elif len(a) == 3 and a[0] == "check" and a[1] in DATA:
        check(a[1], a[2])
    elif len(a) == 3 and a[0] == "template" and a[1] in DATA:
        template(a[1], a[2])
    else:
        sys.exit(__doc__)
