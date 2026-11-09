#!/usr/bin/env python3
"""Validate an official food CSV and generate an external Flyway snapshot.

Only Python's standard library is required. This process never connects to the DB.
"""

from __future__ import annotations

import argparse
import csv
from collections import Counter, defaultdict
from datetime import date
from decimal import Decimal, InvalidOperation, ROUND_HALF_UP
import hashlib
import io
import json
import os
from pathlib import Path
import re
import shutil
import tempfile
import unicodedata
import posixpath
import zipfile
import xml.etree.ElementTree as ET

FCT_SOURCE = "RDA_FCT"
FCT_SHEET = "국가표준식품성분 Database 10.4"
FCT_CODES_SHEET = "부록2)식품코드,국문명,영문명,학명 정보 "
BRAND_HALF_BASIS = "원본 식품중량의 절반(팀 가정, 공식 근거 없음, 2026-11-06 결정)"
XML_NS = {"m": "http://schemas.openxmlformats.org/spreadsheetml/2006/main"}
TABLE_ROOT = Path(__file__).resolve().parent


def xlsx_sheets(raw: bytes) -> dict[str, list[list[str]]]:
    """Read shared/inline strings and sparse cells, resolving workbook relationships."""
    try:
        with zipfile.ZipFile(io.BytesIO(raw)) as archive:
            strings = []
            if "xl/sharedStrings.xml" in archive.namelist():
                strings = ["".join(t.text or "" for t in si.findall(".//m:t", XML_NS))
                           for si in ET.fromstring(archive.read("xl/sharedStrings.xml")).findall("m:si", XML_NS)]
            relations = {r.attrib["Id"]: r.attrib["Target"] for r in
                          ET.fromstring(archive.read("xl/_rels/workbook.xml.rels"))}
            result = {}
            workbook = ET.fromstring(archive.read("xl/workbook.xml"))
            for sheet in workbook.findall("m:sheets/m:sheet", XML_NS):
                if sheet.attrib["name"] not in (FCT_SHEET, FCT_CODES_SHEET):
                    continue
                target = relations[sheet.attrib["{http://schemas.openxmlformats.org/officeDocument/2006/relationships}id"]]
                path = target.lstrip("/") if target.startswith("/") else posixpath.normpath("xl/" + target)
                rows = []
                for node in ET.fromstring(archive.read(path)).findall("m:sheetData/m:row", XML_NS):
                    index = int(node.attrib["r"])
                    while len(rows) < index:
                        rows.append([])
                    row = rows[index - 1]
                    for cell in node.findall("m:c", XML_NS):
                        letters = re.fullmatch(r"([A-Z]+)[0-9]+", cell.attrib["r"]).group(1)
                        column = 0
                        for letter in letters:
                            column = column * 26 + ord(letter) - 64
                        while len(row) < column:
                            row.append("")
                        value = cell.findtext("m:v", "", XML_NS)
                        if cell.attrib.get("t") == "s":
                            value = strings[int(value)]
                        elif cell.attrib.get("t") == "inlineStr":
                            value = "".join(t.text or "" for t in cell.findall(".//m:t", XML_NS))
                        row[column - 1] = value
                result[sheet.attrib["name"]] = rows
            return result
    except (zipfile.BadZipFile, ET.ParseError, KeyError, ValueError, IndexError, AttributeError) as error:
        raise CatalogError("Invalid FCT workbook") from error


