"""Synthetic fixtures only; no downloaded food records are committed."""

import csv
import hashlib
import io
import json
from pathlib import Path
import tempfile
import unittest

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
        rows = [food(name="테스트'\\음식", **{"식품중량": "999.5g"})]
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
        self.assertEqual(output[0]["source_weight"], "999.5g")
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


if __name__ == "__main__":
    unittest.main()
