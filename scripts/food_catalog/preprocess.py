#!/usr/bin/env python3
"""Validate an official food CSV and generate an external Flyway snapshot.

Only Python's standard library is required. This process never connects to the DB.
"""

from __future__ import annotations

import argparse
import csv
from collections import Counter, defaultdict
from datetime import date
from decimal import Decimal, InvalidOperation
import hashlib
import io
import json
import os
from pathlib import Path
import re
import shutil
import tempfile

SOURCE = "MFDS_FOOD"
NUTRIENTS = ("에너지(kcal)", "탄수화물(g)", "단백질(g)", "지방(g)")
REQUIRED = (
    "식품코드", "식품명", "식품기원명", "영양성분함량기준량",
    *NUTRIENTS, "식품중량", "1인(회)분량 참고량", "업체명",
    "데이터생성방법명", "데이터생성일자", "데이터기준일자",
)
ORIGINS = {
    "가정식(분석 함량)": 0,
    "외식(분석함량)": 1,
    "외식(재료량 기반 산출함량)": 2,
    "외식(프랜차이즈 등 업체 제공 영양정보)": 3,
}


class CatalogError(ValueError):
    pass


def text_length(value: str) -> int:
    # Match Java String.length(), which guards meal snapshots.
    return len(value.encode("utf-16-le")) // 2


def read_source(raw: bytes, expected_rows: int, expected_sha256: str) -> list[dict]:
    if hashlib.sha256(raw).hexdigest() != expected_sha256:
        raise CatalogError("Source SHA-256 mismatch")
    try:
        reader = csv.DictReader(io.StringIO(raw.decode("utf-8-sig"), newline=""), strict=True)
        headers = reader.fieldnames or []
        if len(headers) != len(set(headers)) or not set(REQUIRED).issubset(headers):
            raise CatalogError("Missing or duplicate CSV headers")
        rows = list(reader)
    except (UnicodeDecodeError, csv.Error) as error:
        raise CatalogError("Invalid UTF-8 CSV") from error
    if expected_rows <= 0 or len(rows) != expected_rows or len(rows) >= 50_000:
        raise CatalogError("Row count mismatch or download limit reached")
    if any(None in row or None in row.values() for row in rows):
        raise CatalogError("CSV row width mismatch")
    by_code = {}
    for row in rows:
        code = row["식품코드"]
        if not re.fullmatch(r"[A-Z0-9-]{1,30}", code):
            raise CatalogError("Invalid source food code")
        if code in by_code:
            raise CatalogError("Duplicate source food code: " + code)
        by_code[code] = row
        for field in ("데이터생성일자", "데이터기준일자"):
            try:
                if date.fromisoformat(row[field]).isoformat() != row[field]:
                    raise ValueError("Source dates must use YYYY-MM-DD")
            except ValueError as error:
                raise CatalogError("Invalid source date: " + code) from error
    return rows


def normalize(row: dict) -> tuple[dict | None, str | None]:
    origin = row["식품기원명"]
    if "급식" in origin:
        return None, "catering"
    if row["영양성분함량기준량"] != "100g":
        return None, "non_100g"
    if origin not in ORIGINS:
        raise CatalogError("Unsupported origin: " + origin)
    name = row["식품명"]
    brand = row["업체명"]
    brand = None if brand in ("", "해당없음") else brand
    if not name.strip() or text_length(name) > 50:
        return None, "invalid_name"
    if brand and (text_length(brand) > 100 or brand != brand.strip()):
        return None, "invalid_brand"
    if origin == "외식(프랜차이즈 등 업체 제공 영양정보)" and not brand:
        return None, "missing_brand"
    values = []
    for field in NUTRIENTS:
        value = row[field]
        if not value.strip():
            return None, "missing_nutrition"
        try:
            number = Decimal(value)
            if not number.is_finite() or number < 0 or number > Decimal("999999.99"):
                return None, "invalid_nutrition"
            if number != number.quantize(Decimal("0.01")):
                return None, "nutrition_precision"
        except InvalidOperation:
            return None, "invalid_nutrition"
        values.append(format(number, ".2f"))
    return {
        "source_id": row["식품코드"], "name": name, "brand_name": brand,
        "nutrition": values, "origin": origin,
        "source_weight": row["식품중량"],
        "source_serving": row["1인(회)분량 참고량"],
        "method": row["데이터생성방법명"],
        "created_on": row["데이터생성일자"],
        "reference_on": row["데이터기준일자"],
    }, None