def read_fct_source(raw: bytes, expected_rows: int, expected_sha256: str) -> list[dict]:
    if hashlib.sha256(raw).hexdigest() != expected_sha256:
        raise CatalogError("FCT SHA-256 mismatch")
    sheets = xlsx_sheets(raw)
    if set(sheets) != {FCT_SHEET, FCT_CODES_SHEET}:
        raise CatalogError("Missing FCT sheets")
    data, codes = sheets[FCT_SHEET], sheets[FCT_CODES_SHEET]
    headers = {0: "DB10.4색인", 2: "식품군", 3: "식품명", 4: "출처", 5: "에너지",
               7: "단백질", 8: "지방", 10: "탄수화물"}
    if len(data) < 4 or any(len(data[1]) <= i or re.sub(r"\s", "", data[1][i]) != h for i, h in headers.items()):
        raise CatalogError("Unexpected FCT headers")
    if any(len(data[2]) <= i or data[2][i].strip() != unit for i, unit in {5: "kcal", 7: "g", 8: "g", 10: "g"}.items()):
        raise CatalogError("Unexpected FCT units")
    if not codes or codes[0][:3] not in (["DB색인", "식품코드", "식품명_국문명"], ["DB연번", "식품코드", "식품명_국문명"]):
        raise CatalogError("Unexpected FCT code headers")
    lookup, seen = {}, set()
    for row in codes[1:]:
        if not any(row):
            continue
        if len(row) < 3 or row[0] in lookup or row[1] in seen or not re.fullmatch(r"[A-Za-z0-9-]{1,30}", row[1]):
            raise CatalogError("Invalid or duplicate FCT code join")
        lookup[row[0]] = (row[1], row[2])
        seen.add(row[1])
    records, indices = [], set()
    for row in data[3:]:
        if not any(row):
            continue
        if len(row) != 137 or row[0] in indices or row[0] not in lookup:
            raise CatalogError("Invalid FCT row width or index join")
        code, name = lookup[row[0]]
        if name != row[3] or not row[2].strip() or not row[4].strip():
            raise CatalogError("FCT code/name join mismatch or missing provenance")
        indices.add(row[0])
        # Excel binary floating point serialization is not extra source precision.
        nutrients = []
        for i in (5, 10, 7, 8):
            value = row[i]
            try:
                number = Decimal(value)
                rounded = number.quantize(Decimal("0.01"))
                if number.is_finite() and abs(number - rounded) <= Decimal("0.000000001"):
                    value = str(rounded)
            except InvalidOperation:
                pass
            nutrients.append(value)
        records.append({"source_id": code, "official_name": name, "food_group": row[2],
                        "source_attribution": row[4], "nutrition": nutrients})
    if expected_rows <= 0 or len(records) != expected_rows or len(records) >= 50_000:
        raise CatalogError("FCT row count mismatch")
    return records


def read_table(path: Path, headers: tuple[str, ...]) -> list[dict]:
    with path.open(encoding="utf-8-sig", newline="") as stream:
        reader = csv.DictReader(stream, strict=True)
        if reader.fieldnames != list(headers):
            raise CatalogError("Unexpected table headers: " + path.name)
        rows = list(reader)
    if any(None in r or None in r.values() for r in rows):
        raise CatalogError("Table row width mismatch: " + path.name)
    return rows


def normalized_name(name: str) -> str:
    return "".join(c for c in unicodedata.normalize("NFKC", name).casefold() if c.isalnum())


def read_names(path: Path) -> dict[str, dict]:
    rows = read_table(path, ("식품코드", "공식이름", "화면이름", "기존음식과같음", "근거"))
    result = {}
    for row in rows:
        if row["식품코드"] in result or not all(row[k].strip() for k in ("식품코드", "공식이름", "화면이름", "근거")) or text_length(row["화면이름"]) > 50:
            raise CatalogError("Invalid FCT name mapping")
        result[row["식품코드"]] = row
    return result


def read_serving_rules(path: Path) -> list[dict]:
    with path.open(encoding="utf-8-sig", newline="") as stream:
        headers = next(csv.reader(stream), [])
    basic = ("대상", "serving_grams", "근거문서", "근거위치")
    extended = ("대상", "serving_grams", "근거순위", "근거문서", "근거위치", "비고", "우선순위", "초안대상")
    if headers not in (list(basic), list(extended)):
        raise CatalogError("Unexpected serving rule headers")
    rows = read_table(path, tuple(headers))
    targets = set()
    for row in rows:
        target = row["대상"]
        grams = row["serving_grams"]
        if target in targets or not target or (grams and (not re.fullmatch(r"[0-9]+", grams) or not 1 <= int(grams) <= 5000)):
            raise CatalogError("Invalid serving rule")
        if grams and not all(row[k].strip() for k in ("근거문서", "근거위치")):
            raise CatalogError("Serving rule requires provenance")
        if "우선순위" in row and not re.fullmatch(r"[0-9]+", row["우선순위"]):
            raise CatalogError("Invalid serving priority")
        if not any(target.startswith(prefix) and target[len(prefix):] for prefix in
                   ("FCT:code:", "FCT:group:", "FCT:pattern:", "MFDS:prefix:", "MFDS:name:")):
            raise CatalogError("Unsupported serving target")
        if target.startswith("FCT:group:") and len(target.split(":")) != 4:
            raise CatalogError("FCT group rule requires group and state")
        if target.startswith("MFDS:prefix:") and len(target.split(":", 2)[2]) != 4:
            raise CatalogError("MFDS prefix requires four characters")
        if target.startswith("FCT:pattern:") and len(target.split(":", 3)) != 4:
            raise CatalogError("FCT pattern requires group and expression")
        if target.startswith(("MFDS:name:", "FCT:pattern:")):
            try:
                re.compile(target.split(":", 3)[3] if target.startswith("FCT:") else target.split(":", 2)[2])
            except re.error as error:
                raise CatalogError("Invalid serving name pattern") from error
        targets.add(target)
    return rows


