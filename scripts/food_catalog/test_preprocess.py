"""Synthetic fixtures only; no downloaded food records are committed."""

import csv
import hashlib
import io
import json
from pathlib import Path
import tempfile
import unittest
import zipfile
import xml.etree.ElementTree as ET

from scripts.food_catalog import preprocess as catalog


def food(code="D-1", name="테스트음식", origin="가정식(분석 함량)", **changes):
    row = dict.fromkeys(catalog.REQUIRED, "")
    row.update({"식품코드": code, "식품명": name, "식품기원명": origin,
                "영양성분함량기준량": "100g", "에너지(kcal)": "100",
                "탄수화물(g)": "15", "단백질(g)": "5", "지방(g)": "2",
                "식품중량": "230g", "업체명": "해당없음", "데이터생성방법명": "분석",
                "데이터생성일자": "2026-01-01", "데이터기준일자": "2026-09-29"})
    row.update(changes)
    return row


def empty_display_names(root):
    """합성 원본에는 저장소 보정표의 식품코드가 없으므로 빈 보정표를 쓴다."""
    path = root / "empty_display.csv"
    path.write_text("출처,식품코드,원본이름,화면이름,근거\n", encoding="utf-8")
    return path


def raw_csv(rows):
    stream = io.StringIO(newline="")
    writer = csv.DictWriter(stream, fieldnames=catalog.REQUIRED)
    writer.writeheader()
    writer.writerows(rows)
    return stream.getvalue().encode("utf-8-sig")