def select(rows: list[dict], tie_break: str) -> tuple[list[dict], list[dict], list[dict]]:
    groups = defaultdict(list)
    for row in rows:
        groups[(row["name"], row["brand_name"])].append(row)
    selected, decisions, unresolved = [], [], []
    for key in sorted(groups, key=lambda key: (key[0], key[1] or "")):
        candidates = groups[key]
        rank = min(ORIGINS[r["origin"]] for r in candidates)
        preferred = [r for r in candidates if ORIGINS[r["origin"]] == rank]
        latest = max(r["created_on"] for r in preferred)
        finalists = sorted((r for r in preferred if r["created_on"] == latest), key=lambda r: r["source_id"])
        if len(finalists) > 1 and tie_break != "source-id":
            unresolved.append({"name": key[0], "brand_name": key[1], "candidates": finalists})
            continue
        winner = finalists[0]
        selected.append(winner)
        if len(candidates) > 1:
            decisions.append({
                "name": key[0], "brand_name": key[1], "selected": winner["source_id"],
                "same_date_tie": len(finalists) > 1,
                "candidates": sorted(candidates, key=lambda r: r["source_id"]),
            })
    return sorted(selected, key=lambda r: r["source_id"]), decisions, unresolved


def sql_text(value: str | None) -> str:
    # Hex avoids SQL-mode-dependent escaping of apostrophes, backslashes and NULs.
    return "NULL" if value is None else "CONVERT(X'" + value.encode("utf-8").hex() + "' USING utf8mb4)"


def render_sql(rows: list[dict], sha256: str) -> str:
    if not rows:
        raise CatalogError("Refusing to generate an empty snapshot")
    statements = [
        "-- Generated by scripts/food_catalog/preprocess.py. Source SHA-256: " + sha256,
        "-- Commit as backend/src/main/resources/db/migration/R__meal_food_seed.sql; do not edit by hand.",
        "-- DML only: preserve IDs and existing meal snapshots; serialize catalog imports.",
        "CREATE TEMPORARY TABLE food_catalog_guard (ok INT NOT NULL CHECK (ok = 1));",
        "INSERT INTO food_catalog_guard VALUES (IF(GET_LOCK('kkugi.food.catalog', 30) = 1, 1, 0));",
        "START TRANSACTION;",
    ]
    codes = ",".join(sql_text(r["source_id"]) for r in rows)
    statements.append(
        "INSERT INTO food_catalog_guard SELECT 0 FROM food WHERE source_id IN (" + codes
        + ") AND catalog_source IS NOT NULL AND catalog_source <> 'MFDS_FOOD' LIMIT 1;"
    )
    statements.append("UPDATE food SET is_active = 0 WHERE catalog_source = 'MFDS_FOOD';")
    for start in range(0, len(rows), 100):
        tuples = []
        for row in rows[start:start + 100]:
            metadata = json.dumps(row, ensure_ascii=False, sort_keys=True, separators=(",", ":"))
            values = [sql_text(row["source_id"]), sql_text(row["name"]), *row["nutrition"],
                      "NULL", "1", sql_text(row["brand_name"]), "'MFDS_FOOD'", sql_text(metadata)]
            tuples.append("(" + ",".join(values) + ")")
        statements.append(
            "INSERT INTO food (source_id,name,kcal_per_100g,carbohydrate_g_per_100g,"
            "protein_g_per_100g,fat_g_per_100g,serving_grams,is_active,brand_name,catalog_source,source_metadata) VALUES\n"
            + ",\n".join(tuples)
            + "\nON DUPLICATE KEY UPDATE name=VALUES(name),kcal_per_100g=VALUES(kcal_per_100g),"
            "carbohydrate_g_per_100g=VALUES(carbohydrate_g_per_100g),protein_g_per_100g=VALUES(protein_g_per_100g),"
            "fat_g_per_100g=VALUES(fat_g_per_100g),serving_grams=VALUES(serving_grams),is_active=1,"
            "brand_name=VALUES(brand_name),catalog_source=VALUES(catalog_source),source_metadata=VALUES(source_metadata);"
        )
    statements += ["COMMIT;", "DO RELEASE_LOCK('kkugi.food.catalog');", "DROP TEMPORARY TABLE food_catalog_guard;"]
    return "\n".join(statements) + "\n"