def food_items(name: str) -> list[str]:
    while re.search(r"\([^()]*\)", name):
        name = re.sub(r"\([^()]*\)", "", name)
    return [part.strip() for part in name.split(",")]


def food_state(name: str) -> str:
    return food_items(name)[-1]


def raw_fct_reason(name: str, group: str) -> str | None:
    items = food_items(name)
    cooked_states = {"삶은것", "데친것", "구운것", "찐것", "볶은것", "튀긴것", "밥", "죽",
                     "부침", "부친것", "조리후", "끓인것", "중탕", "수란", "익힌것", "삶아서말린것"}
    cooked = any(re.sub(r"\s", "", part) in cooked_states for part in items)
    if not cooked and "냉동" in items and group in ("육류 및 그 제품", "어패류 및 그 제품"):
        return "frozen_raw"
    if not cooked and "생것" in items and group not in ("과일류", "채소류"):
        return "raw_ingredient"
    return None


FCT_STATE_PREFIX = {
    "생것": "", "데친것": "데친", "삶은것": "삶은", "구운것": "구운",
    "찐것": "찐", "볶은것": "볶은", "튀긴것": "튀긴", "말린것": "말린", "삶아서말린것": "삶아 말린",
    "조미하여말린것": "조미해 말린", "소금에절여말린것": "소금에 절여 말린", "끓인것": "끓인",
    "익힌것": "익힌", "부친것": "부친", "냉동": "냉동", "반건조": "반건조", "동결건조": "동결건조",
}
FCT_NOTE_ITEMS = {"수입산": "수입산", "국산": "국산", "조리전": "조리 전", "조리후": "조리 후"}
MEAL_KIT = "간편조리세트"


def strip_parentheses(text: str) -> str:
    while re.search(r"\([^()]*\)", text):
        text = re.sub(r"\([^()]*\)", "", text)
    return text.strip()


def rule_name_fct(official_name: str) -> str:
    """Draft display name for an FCT row: cooking states lead as modifiers, origin and cooking stage trail as a note."""
    prefixes, origins, parts = [], [], []
    for raw in (part.strip() for part in official_name.split(",")):
        key = re.sub(r"\s", "", strip_parentheses(raw))
        if key in FCT_STATE_PREFIX:
            if FCT_STATE_PREFIX[key]:
                prefixes.append(FCT_STATE_PREFIX[key])
        elif key in FCT_NOTE_ITEMS:
            origins.append(FCT_NOTE_ITEMS[key])
        else:
            parts.append(raw)
    kept = [part for i, part in enumerate(parts)
            if not any(strip_parentheses(part) and strip_parentheses(part) in later for later in parts[i + 1:])]
    name = " ".join(prefixes + kept) or official_name
    return name + (" (" + ", ".join(origins) + ")" if origins else "")


def rule_name_mfds(name: str) -> str:
    """Draft display name for an MFDS row. Names without an underscore stay as they are for photo name matching."""
    if "_" not in name:
        return name
    head, *rest = [part.strip() for part in name.split("_")]
    kit = MEAL_KIT in rest
    detail = " ".join(part for part in rest if part and part != MEAL_KIT)
    head_compact = re.sub(r"\s", "", head)
    last_word = head.split()[-1] if head.split() else ""
    if not detail:
        display = head
    elif head_compact in re.sub(r"\s", "", detail) or (last_word and last_word in detail):
        display = detail
    else:
        note = re.search(r"\s(\([^()]*\))$", detail)
        display = (detail[:note.start()] + " " + head + " " + note.group(1)) if note else detail + " " + head
    return display + (" (밀키트)" if kit else "")


def read_display_names(path: Path) -> dict[tuple[str, str], dict]:
    rows = read_table(path, ("출처", "식품코드", "원본이름", "화면이름", "근거"))
    result = {}
    for row in rows:
        key = (row["출처"], row["식품코드"])
        if (key in result or row["출처"] not in (SOURCE, FCT_SOURCE)
                or not all(row[k].strip() for k in ("식품코드", "원본이름", "화면이름", "근거"))
                or text_length(row["화면이름"]) > 50 or row["화면이름"] != row["화면이름"].strip()):
            raise CatalogError("Invalid display name override")
        if row["출처"] == SOURCE and "_" not in row["원본이름"]:
            raise CatalogError("MFDS names without an underscore stay for photo matching: " + row["식품코드"])
        result[key] = row
    return result


def display_name(source: str, code: str, original: str, overrides: dict, rule) -> tuple[str, str]:
    override = overrides.get((source, code))
    if override:
        if override["원본이름"] != original:
            raise CatalogError("Stale display name override: " + code)
        return override["화면이름"], "override"
    return rule(original), "rule"