class PreprocessTest(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory()
        self.addCleanup(self.temporary.cleanup)
        self.root = Path(self.temporary.name)

    def generate(self, rows, directory="output", **options):
        raw = raw_csv(rows)
        source = self.root / "source.csv"
        source.write_bytes(raw)
        options.setdefault("display_names_path", empty_display_names(self.root))
        return catalog.generate(source, self.root / directory, len(rows),
                                hashlib.sha256(raw).hexdigest(), **options)

    def test_source_identity_shape_and_duplicate_codes_fail_closed(self):
        raw = raw_csv([food()])
        digest = hashlib.sha256(raw).hexdigest()
        for data, count, sha in [(raw, 2, digest), (raw, 1, "0" * 64),
                                 (b"broken", 1, hashlib.sha256(b"broken").hexdigest())]:
            with self.assertRaises(catalog.CatalogError):
                catalog.read_source(data, count, sha)
        with self.assertRaises(catalog.CatalogError):
            self.generate([food(), food()])
        malformed = raw + b"extra,columns\n"
        with self.assertRaises(catalog.CatalogError):
            catalog.read_source(malformed, 2, hashlib.sha256(malformed).hexdigest())

    def test_catering_and_ml_are_reported_without_conversion(self):
        rows = [food()]
        for i, origin in enumerate(["초등학교급식(재료량 기반 산출 함량)",
                                    "중고등학교급식(재료량 기반 산출함량)",
                                    "산업체급식(재료량 기반 산출 함량)"]):
            rows.append(food(f"D-C{i}", origin=origin))
        rows.append(food("D-ML", **{"영양성분함량기준량": "100ml"}))
        report = self.generate(rows)
        self.assertEqual(report["selected_rows"], 1)
        self.assertEqual(report["exclusions"], {"catering": 3, "non_100g": 1})

    def test_generated_report_keeps_name_and_category_rule_decisions(self):
        report = self.generate([food("D301-SYNTH", name="쌀밥", **{"식품중량": "100g"})])
        saved = json.loads((self.root / "output/report.json").read_text(encoding="utf-8"))
        self.assertEqual(saved["serving_rule_decisions"], report["serving_rule_decisions"])
        decision, = saved["serving_rule_decisions"]
        self.assertEqual(decision["selected"]["serving_grams"], "210")
        self.assertEqual(decision["discarded"][0]["rule"]["serving_grams"], "400")

    def test_noncanonical_dates_cannot_reverse_latest_record_selection(self):
        for value in ["20260101", "2026-W01-1", "2026-02-30"]:
            with self.subTest(value=value):
                with self.assertRaises(catalog.CatalogError):
                    self.generate([food(**{"데이터생성일자": value})])

    def test_missing_invalid_and_precision_values_are_not_filled(self):
        cases = ["", "-1", "NaN", "Infinity", "1000000", "0.001", "invalid"]
        for index, value in enumerate(cases):
            with self.subTest(value=value):
                result, reason = catalog.normalize(food(**{"지방(g)": value}))
                self.assertIsNone(result)
                self.assertIsNotNone(reason)
        report = self.generate([food(), food("D-2", name="가" * 51)])
        self.assertEqual(report["exclusions"], {"invalid_name": 1})

    def test_origin_priority_and_exact_names_and_distinct_brands(self):
        rows = [food("D-HOME"), food("D-ANALYSIS", origin="외식(분석함량)"),
                food("D-CALC", origin="외식(재료량 기반 산출함량)"),
                food("D-DIFFERENT", name="테스트음식_변형")]
        for code, brand in [("D-B1", "업체A"), ("D-B2", "업체B")]:
            rows.append(food(code, origin="외식(프랜차이즈 등 업체 제공 영양정보)", **{"업체명": brand}))
        report = self.generate(rows)
        chosen = json.loads((self.root / "output/foods.json").read_text(encoding="utf-8"))
        self.assertEqual({r["source_id"] for r in chosen}, {"D-HOME", "D-DIFFERENT", "D-B1", "D-B2"})
        self.assertEqual(report["selected_rows"], 4)

    def test_latest_record_then_explicit_stable_tie_resolution(self):
        rows = [food("D-OLD", **{"데이터생성일자": "2025-01-01"}), food("D-NEW")]
        self.generate(rows)
        chosen = json.loads((self.root / "output/foods.json").read_text(encoding="utf-8"))
        self.assertEqual(chosen[0]["source_id"], "D-NEW")
        tied = [food("D-2"), food("D-1", **{"에너지(kcal)": "101"})]
        with self.assertRaises(catalog.CatalogError):
            self.generate(tied, "unresolved")
        self.assertFalse((self.root / "unresolved").exists())
        report = self.generate(tied, "resolved", tie_break="source-id")
        self.assertEqual(report["decisions"][0]["selected"], "D-1")
        self.assertTrue(report["decisions"][0]["same_date_tie"])

    def test_inspection_does_not_emit_applicable_sql(self):
        report = self.generate([food("D-2"), food()], inspect_only=True)
        self.assertEqual(len(report["unresolved"]), 1)
        self.assertFalse((self.root / "output/R__meal_food_seed.sql").exists())

    def test_sql_is_reproducible_escaped_scoped_and_keeps_unknown_serving(self):
        rows = [food(name="테스트'\\음식", **{"식품중량": "999.5ml"})]
        self.generate(rows, "a")
        self.generate(rows, "b")
        first = (self.root / "a/R__meal_food_seed.sql").read_bytes()
        self.assertEqual(first, (self.root / "b/R__meal_food_seed.sql").read_bytes())
        sql = first.decode("utf-8")
        self.assertNotIn("테스트'", sql)
        self.assertIn("CONVERT(X'", sql)
        self.assertIn("START TRANSACTION", sql)
        self.assertIn("GET_LOCK", sql)
        self.assertIn("catalog_source = 'MFDS_FOOD'", sql)
        self.assertIn("ON DUPLICATE KEY UPDATE", sql)
        self.assertNotIn("DELETE FROM", sql)
        self.assertIn(",NULL,1,", sql)
        output = json.loads((self.root / "a/foods.json").read_text(encoding="utf-8"))
        self.assertEqual(output[0]["source_weight"], "999.5ml")
        with self.assertRaises(catalog.CatalogError):
            self.generate(rows, "a")
        self.assertEqual(first, (self.root / "a/R__meal_food_seed.sql").read_bytes())

    def test_anomalies_are_excluded_and_all_reasons_are_reported(self):
        report = self.generate([
            food("D-OK", name="정상 음식"),
            food("D-BOTH", **{"탄수화물(g)": "105"}),
            food("D-ROUND", **{"에너지(kcal)": "400", "탄수화물(g)": "100.01",
                                 "단백질(g)": "0", "지방(g)": "0"}),
            food("D-ENERGY", **{"에너지(kcal)": "200"}),
        ])
        output = json.loads((self.root / "output/foods.json").read_text(encoding="utf-8"))
        self.assertEqual([r["source_id"] for r in output], ["D-OK"])
        self.assertEqual(report["exclusions"], {"nutrition_anomaly": 3})
        self.assertEqual(report["eligible_rows"], 1)
        self.assertEqual(len(report["warnings"]), 4)
        self.assertEqual({w["reason"] for w in report["warnings"] if w["source_id"] == "D-BOTH"},
                         {"macro_sum_over_100g", "energy_difference"})

    def test_anomaly_boundaries_are_inclusive_and_use_both_energy_thresholds(self):
        report = self.generate([
            food("D-MASS", name="질량 경계", **{"에너지(kcal)": "400", "탄수화물(g)": "100",
                                                   "단백질(g)": "0", "지방(g)": "0"}),
            food("D-20", name="20kcal 경계", **{"에너지(kcal)": "78"}),
            food("D-PERCENT", name="20퍼센트 경계", **{"에너지(kcal)": "200", "탄수화물(g)": "30.5"}),
            food("D-OVER20", **{"에너지(kcal)": "77.99"}),
            food("D-OVERPERCENT", **{"에너지(kcal)": "200.01", "탄수화물(g)": "30.5"}),
        ])
        self.assertEqual(report["selected_rows"], 3)
        self.assertEqual(report["exclusions"], {"nutrition_anomaly": 2})

    def test_anomaly_exclusion_precedes_origin_priority_and_rejects_empty_snapshot(self):
        report = self.generate([food("D-BAD", **{"탄수화물(g)": "105"}),
                                food("D-GOOD", origin="외식(분석함량)")])
        output = json.loads((self.root / "output/foods.json").read_text(encoding="utf-8"))
        self.assertEqual(output[0]["source_id"], "D-GOOD")
        self.assertEqual(report["exclusions"], {"nutrition_anomaly": 1})
        with self.assertRaises(catalog.CatalogError):
            self.generate([food(**{"탄수화물(g)": "105"})], "all-anomalies")
        self.assertFalse((self.root / "all-anomalies").exists())
        inspected = self.generate([food(**{"탄수화물(g)": "105"})], "inspection", inspect_only=True)
        self.assertEqual(inspected["selected_rows"], 0)
        self.assertFalse((self.root / "inspection/R__meal_food_seed.sql").exists())


def fct_food(code="A001001A010a", name="합성식품, 구운것", group="육류 및 그 제품", **changes):
    row = {"source_id": code, "official_name": name, "food_group": group,
           "source_attribution": "합성 출처", "nutrition": ["100", "15", "5", "2"]}
    row.update(changes)
    return row


def synthetic_xlsx(records, sheet_name=None, header="DB10.4\n색인", code_header="DB색인", inline=False):
    """Minimal OOXML with sparse cells, real-width rows and nonstandard sheet targets."""
    ns = catalog.XML_NS["m"]
    strings = []

    def worksheet(rows):
        root = ET.Element("{" + ns + "}worksheet")
        data = ET.SubElement(root, "{" + ns + "}sheetData")
        for index, cells in enumerate(rows, 1):
            row = ET.SubElement(data, "{" + ns + "}row", r=str(index))
            for column, value in cells.items():
                letters, col = "", column + 1
                while col:
                    col, remainder = divmod(col - 1, 26)
                    letters = chr(65 + remainder) + letters
                cell = ET.SubElement(row, "{" + ns + "}c", r=letters + str(index), t="inlineStr" if inline else "s")
                if inline:
                    ET.SubElement(ET.SubElement(cell, "{" + ns + "}is"), "{" + ns + "}t").text = value
                else:
                    strings.append(value)
                    ET.SubElement(cell, "{" + ns + "}v").text = str(len(strings) - 1)
        return ET.tostring(root)

    data = [{3: "가식부 100g 당"}, {0: header, 2: "식품군", 3: "식품명", 4: "출처",
            5: "에너지", 7: "단백질", 8: "지방 ", 10: "탄수화물"},
            {5: "kcal", 7: "g", 8: "g", 10: "g"}]
    codes = [{0: code_header, 1: "식품코드", 2: "식품명_국문명"}]
    for i, record in enumerate(records, 1):
        data.append({0: str(i), 2: record["food_group"], 3: record["official_name"],
                     4: record["source_attribution"], 5: record["nutrition"][0],
                     10: record["nutrition"][1], 7: record["nutrition"][2],
                     8: record["nutrition"][3], 136: ""})
        codes.append({0: str(i), 1: record["source_id"], 2: record["official_name"]})
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, "w") as archive:
        archive.writestr("xl/workbook.xml", '<workbook xmlns="' + ns + '" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>'
                          '<sheet name="' + (sheet_name or catalog.FCT_SHEET) + '" r:id="data"/>'
                          '<sheet name="' + catalog.FCT_CODES_SHEET + '" r:id="codes"/></sheets></workbook>')
        archive.writestr("xl/_rels/workbook.xml.rels", '<Relationships><Relationship Id="data" Target="worksheets/custom.xml"/>'
                          '<Relationship Id="codes" Target="/xl/worksheets/codes.xml"/></Relationships>')
        archive.writestr("xl/worksheets/custom.xml", worksheet(data))
        archive.writestr("xl/worksheets/codes.xml", worksheet(codes))
        shared = ET.Element("{" + ns + "}sst")
        for value in strings:
            ET.SubElement(ET.SubElement(shared, "{" + ns + "}si"), "{" + ns + "}t").text = value
        archive.writestr("xl/sharedStrings.xml", ET.tostring(shared))
    return buffer.getvalue()