def generate(source: Path, output: Path, expected_rows: int, expected_sha256: str,
             tie_break: str = "error", inspect_only: bool = False) -> dict:
    if output.exists():
        raise CatalogError("Output directory already exists; use a new snapshot directory")
    raw = source.read_bytes()
    rows = read_source(raw, expected_rows, expected_sha256)
    accepted, exclusions, warnings = [], Counter(), []
    for row in rows:
        item, reason = normalize(row)
        if reason:
            exclusions[reason] += 1
            continue
        values = [Decimal(n) for n in item["nutrition"]]
        anomaly_reasons = []
        if sum(values[1:]) > 100:
            anomaly_reasons.append("macro_sum_over_100g")
        calculated = 4 * values[1] + 4 * values[2] + 9 * values[3]
        if abs(values[0] - calculated) > max(Decimal(20), values[0] * Decimal("0.2")):
            anomaly_reasons.append("energy_difference")
        if anomaly_reasons:
            exclusions["nutrition_anomaly"] += 1
            warnings.extend({"source_id": item["source_id"], "reason": reason}
                            for reason in anomaly_reasons)
            continue
        accepted.append(item)
    selected, decisions, unresolved = select(accepted, tie_break)
    report = {
        "source_sha256": expected_sha256, "source_rows": len(rows),
        "reference_dates": sorted(set(r["데이터기준일자"] for r in rows)),
        "eligible_rows": len(accepted), "selected_rows": len(selected),
        "exclusions": dict(sorted(exclusions.items())), "warnings": warnings,
        "tie_break": tie_break, "decisions": decisions, "unresolved": unresolved,
        "inspect_only": inspect_only,
    }
    if unresolved and not inspect_only:
        raise CatalogError(f"{len(unresolved)} unresolved duplicate groups; inspect first, then explicitly select --tie-break source-id")
    if not inspect_only and not selected:
        raise CatalogError("No eligible food rows")
    output.parent.mkdir(parents=True, exist_ok=True)
    temporary = Path(tempfile.mkdtemp(prefix=".food-catalog-", dir=output.parent))
    try:
        def write_json(name: str, value: object) -> None:
            (temporary / name).write_text(json.dumps(value, ensure_ascii=False, indent=2, sort_keys=True) + "\n", encoding="utf-8")
        write_json("report.json", report)
        write_json("foods.json", selected)
        if not inspect_only:
            (temporary / "R__meal_food_seed.sql").write_text(render_sql(selected, expected_sha256), encoding="utf-8", newline="\n")
        os.rename(temporary, output)
    finally:
        if temporary.exists():
            shutil.rmtree(temporary)
    return report


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, required=True)
    parser.add_argument("--output-dir", type=Path, required=True)
    parser.add_argument("--expected-rows", type=int, required=True)
    parser.add_argument("--expected-sha256", required=True)
    parser.add_argument("--tie-break", choices=("error", "source-id"), default="error")
    parser.add_argument("--inspect-only", action="store_true")
    args = parser.parse_args()
    try:
        report = generate(args.source, args.output_dir, args.expected_rows,
                          args.expected_sha256, args.tie_break, args.inspect_only)
    except (CatalogError, OSError) as error:
        parser.exit(1, f"Food catalog generation failed: {error}\n")
    print(json.dumps({k: report[k] for k in ("source_rows", "eligible_rows", "selected_rows", "exclusions")}, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