def raise_unknown_overrides(overrides: dict, known: set, sources: set) -> None:
    """원본에 없는 식품코드의 보정은 오타일 수 있으므로 조용히 버리지 않고 실패시킨다."""
    unknown = sorted(code for (source, code) in overrides if source in sources and (source, code) not in known)
    if unknown:
        raise CatalogError("Display name overrides for unknown food codes: " + ", ".join(unknown))


def rename_mfds(rows: list[dict], overrides: dict) -> dict:
    basis = Counter()
    for row in rows:
        row["official_name"] = row["name"]
        row["name"], how = display_name(SOURCE, row["source_id"], row["name"], overrides, rule_name_mfds)
        if text_length(row["name"]) > 50:
            raise CatalogError("Display name too long: " + row["source_id"])
        basis["unchanged" if row["name"] == row["official_name"] else how] += 1
    raise_collisions("MFDS", rows, lambda row: (normalized_name(row["name"]), row["brand_name"]))
    return dict(sorted(basis.items()))


def raise_collisions(label: str, rows: list[dict], key) -> None:
    groups = defaultdict(list)
    for row in rows:
        groups[key(row)].append(row["source_id"] + " " + row["name"])
    collisions = [" / ".join(v) for v in groups.values() if len(v) > 1]
    if collisions:
        raise CatalogError(f"{label} display names collide ({len(collisions)}): " + "; ".join(collisions))


def apply_serving(item: dict, rules: list[dict], source: str,
                  decisions: list[dict] | None = None) -> None:
    if source == FCT_SOURCE and item.get("food_group") == "주류":
        return
    large_nonbrand = False
    reference_100g = False
    if source == SOURCE:
        weight = re.fullmatch(r"([0-9]+(?:\.[0-9]+)?)g", item.get("source_weight", ""))
        number = Decimal(weight[1]) if weight else None
        reference_100g = number == 100
        large_nonbrand = number is not None and number > 1000 and not item["source_id"].startswith("D2")
        meal_kit = "간편조리세트" in item["name"]
        if number is not None and number > 1000 and item["source_id"].startswith("D2"):
            rounded = (number / 2).quantize(Decimal("1"), rounding=ROUND_HALF_UP)
            if not 1 <= rounded <= 5000:
                raise CatalogError("Halved source serving outside DB range: " + item["source_id"])
            item["serving_grams"] = int(rounded)
            item["serving_basis"] = {"대상": BRAND_HALF_BASIS, "근거문서": "팀 가정(공식 근거 없음)",
                                     "근거위치": "2026-11-06 사용자 결정", "원본값": item["source_weight"]}
            return
        if number is not None and not reference_100g and not meal_kit and not large_nonbrand:
            if not 1 <= number <= 5000:
                raise CatalogError("Source serving outside DB range: " + item["source_id"])
            rounded = number.quantize(Decimal("1"), rounding=ROUND_HALF_UP)
            basis = "원본 식품중량(반올림)" if number != rounded else "원본 식품중량"
            item["serving_grams"] = int(rounded)
            item["serving_basis"] = {"대상": basis, "근거문서": "식약처 음식 DB",
                                     "근거위치": "식품중량", "원본값": item["source_weight"]}
            return
    matches, candidates = [], []
    for rule in rules:
        target = rule["대상"]
        exact = target == "FCT:code:" + item["source_id"]
        group = target == "FCT:group:" + item.get("food_group", "") + ":" + food_state(item.get("official_name", ""))
        prefix = target.startswith("MFDS:prefix:") and item["source_id"].startswith(target.split(":", 2)[2])
        pattern = target.startswith("MFDS:name:") and re.search(target.split(":", 2)[2], item["name"]) is not None
        fct_pattern = False
        if target.startswith("FCT:pattern:"):
            _, _, food_group, expression = target.split(":", 3)
            fct_pattern = food_group in ("*", item.get("food_group")) and re.search(expression, item.get("official_name", "")) is not None
        if (source == FCT_SOURCE and (exact or group or fct_pattern)) or (source == SOURCE and (prefix or pattern)):
            blocked = None
            if source == SOURCE and pattern:
                if large_nonbrand:
                    blocked = "1,000g 초과 비브랜드는 분류 대표값만 적용"
                elif reference_100g and rule.get("근거순위") not in ("①", "②", "제품 표시값(팀 확인)", "팀 결정(비움)"):
                    blocked = "100g 표기는 ①·② 또는 승인된 제품 표시값만 이름 규칙으로 적용"
            candidates.append((rule, blocked))
            if blocked:
                continue
            matches.append((int(rule.get("우선순위", 0 if exact else 1)), rule))
    if matches:
        priority = min(p for p, _ in matches)
        chosen = [r for p, r in matches if p == priority]
        if len(chosen) != 1:
            raise CatalogError("Ambiguous serving rules: " + item["source_id"])
        rule = chosen[0]
        if decisions is not None and len(candidates) > 1:
            decisions.append({"source_id": item["source_id"], "name": item["name"],
                              "selected": dict(rule),
                              "discarded": [{"rule": dict(other), "reason": blocked or "선택 규칙의 우선순위가 앞섬"}
                                            for other, blocked in candidates if other is not rule]})
        if rule["serving_grams"] or rule.get("근거순위") == "팀 결정(비움)":
            item["serving_basis"] = {k: v for k, v in rule.items() if k != "serving_grams" and v}
        if rule["serving_grams"]:
            item["serving_grams"] = int(rule["serving_grams"])
            if large_nonbrand:
                portions = int((number / item["serving_grams"]).quantize(Decimal("1"), rounding=ROUND_HALF_UP))
                item["serving_basis"]["환산"] = (
                    f"원본 {item['source_weight']}을 1인분 {item['serving_grams']}g으로 나눔(약 {portions}인분)")
                item["serving_basis"]["원본값"] = item["source_weight"]