class FctTest(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory()
        self.addCleanup(self.temporary.cleanup)
        self.root = Path(self.temporary.name)

    def test_t1_workbook_identity_headers_join_and_numeric_storage(self):
        record = fct_food(nutrition=["100", "15.000000000000002", "5", "2"])
        for inline in (True, False):
            raw = synthetic_xlsx([record], inline=inline)
            parsed = catalog.read_fct_source(raw, 1, hashlib.sha256(raw).hexdigest())
            self.assertEqual(parsed[0]["source_id"], record["source_id"])
            self.assertEqual(parsed[0]["nutrition"], ["100.00", "15.00", "5.00", "2.00"])
            for key in ("official_name", "food_group", "source_attribution"):
                self.assertEqual(parsed[0][key], record[key])
            for count, sha in ((2, hashlib.sha256(raw).hexdigest()), (1, "0" * 64)):
                with self.assertRaises(catalog.CatalogError):
                    catalog.read_fct_source(raw, count, sha)
        for options in ({"sheet_name": "wrong"}, {"header": "DB10.3色引"}, {"code_header": "wrong"}):
            raw = synthetic_xlsx([record], **options)
            with self.assertRaises(catalog.CatalogError):
                catalog.read_fct_source(raw, 1, hashlib.sha256(raw).hexdigest())
        raw = synthetic_xlsx([record, record])
        with self.assertRaises(catalog.CatalogError):
            catalog.read_fct_source(raw, 2, hashlib.sha256(raw).hexdigest())

    def test_t2_filter_only_powder_and_final_raw_state_except_fruit_vegetable(self):
        cases = [("육류 및 그 제품", "고기, 구운것"), ("육류 및 그 제품", "고기, 삶은것"),
                 ("곡류 및 그 제품", "쌀, 밥"), ("과일류", "사과, 생것"), ("채소류", "당근, 생것"),
                 ("육류 및 그 제품", "고기, 생것(냉장)"), ("곡류 및 그 제품", "쌀, 가루"),
                 ("조미료류", "간장"), ("주류", "술"), ("버섯류", "버섯, 생것"),
                 ("해조류", "미역, 생것"), ("두류", "콩, 말린것"), ("어패류 및 그 제품", "생선, 생것, 소금첨가")]
        rows = [fct_food(str(i), name, group) for i, (group, name) in enumerate(cases)]
        selected, report = catalog.process_fct(rows, {}, [], [])
        self.assertEqual({r["source_id"] for r in selected}, {"0", "1", "2", "3", "4", "7", "8", "11"})
        self.assertEqual(report["exclusions"], {"powder": 1, "raw_ingredient": 4})

    def test_t2_raw_item_anywhere_and_frozen_raw_preserve_cooked_and_fruit_vegetable(self):
        rows = [fct_food("R", "합성생선, 생것, 소금첨가", "어패류 및 그 제품"),
                fct_food("F", "합성고기, 냉동", "육류 및 그 제품"),
                fct_food("FF", "합성생선, 냉동", "어패류 및 그 제품"),
                fct_food("C", "우동면, 생것, 삶은것", "곡류 및 그 제품"),
                fct_food("FC", "합성고기, 냉동, 구운것(오븐)", "육류 및 그 제품"),
                fct_food("V", "합성채소, 생것, 소금첨가", "채소류"),
                fct_food("P", "합성과일, 생것, 냉동", "과일류"),
                fct_food("N", "합성재료, 생것(냉장), 부침", "두류")]
        selected, report = catalog.process_fct(rows, {}, [], [])
        self.assertEqual({r["source_id"] for r in selected}, {"C", "FC", "V", "P", "N"})
        self.assertEqual(report["exclusions"], {"raw_ingredient": 1, "frozen_raw": 2})

    def test_alcohol_skips_only_energy_check_and_keeps_missing_range_and_mass_checks(self):
        rows = [fct_food("A", "합성술", "주류", nutrition=["250", "0", "0", "0"]),
                fct_food("M", "합성결측술", "주류", nutrition=["250", "", "0", "0"]),
                fct_food("I", "합성음수술", "주류", nutrition=["250", "0", "-1", "0"]),
                fct_food("O", "합성질량술", "주류", nutrition=["250", "101", "0", "0"]),
                fct_food("N", "합성음료", "음료류", nutrition=["250", "0", "0", "0"])]
        selected, report = catalog.process_fct(rows, {}, [], [])
        self.assertEqual([r["source_id"] for r in selected], ["A"])
        self.assertNotIn("serving_grams", selected[0])
        self.assertEqual(report["exclusions"], {"missing_nutrition": 1, "invalid_nutrition": 1, "nutrition_anomaly": 2})
        self.assertEqual([r["reason"] for r in report["warnings"] if r["source_id"] == "O"], ["macro_sum_over_100g"])

    def test_t3_names_metadata_and_stale_or_long_mapping(self):
        row = fct_food()
        mapping = {row["source_id"]: {"공식이름": row["official_name"], "화면이름": "합성 구이", "기존음식과같음": ""}}
        selected, _ = catalog.process_fct([row, fct_food("B", "다른 합성식품")], mapping, [], [])
        self.assertEqual(selected[0]["name"], "합성 구이")
        self.assertEqual(selected[0]["official_name"], row["official_name"])
        self.assertEqual(selected[1]["name"], "다른 합성식품")
        self.assertEqual(selected[0]["license"], "KOGL-1")
        self.assertEqual(selected[0]["db_version"], "10.4")
        mapping[row["source_id"]]["공식이름"] = "wrong"
        with self.assertRaises(catalog.CatalogError):
            catalog.process_fct([row], mapping, [], [])
        _, report = catalog.process_fct([fct_food(name="가" * 51)], {}, [], [])
        self.assertEqual(report["exclusions"], {"invalid_name": 1})

    def test_t4_normalized_and_explicit_duplicates_are_reported(self):
        rows = [fct_food("A", "합성, 음식"), fct_food("B", "다른 음식")]
        mapping = {"B": {"공식이름": "다른 음식", "화면이름": "새 음식", "기존음식과같음": "기존음식"}}
        selected, report = catalog.process_fct(rows, mapping, ["합성_음식", "기존음식"], [])
        self.assertEqual(selected, [])
        self.assertEqual(report["duplicate_rows"], 2)
        self.assertEqual({r["reason"] for r in report["rejected"]}, {"mapped_duplicate", "normalized_duplicate"})
        with self.assertRaises(catalog.CatalogError):
            catalog.process_fct(rows, mapping, [], [])

    def test_t5_serving_group_exception_mfds_pattern_prefix_and_null(self):
        path = self.root / "rules.csv"
        path.write_text('대상,serving_grams,근거문서,근거위치\nFCT:group:육류 및 그 제품:구운것,120,합성문서,표1\n'
                        'FCT:code:A001001A010a,150,합성예외,표2\nMFDS:prefix:D-12,80,합성문서,표3\n'
                        'MFDS:name:^패턴음식$,90,합성문서,표4\n', encoding="utf-8")
        rules = catalog.read_serving_rules(path)
        selected, _ = catalog.process_fct([fct_food(), fct_food("B", "합성식품2, 구운것"), fct_food("C", "합성식품, 삶은것")], {}, [], rules)
        self.assertEqual([r.get("serving_grams") for r in selected], [150, 120, None])
        self.assertEqual(selected[0]["serving_basis"]["근거문서"], "합성예외")
        for item, expected in (({"source_id": "D-123", "name": "합성"}, 80), ({"source_id": "D-X", "name": "패턴음식"}, 90)):
            catalog.apply_serving(item, rules, catalog.SOURCE)
            self.assertEqual(item["serving_grams"], expected)
        sql = catalog.render_sql(selected, "a" * 64, "b" * 64)
        self.assertIn(",150,1,", sql)
        self.assertIn(",NULL,1,", sql)
        with self.assertRaises(catalog.CatalogError):
            catalog.apply_serving({"source_id": "D-123", "name": "패턴음식"}, rules, catalog.SOURCE)
        path.write_text('대상,serving_grams,근거문서,근거위치\nFCT:code:A,0,합성,표1\n', encoding="utf-8")
        with self.assertRaises(catalog.CatalogError):
            catalog.read_serving_rules(path)

    def test_t6_missing_and_anomalous_nutrition_uses_existing_rules(self):
        rows = [fct_food("A"), fct_food("B", nutrition=["100", "15", "", "2"]),
                fct_food("C", nutrition=["100", "105", "5", "2"]),
                fct_food("D", nutrition=["200", "15", "5", "2"])]
        selected, report = catalog.process_fct(rows, {}, [], [])
        self.assertEqual([r["source_id"] for r in selected], ["A"])
        self.assertEqual(report["exclusions"], {"missing_nutrition": 1, "nutrition_anomaly": 2})
        self.assertEqual(len(report["warnings"]), 3)

    def test_t7_combined_generation_deterministic_preserves_mfds_tuple(self):
        source, fct = self.root / "mfds.csv", self.root / "fct.xlsx"
        raw = raw_csv([food()]); source.write_bytes(raw)
        raw_fct = synthetic_xlsx([fct_food()]); fct.write_bytes(raw_fct)
        names = self.root / "names.csv"
        names.write_text('식품코드,공식이름,화면이름,기존음식과같음,근거\n', encoding="utf-8")
        options = dict(fct_source=fct, fct_expected_rows=1, fct_expected_sha256=hashlib.sha256(raw_fct).hexdigest(), names_path=names,
                       display_names_path=empty_display_names(self.root))
        for directory in ("first", "second"):
            catalog.generate(source, self.root / directory, 1, hashlib.sha256(raw).hexdigest(), **options)
        sql = (self.root / "first/R__meal_food_seed.sql").read_text(encoding="utf-8")
        self.assertEqual(sql, (self.root / "second/R__meal_food_seed.sql").read_text(encoding="utf-8"))
        item, _ = catalog.normalize(food())
        catalog.apply_serving(item, [], catalog.SOURCE)
        item["official_name"] = item["name"]
        legacy = catalog.render_sql([item], hashlib.sha256(raw).hexdigest())
        self.assertEqual(legacy.split(" VALUES\n")[1].split("\nON DUPLICATE")[0], sql.split(" VALUES\n")[1].split(");")[0].split("\nON DUPLICATE")[0].split(",\n")[0])
        self.assertIn(hashlib.sha256(raw_fct).hexdigest(), sql)
        self.assertEqual(sql.count("START TRANSACTION;"), 1)
        self.assertEqual(sql.count("COMMIT;"), 1)
        self.assertEqual(sql.count("GET_LOCK("), 1)
        self.assertIn("공공누리 제1유형", sql)
        report = catalog.inspect_fct(fct, self.root / "inspection", 1, hashlib.sha256(raw_fct).hexdigest(), names, catalog.TABLE_ROOT / "serving_rules.csv", [], empty_display_names(self.root))
        self.assertEqual(report["selected_rows"], 1)
        self.assertFalse((self.root / "inspection/R__meal_food_seed.sql").exists())

    def test_t8_deactivation_is_scoped_even_when_fct_becomes_empty(self):
        mfds, _ = catalog.normalize(food())
        fct, _ = catalog.process_fct([fct_food()], {}, [], [])
        before = catalog.render_sql([mfds, *fct], "a" * 64, "b" * 64)
        after = catalog.render_sql([mfds], "a" * 64, "c" * 64)
        for sql in (before, after):
            updates = [s for s in sql.splitlines() if s.startswith("UPDATE food")]
            self.assertEqual(updates, ["UPDATE food SET is_active = 0 WHERE catalog_source = 'MFDS_FOOD';",
                                       "UPDATE food SET is_active = 0 WHERE catalog_source = 'RDA_FCT';"])
            self.assertNotIn("DELETE FROM", sql)
            self.assertIn("catalog_source <> 'MFDS_FOOD'", sql)
        self.assertIn("catalog_source <> 'RDA_FCT'", before)
        self.assertNotIn(catalog.sql_text(fct[0]["source_id"]), after)
        with self.assertRaises(catalog.CatalogError):
            catalog.render_sql([mfds, {**fct[0], "source_id": mfds["source_id"]}], "a" * 64, "b" * 64)


class ApprovedServingTest(unittest.TestCase):
    def setUp(self):
        self.rules = catalog.read_serving_rules(catalog.TABLE_ROOT / "serving_rules.csv")

    def mfds(self, code, name, weight):
        item = {"source_id": code, "name": name, "source_weight": weight}
        catalog.apply_serving(item, self.rules, catalog.SOURCE)
        return item

    def test_original_weight_precedes_name_and_category_for_all_origins(self):
        for code in ("D101-SYNTH", "D201-SYNTH", "D301-SYNTH"):
            item = self.mfds(code, "쌀밥", "320g")
            self.assertEqual(item["serving_grams"], 320)
            self.assertEqual(item["serving_basis"]["대상"], "원본 식품중량")
            self.assertEqual(item["serving_basis"]["원본값"], "320g")
        self.assertEqual(self.mfds("D101-SYNTH", "합성 밥", "100g")["serving_grams"], 300)
        self.assertNotIn("serving_grams", self.mfds("D201-SYNTH", "합성 밥", "100g"))

    def test_all_100g_references_use_rules_or_remain_unknown(self):
        for code, expected in (("D101-SYNTH", 210), ("D201-SYNTH", 210), ("D301-SYNTH", 210)):
            with self.subTest(code=code):
                item = self.mfds(code, "쌀밥", "100g")
                self.assertEqual(item.get("serving_grams"), expected)
                self.assertEqual(item["source_weight"], "100g")
        for code in ("D199-SYNTH", "D299-SYNTH", "D399-SYNTH"):
            self.assertNotIn("serving_grams", self.mfds(code, "합성미분류", "100g"))

    def test_reference_100g_kit_or_missing_weight_uses_fallback(self):
        cases = [("D305-SYNTH", "합성국", "100g", 400),
                 ("D306-SYNTH", "합성찌개", "100g", 300),
                 ("D304-SYNTH", "합성죽", "100g", 400),
                 ("D105-SYNTH", "합성국_간편조리세트", "2000g", 400),
                 ("D303-SYNTH", "합성면", "", 775),
                 ("D103-SYNTH", "합성면", "500ml", 550),
                 ("D305-SYNTH", "합성스프", "100g", 150),
                 ("D305-SYNTH", "합성스프", "", 150)]
        cases += [("D305-SYNTH", "합성만두국", "100g", 400),
                  ("D305-SYNTH", "합성만둣국", "100g", 400),
                  ("D306-SYNTH", "합성만두전골", "100g", 300),
                  ("D303-SYNTH", "합성만두", "100g", 150)]
        for code, name, weight, expected in cases:
            with self.subTest(code=code, name=name):
                item = self.mfds(code, name, weight)
                self.assertEqual(item["serving_grams"], expected)
                self.assertTrue(item["serving_basis"]["근거문서"])
        self.assertNotIn("serving_grams", self.mfds("D320-SYNTH", "합성미분류", "100g"))

    def test_brand_large_product_is_halved_and_large_nonbrand_uses_category(self):
        item = self.mfds("D202-SYNTH", "합성피자", "1570g")
        self.assertEqual(item["serving_grams"], 785)
        self.assertEqual(item["source_weight"], "1570g")
        self.assertEqual(item["serving_basis"]["대상"], catalog.BRAND_HALF_BASIS)
        self.assertEqual(item["serving_basis"]["원본값"], "1570g")
        large = self.mfds("D303-SYNTH", "합성면", "1300g")
        self.assertEqual(large["serving_grams"], 775)
        self.assertEqual(large["serving_basis"]["환산"], "원본 1300g을 1인분 775g으로 나눔(약 2인분)")

    def test_large_nonbrand_category_precedes_name_and_records_rounded_portions(self):
        item = self.mfds("D102-SYNTH", "합성피자", "1250g")
        self.assertEqual(item["serving_grams"], 100)
        self.assertEqual(item["serving_basis"]["환산"], "원본 1250g을 1인분 100g으로 나눔(약 13인분)")
        self.assertEqual(item["source_weight"], "1250g")
        unknown = self.mfds("D399-SYNTH", "합성피자", "1500g")
        self.assertNotIn("serving_grams", unknown)
        self.assertEqual(unknown["source_weight"], "1500g")

    def test_brand_half_threshold_uses_raw_weight_then_rounds_half_up(self):
        for weight, expected in (("1000g", 1000), ("1000.01g", 500),
                                 ("1001g", 501), ("1001.01g", 501), ("1570g", 785)):
            with self.subTest(weight=weight):
                item = self.mfds("D202-SYNTH", "합성제품", weight)
                self.assertEqual(item["serving_grams"], expected)
                self.assertEqual(item["source_weight"], weight)
                if weight != "1000g":
                    self.assertEqual(item["serving_basis"]["대상"], catalog.BRAND_HALF_BASIS)
        self.assertEqual(self.mfds("D202-SYNTH", "합성 간편조리세트", "1501g")["serving_grams"], 751)
        self.assertEqual(self.mfds("D102-SYNTH", "합성제품", "1501g")["serving_grams"], 100)

    def test_fractional_original_weight_rounds_half_up_and_preserves_provenance(self):
        for weight, expected in (("460.40g", 460), ("751.60g", 752),
                                 ("317.50g", 318), ("466.90g", 467),
                                 ("100.50g", 101)):
            with self.subTest(weight=weight):
                item = self.mfds("D202-SYNTH", "합성음식", weight)
                self.assertEqual(item["serving_grams"], expected)
                self.assertEqual(item["source_weight"], weight)
                self.assertEqual(item["serving_basis"]["원본값"], weight)
                self.assertEqual(item["serving_basis"]["대상"], "원본 식품중량(반올림)")
        self.assertNotIn("serving_grams", self.mfds("D202-SYNTH", "합성음식", "100.00g"))

    def test_single_rice_names_are_210g_but_rice_dishes_use_category(self):
        for name in ("쌀밥", "귀리밥", "강낭콩밥", "콩밥", "콩밥_강낭콩", "연잎밥"):
            with self.subTest(name=name):
                item = self.mfds("D301-SYNTH", name, "100g")
                self.assertEqual(item["serving_grams"], 210)
                self.assertEqual(item["serving_basis"]["근거순위"], "①")
        for name in ("합성덮밥", "합성볶음밥", "귀리밥덮밥", "연잎밥_볶음밥", "합성밥"):
            self.assertEqual(self.mfds("D301-SYNTH", name, "100g")["serving_grams"], 400)

    def test_triangle_rice_uses_product_label_for_each_approved_flavor(self):
        for flavor in ("고추장불고기", "숯불갈비"):
            item = self.mfds("D301-SYNTH", "삼각김밥_" + flavor, "100g")
            self.assertEqual(item["serving_grams"], 105)
            self.assertEqual(item["serving_basis"]["근거순위"], "제품 표시값(팀 확인)")
            self.assertIn("https://", item["serving_basis"]["근거문서"])
        self.assertEqual(self.mfds("D301-SYNTH", "삼각김밥_합성맛", "100g")["serving_grams"], 400)

    def test_100g_references_do_not_enable_rank_three_name_rules(self):
        for name in ("간장_게장", "양념_게장"):
            self.assertEqual(self.mfds("D316-SYNTH", name, "100g")["serving_grams"], 40)
        rules = [{"대상": "MFDS:name:합성", "serving_grams": "75", "근거순위": "②", "우선순위": "10"},
                 {"대상": "MFDS:prefix:D301", "serving_grams": "400", "근거순위": "③", "우선순위": "30"}]
        item = {"source_id": "D301-SYNTH", "name": "합성", "source_weight": "100g"}
        catalog.apply_serving(item, rules, catalog.SOURCE)
        self.assertEqual(item["serving_grams"], 75)

    def test_snack_gangjeong_does_not_capture_meat_fish_or_rice_cake(self):
        for name in ("북어강정_고추장양념", "고추장양념 북어강정", "닭강정", "생선강정", "떡강정"):
            self.assertEqual(self.mfds("D312-SYNTH", name, "100g")["serving_grams"], 200)
        for name in ("강정", "쌀엿강정", "땅콩강정", "참깨 과자, 엿강정"):
            self.assertEqual(self.mfds("D324-SYNTH", name, "100g")["serving_grams"], 30)

    def test_dried_rice_rule_excludes_water_and_cooked_forms(self):
        for name in ("누룽지_뜨거운물첨가", "뜨거운 물을 부은 누룽지", "누룽지_끓인것", "누룽지_밥알", "누룽지_국물"):
            self.assertEqual(self.mfds("D301-SYNTH", name, "100g")["serving_grams"], 400)
        for name in ("누룽지", "마른 누룽지"):
            self.assertEqual(self.mfds("D301-SYNTH", name, "100g")["serving_grams"], 60)
        for name in ("누룽지, 끓인것", "누룽지, 끓인것, 밥알", "누룽지, 끓인것, 국물", "즉석밥, 누룽지, 끓는물 부음"):
            item = {"source_id": "SYNTH", "name": "합성누룽지", "official_name": name, "food_group": "곡류 및 그 제품"}
            catalog.apply_serving(item, self.rules, catalog.FCT_SOURCE)
            self.assertNotIn("serving_grams", item)
        for code in ("A0130000089d", "A0130002839d", "A0130002849d", "A0140000089v"):
            item = {"source_id": code, "name": "합성누룽지", "official_name": "누룽지, 끓인것", "food_group": "곡류 및 그 제품"}
            catalog.apply_serving(item, self.rules, catalog.FCT_SOURCE)
            self.assertEqual(item["serving_grams"], 60)
            self.assertEqual(item["serving_basis"]["근거순위"], "팀 결정(기존값 유지)")

    def test_noodle_soup_components_remain_null_with_reason(self):
        for noodle in ("라면", "용기라면", "짜장라면", "우동"):
            for component in ("스프", "분말 스프", "건더기 스프", "스프 조미유", "수프"):
                name = noodle + ", " + component
                with self.subTest(name=name):
                    item = {"source_id": "SYNTH", "name": "합성재료", "official_name": name, "food_group": "조미료류"}
                    catalog.apply_serving(item, self.rules, catalog.FCT_SOURCE)
                    self.assertNotIn("serving_grams", item)
                    self.assertIn("근거가 없어 비운다", item["serving_basis"]["비고"])
                    self.assertNotIn("serving_grams", self.mfds("D304-SYNTH", name, "100g"))
        self.assertEqual(self.mfds("D304-SYNTH", "합성 크림 스프", "100g")["serving_grams"], 150)

    def test_report_records_selected_and_discarded_rules(self):
        decisions = []
        for name, weight in (("쌀밥", "100g"), ("쌀밥", "1500g"), ("게장", "100g")):
            code = "D316-SYNTH" if name == "게장" else "D301-SYNTH"
            item = {"source_id": code, "name": name, "source_weight": weight}
            catalog.apply_serving(item, self.rules, catalog.SOURCE, decisions)
        self.assertTrue(decisions[0]["selected"]["대상"].startswith("MFDS:name:"))
        self.assertEqual(decisions[0]["discarded"][0]["rule"]["대상"], "MFDS:prefix:D301")
        self.assertEqual(decisions[1]["selected"]["대상"], "MFDS:prefix:D301")
        self.assertIn("1,000g 초과", decisions[1]["discarded"][0]["reason"])
        self.assertEqual(decisions[2]["selected"]["대상"], "MFDS:prefix:D316")
        self.assertIn("100g 표기", decisions[2]["discarded"][0]["reason"])

    def test_fct_report_exposes_pizza_bread_overlap_without_changing_value(self):
        selected, report = catalog.process_fct(
            [fct_food("SYNTH", "합성 피자 찐빵", "곡류 및 그 제품")], {}, [], self.rules)
        self.assertEqual(selected[0]["serving_grams"], 150)
        decision, = report["serving_rule_decisions"]
        self.assertIn("피자", decision["selected"]["대상"])
        self.assertTrue(any("빵" in r["rule"]["대상"] for r in decision["discarded"]))

    def test_fct_cooked_meat_fish_liquids_and_alcohol(self):
        cases = [("육류 및 그 제품", "합성고기, 구운것(팬)", 200),
                 ("육류 및 그 제품", "합성고기, 삶은것", 200),
                 ("어패류 및 그 제품", "합성생선, 튀긴것(튀김옷)", 200),
                 ("어패류 및 그 제품", "합성생선, 찐것", 200),
                 ("우유 및 그 제품", "우유, 합성종류", 200),
                 ("두류", "두유, 합성종류", 200),
                 ("차류", "합성차, 침출액", 300),
                 ("차류", "합성차, 말린것", None),
                 ("차류", "합성커피, 말린것", None),
                 ("차류", "커피, 합성 추출액", 240),
                 ("차류", "커피, 에스프레소", 240),
                 ("음료류", "합성과일 주스", 200),
                 ("음료류", "합성 탄산수", 300),
                 ("조미료류", "간장, 합성종류", 5),
                 ("조미료류", "식초, 합성종류", 5),
                 ("유지류", "올리브유", 5),
                 ("유지류", "땅콩 버터, 합성종류", 5),
                 ("유지류", "버터, 합성종류", 5),
                 ("유지류", "닭기름", None),
                 ("주류", "합성술", None),
                 ("주류", "누룽지향 합성술", None)]
        for group, name, expected in cases:
            with self.subTest(group=group, name=name):
                item = {"source_id": "SYNTH", "name": "합성화면이름", "official_name": name, "food_group": group}
                catalog.apply_serving(item, self.rules, catalog.FCT_SOURCE)
                self.assertEqual(item.get("serving_grams"), expected)
                if expected is not None:
                    self.assertTrue(item["serving_basis"]["근거문서"])
                    self.assertTrue(item["serving_basis"]["근거위치"])

    def test_specific_foods_precede_group_defaults_and_dried_vegetables_remain_unknown(self):
        cases = [("채소류", "합성채소, 말린것", None), ("과일류", "딸기, 생것", 150),
                 ("과일류", "딸기, 말린것", 15), ("곡류 및 그 제품", "합성피자빵", 150),
                 ("우유 및 그 제품", "요구르트, 호상, 합성맛", 100)]
        for group, name, expected in cases:
            item = {"source_id": "SYNTH", "name": name, "official_name": name, "food_group": group}
            catalog.apply_serving(item, self.rules, catalog.FCT_SOURCE)
            self.assertEqual(item.get("serving_grams"), expected)


class CultivarTest(unittest.TestCase):
    def rows(self):
        return [fct_food("A9000000009a", "합성콩, 삶은것", "두류"),
                fct_food("A9000010009a", "합성콩, 품종갑, 삶은것", "두류"),
                fct_food("A9000020009a", "합성콩, 유기재배, 삶은것", "두류")]

    def test_present_base_excludes_cultivars_and_counts_each_reason(self):
        rows = self.rows()
        selected, report = catalog.process_fct(rows, {}, [], [])
        self.assertEqual([r["source_id"] for r in selected], [rows[0]["source_id"]])
        self.assertEqual(report["exclusions"], {"cultivar_variant": 2})
        self.assertEqual(report["excluded_rows"], 2)
        self.assertEqual(report["cultivar_decisions"][0]["retained_source_id"], rows[0]["source_id"])

    def test_duplicate_base_can_represent_cultivars_without_reintroducing_duplicates(self):
        rows = self.rows()
        mapping = {rows[0]["source_id"]: {"공식이름": rows[0]["official_name"],
                    "화면이름": "합성기준음식", "기존음식과같음": "기존합성음식"}}
        selected, report = catalog.process_fct(rows, mapping, ["기존합성음식"], [])
        self.assertEqual(selected, [])
        self.assertEqual(report["exclusions"], {"mapped_duplicate": 1, "cultivar_variant": 2})
        selected, report = catalog.process_fct(rows, {}, ["합성콩_삶은것"], [])
        self.assertEqual(selected, [])
        self.assertEqual(report["exclusions"], {"normalized_duplicate": 1, "cultivar_variant": 2})

    def test_unavailable_base_keeps_lowest_eligible_variant_independent_of_input_order(self):
        rows = self.rows()
        rows[0]["nutrition"] = ["100", "15", "", "2"]
        for input_rows in (rows, list(reversed(rows))):
            selected, report = catalog.process_fct(input_rows, {}, [], [])
            self.assertEqual([r["source_id"] for r in selected], ["A9000010009a"])
            self.assertEqual(report["exclusions"], {"missing_nutrition": 1, "cultivar_variant": 1})
            self.assertEqual(report["cultivar_decisions"][0]["base_status"], "missing_nutrition")

    def test_cultivar_detection_preserves_anatomy_preparation_and_fortification(self):
        rows = self.rows()[:1]
        for i, name in enumerate(("합성콩, 잎, 삶은것", "합성콩, 구운것", "합성콩, 삶은것, 칼슘 첨가",
                                  "합성콩, 발아, 삶은것"), 3):
            rows.append(fct_food(f"A90000{i}0009a", name, "두류"))
        selected, report = catalog.process_fct(rows, {}, [], [])
        self.assertEqual(len(selected), len(rows))
        self.assertEqual(report["exclusions"], {})
        meat = [fct_food("I9000000009a", "합성고기, 삶은것"),
                fct_food("I9000010009a", "합성고기, 가슴, 삶은것")]
        selected, _ = catalog.process_fct(meat, {}, [], [])
        self.assertEqual(len(selected), 2)

    def test_group_without_zero_index_uses_shortest_reference_and_preserves_one(self):
        rows = [fct_food("H9000010000a", "합성과일, 생것", "과일류"),
                fct_food("H9000020000a", "합성과일, 품종갑, 생것", "과일류")]
        selected, report = catalog.process_fct(list(reversed(rows)), {}, [], [])
        self.assertEqual([r["source_id"] for r in selected], ["H9000010000a"])
        self.assertEqual(report["exclusions"], {"cultivar_variant": 1})


class DisplayNameTest(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory()
        self.addCleanup(self.temporary.cleanup)
        self.root = Path(self.temporary.name)

    def overrides(self, *rows):
        path = self.root / "display.csv"
        stream = io.StringIO()
        csv.writer(stream, lineterminator="\n").writerows([("출처", "식품코드", "원본이름", "화면이름", "근거"), *rows])
        path.write_text(stream.getvalue(), encoding="utf-8")
        return path

    def test_mfds_rule_reorders_category_keeps_plain_names_and_marks_meal_kits(self):
        cases = {"김밥_소고기": "소고기 김밥", "피자_콘 크림 피자": "콘 크림 피자", "국수_막국수": "막국수",
                 "닭튀김_간편조리세트_간장양념치킨": "간장양념치킨 닭튀김 (밀키트)", "쫄면": "쫄면", "국밥_": "국밥",
                 "모닝빵_스위트밀크롤 (1개입)": "스위트밀크롤 모닝빵 (1개입)", "취나물_취나물(마른것)": "취나물(마른것)"}
        for original, expected in cases.items():
            self.assertEqual(catalog.rule_name_mfds(original), expected, original)

    def test_fct_rule_moves_states_forward_drops_raw_and_redundant_items_and_keeps_origin(self):
        cases = {"냉이, 데친것": "데친 냉이", "호박, 애호박, 말린것": "말린 애호박", "사과, 생것": "사과",
                 "마늘, 깐마늘, 수입산, 데친것": "데친 깐마늘 (수입산)", "커스터드": "커스터드",
                 "닭고기, 가슴, 구운것(팬)": "구운 닭고기 가슴", "라면, 국물, 조리후": "라면 국물 (조리 후)"}
        for original, expected in cases.items():
            self.assertEqual(catalog.rule_name_fct(original), expected, original)

    def test_generation_applies_rules_and_overrides_and_keeps_official_names(self):
        source = self.root / "mfds.csv"
        raw = raw_csv([food("D-1", "김밥_소고기"), food("D-2", "국수_막국수"), food("D-3", "쫄면")])
        source.write_bytes(raw)
        path = self.overrides(("MFDS_FOOD", "D-2", "국수_막국수", "강원 막국수", "합성 보정"))
        report = catalog.generate(source, self.root / "out", 3, hashlib.sha256(raw).hexdigest(), display_names_path=path)
        rows = {r["source_id"]: r for r in json.loads((self.root / "out/foods.json").read_text(encoding="utf-8"))}
        self.assertEqual({k: (r["name"], r["official_name"]) for k, r in rows.items()},
                         {"D-1": ("소고기 김밥", "김밥_소고기"), "D-2": ("강원 막국수", "국수_막국수"), "D-3": ("쫄면", "쫄면")})
        self.assertEqual(report["name_basis"], {"override": 1, "rule": 1, "unchanged": 1})
        self.assertEqual(report["unused_display_names"], [])

    def test_stale_or_plain_mfds_override_and_colliding_names_fail(self):
        source = self.root / "mfds.csv"
        raw = raw_csv([food("D-1", "김밥_소고기"), food("D-2", "소고기 김밥")])
        source.write_bytes(raw)
        sha = hashlib.sha256(raw).hexdigest()
        empty = self.overrides()
        with self.assertRaisesRegex(catalog.CatalogError, "collide"):
            catalog.generate(source, self.root / "a", 2, sha, display_names_path=empty)
        stale = self.overrides(("MFDS_FOOD", "D-1", "김밥_돼지고기", "돼지고기 김밥", "합성"))
        with self.assertRaisesRegex(catalog.CatalogError, "Stale"):
            catalog.generate(source, self.root / "b", 2, sha, display_names_path=stale)
        with self.assertRaisesRegex(catalog.CatalogError, "photo"):
            catalog.read_display_names(self.overrides(("MFDS_FOOD", "D-2", "소고기 김밥", "김밥", "합성")))

    def test_fct_override_collision_and_official_name_duplicate(self):
        rows = [fct_food("A", "냉이, 데친것", "채소류"), fct_food("B", "데친 냉이", "채소류")]
        with self.assertRaisesRegex(catalog.CatalogError, "collide"):
            catalog.process_fct(rows, {}, [], [])
        overrides = catalog.read_display_names(self.overrides(("RDA_FCT", "B", "데친 냉이", "냉이 나물", "합성")))
        selected, report = catalog.process_fct(rows, {}, [], [], overrides)
        self.assertEqual([r["name"] for r in selected], ["데친 냉이", "냉이 나물"])
        self.assertEqual(report["name_basis"], {"override": 1, "rule": 1})
        mapping = {"A": {"공식이름": "냉이, 데친것", "화면이름": "냉이", "기존음식과같음": ""}}
        both = catalog.read_display_names(self.overrides(("RDA_FCT", "A", "냉이, 데친것", "냉이 무침", "합성")))
        with self.assertRaisesRegex(catalog.CatalogError, "both"):
            catalog.process_fct(rows[:1], mapping, [], [], both)
        selected, report = catalog.process_fct(rows[:1], {}, ["냉이_데친것"], [])
        self.assertEqual(report["exclusions"], {"normalized_duplicate": 1})

    def test_unknown_override_codes_fail_instead_of_being_ignored(self):
        source = self.root / "mfds.csv"
        raw = raw_csv([food("D-1", "김밥_소고기")])
        source.write_bytes(raw)
        typo = self.overrides(("MFDS_FOOD", "D-9", "김밥_소고기", "소고기 김밥 한 줄", "합성"))
        with self.assertRaisesRegex(catalog.CatalogError, "unknown food codes: D-9"):
            catalog.generate(source, self.root / "out", 1, hashlib.sha256(raw).hexdigest(), display_names_path=typo)

    def test_external_names_still_exclude_fct_rows_matching_mfds_display_names(self):
        source, fct = self.root / "mfds.csv", self.root / "fct.xlsx"
        raw = raw_csv([food("D-1", "샐러드_감자")]); source.write_bytes(raw)
        raw_fct = synthetic_xlsx([fct_food("B1", "감자 샐러드", "채소류")]); fct.write_bytes(raw_fct)
        names = self.root / "names.csv"
        names.write_text("식품코드,공식이름,화면이름,기존음식과같음,근거\n", encoding="utf-8")
        report = catalog.generate(source, self.root / "out", 1, hashlib.sha256(raw).hexdigest(),
                                  fct_source=fct, fct_expected_rows=1, fct_expected_sha256=hashlib.sha256(raw_fct).hexdigest(),
                                  names_path=names, existing_names=["샐러드_감자"], display_names_path=self.overrides())
        self.assertEqual(report["fct"]["exclusions"], {"normalized_duplicate": 1})

    def test_fct_inspection_uses_the_given_display_names(self):
        fct = self.root / "fct.xlsx"
        raw_fct = synthetic_xlsx([fct_food("R2", "냉이, 데친것", "채소류")]); fct.write_bytes(raw_fct)
        names = self.root / "names.csv"
        names.write_text("식품코드,공식이름,화면이름,기존음식과같음,근거\n", encoding="utf-8")
        path = self.overrides(("RDA_FCT", "R2", "냉이, 데친것", "데친 냉이 나물", "합성"))
        catalog.inspect_fct(fct, self.root / "inspection", 1, hashlib.sha256(raw_fct).hexdigest(), names,
                            catalog.TABLE_ROOT / "serving_rules.csv", [], path)
        rows = json.loads((self.root / "inspection/foods.json").read_text(encoding="utf-8"))
        self.assertEqual([r["name"] for r in rows], ["데친 냉이 나물"])


if __name__ == "__main__":
    unittest.main()