def nutrition_anomalies(item: dict, *, skip_energy_check: bool = False) -> list[str]:
    values = [Decimal(n) for n in item["nutrition"]]
    reasons = []
    if sum(values[1:]) > 100:
        reasons.append("macro_sum_over_100g")
    calculated = 4 * values[1] + 4 * values[2] + 9 * values[3]
    if not skip_energy_check and abs(values[0] - calculated) > max(Decimal(20), values[0] * Decimal("0.2")):
        reasons.append("energy_difference")
    return reasons


def cultivar_groups(rows: list[dict]) -> list[tuple[dict, list[dict]]]:
    """Find cultivar/cultivation variants without merging parts or processing states."""
    plant_groups = {"곡류 및 그 제품", "감자류 및 전분류", "두류", "견과류 및 종실류",
                    "채소류", "버섯류", "과일류"}
    by_code = {r["source_id"]: r for r in rows}
    by_key = defaultdict(list)
    for row in rows:
        code = row["source_id"]
        if row["food_group"] in plant_groups and re.fullmatch(r"[A-Za-z0-9]{12}", code):
            by_key[(code[:4], code[7:], row["food_group"])].append(row)
    groups = []
    for key, candidates in sorted(by_key.items()):
        base = by_code.get(key[0] + "000" + key[1]) or min(
            candidates, key=lambda r: (len(r["official_name"].split(",")), len(r["official_name"]), r["source_id"]))
        if re.search(r"국수|당면|튀김|떡|두부|두유|과자|통조림|잼|주스|청$", base["official_name"]):
            continue
        base_tokens = [s.strip() for s in base["official_name"].split(",")]
        variants = []
        for row in sorted(candidates, key=lambda r: r["source_id"]):
            if row["source_id"] == base["source_id"]:
                continue
            tokens = [s.strip() for s in row["official_name"].split(",")]
            position, extra = 0, []
            for token in tokens:
                if position < len(base_tokens) and token == base_tokens[position]:
                    position += 1
                else:
                    extra.append(token)
            if position != len(base_tokens) or not extra:
                continue
            # Added ingredients, fortification, anatomy and processing are separate foods.
            if any(re.search(r"껍질|가식부|수입|중국산|미국산|국내산|염장|조미|냉동|소금|설탕|뼈|지방|"
                             r"분쇄|부위|가슴|다리|껍데기|잎|줄기|뿌리|과육|내장|첨가|강화|발아|"
                             r"구운|삶은|찐것|튀긴|데친|말린|볶은|건조|조리|분말", token) for token in extra):
                continue
            variants.append(row)
        if variants:
            groups.append((base, variants))
    return groups


def select_cultivars(rows: list[dict], accepted: list[dict], rejected: list[dict]) -> tuple[list[dict], list[dict]]:
    eligible = {r["source_id"]: r for r in accepted}
    reasons = {r["source_id"]: r["reason"] for r in rejected}
    decisions = []
    for base, variants in cultivar_groups(rows):
        candidates = [r for r in variants if r["source_id"] in eligible]
        if not candidates:
            continue
        base_code = base["source_id"]
        base_available = base_code in eligible or reasons.get(base_code) in ("mapped_duplicate", "normalized_duplicate")
        retained = base_code if base_available else min(r["source_id"] for r in candidates)
        removed = []
        for row in candidates:
            code = row["source_id"]
            if code == retained:
                continue
            item = eligible.pop(code)
            rejected.append({**row, "name": item["name"], "reason": "cultivar_variant",
                             "base_source_id": base_code, "retained_source_id": retained})
            removed.append(code)
        decisions.append({"base_source_id": base_code, "base_name": base["official_name"],
                          "base_status": "selected" if base_code in eligible else reasons.get(base_code, "unavailable"),
                          "retained_source_id": retained, "excluded_source_ids": removed})
    return sorted(eligible.values(), key=lambda r: r["source_id"]), decisions


def process_fct(rows: list[dict], names: dict, existing_names: list[str], rules: list[dict],
                overrides: dict | None = None) -> tuple[list[dict], dict]:
    overrides = overrides or {}
    existing = {normalized_name(n) for n in existing_names}
    basis = Counter()
    accepted, rejected, warnings = [], [], []
    serving_decisions = []
    mapped = 0
    for row in rows:
        name, group = row["official_name"], row["food_group"]
        mapping = names.get(row["source_id"])
        if mapping and mapping["공식이름"] != name:
            raise CatalogError("Stale FCT name mapping: " + row["source_id"])
        reason = None
        if "가루" in name:
            reason = "powder"
        else:
            reason = raw_fct_reason(name, group)
        if mapping and (FCT_SOURCE, row["source_id"]) in overrides:
            raise CatalogError("FCT code is in both name tables: " + row["source_id"])
        if mapping:
            display, how = mapping["화면이름"], "fct_names"
            mapped += 1
        else:
            display, how = display_name(FCT_SOURCE, row["source_id"], name, overrides, rule_name_fct)
        mock = {"식품명": display, "식품코드": "FCT", "식품기원명": "가정식(분석 함량)",
                "영양성분함량기준량": "100g", "업체명": "", "식품중량": "", "1인(회)분량 참고량": "",
                "데이터생성방법명": "", "데이터생성일자": "", "데이터기준일자": ""}
        mock.update(dict(zip(NUTRIENTS, row["nutrition"])))
        item, invalid = normalize(mock)
        reason = reason or invalid
        if not reason:
            anomalies = nutrition_anomalies(item, skip_energy_check=group == "주류")
            if anomalies:
                reason = "nutrition_anomaly"
                warnings.extend({"source_id": row["source_id"], "reason": r} for r in anomalies)
        if not reason and mapping and mapping["기존음식과같음"]:
            if normalized_name(mapping["기존음식과같음"]) not in existing:
                raise CatalogError("Mapped MFDS name absent from supplied names: " + row["source_id"])
            reason = "mapped_duplicate"
        if not reason and (normalized_name(display) in existing or normalized_name(name) in existing):
            reason = "normalized_duplicate"
        if reason:
            rejected.append({**row, "name": display, "reason": reason})
            continue
        item = {**row, "nutrition": item["nutrition"], "name": display, "brand_name": None,
                "catalog_source": FCT_SOURCE, "db_version": "10.4", "license": "KOGL-1"}
        item["name_basis"] = how
        apply_serving(item, rules, FCT_SOURCE, serving_decisions)
        accepted.append(item)
    accepted, cultivar_decisions = select_cultivars(rows, accepted, rejected)
    raise_collisions("FCT", accepted, lambda item: normalized_name(item["name"]))
    for item in accepted:
        basis["unchanged" if item["name"] == item["official_name"] else item["name_basis"]] += 1
    for item in accepted + rejected:
        item.pop("name_basis", None)
    return sorted(accepted, key=lambda r: r["source_id"]), {
        "source_rows": len(rows), "selected_rows": len(accepted), "excluded_rows": len(rejected),
        "serving_rule_decisions": [d for d in serving_decisions if d["source_id"] in {r["source_id"] for r in accepted}],
        "exclusions": dict(sorted(Counter(r["reason"] for r in rejected).items())),
        "mapped_rows": mapped, "selected_mapped_rows": sum(r["source_id"] in names for r in accepted),
        "duplicate_rows": sum(r["reason"] in ("mapped_duplicate", "normalized_duplicate") for r in rejected),
        "rejected": rejected, "warnings": warnings,
        "cultivar_decisions": cultivar_decisions, "name_basis": dict(sorted(basis.items())),
    }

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


def render_sql(rows: list[dict], sha256: str, fct_sha256: str | None = None) -> str:
    if not rows:
        raise CatalogError("Refusing to generate an empty snapshot")
    if any(r.get("catalog_source", SOURCE) not in (SOURCE, FCT_SOURCE) for r in rows):
        raise CatalogError("Unsupported catalog source")
    if not fct_sha256 and any(r.get("catalog_source") == FCT_SOURCE for r in rows):
        raise CatalogError("FCT SHA-256 is required for FCT SQL")
    statements = [
        "-- Generated by scripts/food_catalog/preprocess.py. Source SHA-256: " + sha256,
        "-- Commit as backend/src/main/resources/db/migration/R__meal_food_seed.sql; do not edit by hand.",
        "-- DML only: preserve IDs and existing meal snapshots; serialize catalog imports.",
        "CREATE TEMPORARY TABLE food_catalog_guard (ok INT NOT NULL CHECK (ok = 1));",
        "INSERT INTO food_catalog_guard VALUES (IF(GET_LOCK('kkugi.food.catalog', 30) = 1, 1, 0));",
        "START TRANSACTION;",
    ]
    sources = [SOURCE, FCT_SOURCE] if fct_sha256 else [SOURCE]
    if fct_sha256:
        statements[1:1] = ["-- RDA_FCT SHA-256: " + fct_sha256,
                           "-- 출처: 농촌진흥청 국가표준식품성분 DB 10.4 (Excel), 공공누리 제1유형(KOGL-1).",
                           "-- MFDS_FOOD 출처: 식품의약품안전처 전국통합식품영양성분정보(음식)표준데이터."]
    keys = [r["source_id"] for r in rows]
    if len(keys) != len(set(keys)):
        raise CatalogError("Source food codes overlap")
    for source in sources:
        codes = ",".join(sql_text(r["source_id"]) for r in rows if r.get("catalog_source", SOURCE) == source)
        if codes:
            statements.append(
                "INSERT INTO food_catalog_guard SELECT 0 FROM food WHERE source_id IN (" + codes
                + ") AND catalog_source IS NOT NULL AND catalog_source <> '" + source + "' LIMIT 1;"
            )
        statements.append("UPDATE food SET is_active = 0 WHERE catalog_source = '" + source + "';")
    for start in range(0, len(rows), 100):
        tuples = []
        for row in rows[start:start + 100]:
            metadata = json.dumps(row, ensure_ascii=False, sort_keys=True, separators=(",", ":"))
            values = [sql_text(row["source_id"]), sql_text(row["name"]), *row["nutrition"],
                      str(row.get("serving_grams", "NULL")), "1", sql_text(row["brand_name"]),
                      "'" + row.get("catalog_source", SOURCE) + "'", sql_text(metadata)]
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
             tie_break: str = "error", inspect_only: bool = False, *,
             fct_source: Path | None = None, fct_expected_rows: int | None = None,
             fct_expected_sha256: str | None = None, names_path: Path | None = None,
             serving_rules_path: Path | None = None, existing_names: list[str] | None = None,
             display_names_path: Path | None = None) -> dict:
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
        anomaly_reasons = nutrition_anomalies(item)
        if anomaly_reasons:
            exclusions["nutrition_anomaly"] += 1
            warnings.extend({"source_id": item["source_id"], "reason": reason}
                            for reason in anomaly_reasons)
            continue
        accepted.append(item)
    selected, decisions, unresolved = select(accepted, tie_break)
    rules = read_serving_rules(serving_rules_path or TABLE_ROOT / "serving_rules.csv")
    serving_decisions = []
    for item in selected:
        apply_serving(item, rules, SOURCE, serving_decisions)
    overrides = read_display_names(display_names_path or TABLE_ROOT / "display_names.csv")
    official_names = [r["name"] for r in selected]
    name_basis = rename_mfds(selected, overrides)
    # 외부 DB 이름 목록은 원본 이름이나 화면 이름 중 하나만 담으므로 원본에서 만든 두 이름을 항상 더한다
    mfds_names = official_names + [r["name"] for r in selected]
    report = {
        "source_sha256": expected_sha256, "source_rows": len(rows),
        "reference_dates": sorted(set(r["데이터기준일자"] for r in rows)),
        "eligible_rows": len(accepted), "selected_rows": len(selected),
        "exclusions": dict(sorted(exclusions.items())), "warnings": warnings,
        "tie_break": tie_break, "decisions": decisions, "unresolved": unresolved,
        "inspect_only": inspect_only, "name_basis": name_basis,
        "serving_rule_decisions": serving_decisions,
    }
    if fct_source:
        if fct_expected_rows is None or not fct_expected_sha256:
            raise CatalogError("FCT expected rows and SHA-256 are required")
        fct_rows = read_fct_source(fct_source.read_bytes(), fct_expected_rows, fct_expected_sha256)
        fct_selected, fct_report = process_fct(
            fct_rows, read_names(names_path or TABLE_ROOT / "fct_names.csv"),
            (existing_names or []) + mfds_names, rules, overrides)
        fct_report["source_sha256"] = fct_expected_sha256
        report["fct"] = fct_report
        selected += fct_selected
        report["total_selected_rows"] = len(selected)
    elif fct_expected_rows is not None or fct_expected_sha256:
        raise CatalogError("FCT source is required")
    known = {(SOURCE, r["식품코드"]) for r in rows}
    if fct_source:
        known |= {(FCT_SOURCE, r["source_id"]) for r in fct_rows}
    raise_unknown_overrides(overrides, known, {SOURCE, FCT_SOURCE} if fct_source else {SOURCE})
    used = {(r.get("catalog_source", SOURCE), r["source_id"]) for r in selected}
    report["unused_display_names"] = sorted(code for (source, code) in overrides if (source, code) not in used)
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
            (temporary / "R__meal_food_seed.sql").write_text(render_sql(selected, expected_sha256, fct_expected_sha256), encoding="utf-8", newline="\n")
        os.rename(temporary, output)
    finally:
        if temporary.exists():
            shutil.rmtree(temporary)
    return report


def inspect_fct(source: Path, output: Path, expected_rows: int, expected_sha256: str,
                names_path: Path, serving_rules_path: Path, existing_names: list[str],
                display_names_path: Path | None = None) -> dict:
    """Inspect FCT alone when the MFDS source is unavailable; never emit SQL."""
    if output.exists():
        raise CatalogError("Output directory already exists")
    rows = read_fct_source(source.read_bytes(), expected_rows, expected_sha256)
    overrides = read_display_names(display_names_path or TABLE_ROOT / "display_names.csv")
    raise_unknown_overrides(overrides, {(FCT_SOURCE, r["source_id"]) for r in rows}, {FCT_SOURCE})
    selected, report = process_fct(rows, read_names(names_path), existing_names,
                                   read_serving_rules(serving_rules_path), overrides)
    report.update(source_sha256=expected_sha256, inspect_only=True)
    output.parent.mkdir(parents=True, exist_ok=True)
    temporary = Path(tempfile.mkdtemp(prefix=".food-catalog-", dir=output.parent))
    try:
        for name, value in (("report.json", report), ("foods.json", selected)):
            (temporary / name).write_text(json.dumps(value, ensure_ascii=False, indent=2, sort_keys=True) + "\n", encoding="utf-8")
        os.rename(temporary, output)
    finally:
        if temporary.exists():
            shutil.rmtree(temporary)
    return report


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path)
    parser.add_argument("--output-dir", type=Path, required=True)
    parser.add_argument("--expected-rows", type=int)
    parser.add_argument("--expected-sha256")
    parser.add_argument("--fct-source", type=Path)
    parser.add_argument("--fct-expected-rows", type=int)
    parser.add_argument("--fct-expected-sha256")
    parser.add_argument("--fct-names", type=Path, default=TABLE_ROOT / "fct_names.csv")
    parser.add_argument("--serving-rules", type=Path, default=TABLE_ROOT / "serving_rules.csv")
    parser.add_argument("--display-names", type=Path, default=TABLE_ROOT / "display_names.csv")
    parser.add_argument("--existing-mfds-names", type=Path, help="External JSON array of MFDS display and official names from the DB (see README)")
    parser.add_argument("--tie-break", choices=("error", "source-id"), default="error")
    parser.add_argument("--inspect-only", action="store_true")
    args = parser.parse_args()
    try:
        existing = None
        if args.existing_mfds_names:
            existing = json.loads(args.existing_mfds_names.read_text(encoding="utf-8"))
            if not isinstance(existing, list) or any(not isinstance(n, str) or not n.strip() for n in existing):
                raise CatalogError("Expected a JSON array of nonempty MFDS names")
        if args.source:
            if args.expected_rows is None or not args.expected_sha256:
                raise CatalogError("MFDS expected rows and SHA-256 are required")
            report = generate(args.source, args.output_dir, args.expected_rows,
                              args.expected_sha256, args.tie_break, args.inspect_only,
                              fct_source=args.fct_source, fct_expected_rows=args.fct_expected_rows,
                              fct_expected_sha256=args.fct_expected_sha256, names_path=args.fct_names,
                              serving_rules_path=args.serving_rules, existing_names=existing,
                              display_names_path=args.display_names)
        elif args.inspect_only and args.fct_source and args.fct_expected_rows and args.fct_expected_sha256 and existing is not None:
            report = inspect_fct(args.fct_source, args.output_dir, args.fct_expected_rows,
                                 args.fct_expected_sha256, args.fct_names, args.serving_rules, existing,
                                 args.display_names)
        else:
            raise CatalogError("Supply MFDS source, or FCT inspection with expected identity and existing MFDS names")
    except (CatalogError, OSError, json.JSONDecodeError, csv.Error) as error:
        parser.exit(1, f"Food catalog generation failed: {error}\n")
    summary_keys = ("source_rows", "eligible_rows", "selected_rows", "total_selected_rows", "excluded_rows", "exclusions", "mapped_rows", "selected_mapped_rows", "duplicate_rows")
    summary = {k: report[k] for k in summary_keys if k in report}
    if "fct" in report:
        summary["fct"] = {k: report["fct"][k] for k in summary_keys if k in report["fct"]}
    print(json.dumps(summary, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
