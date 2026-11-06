"""train_classifier의 W09-a 보완 학습 키(S15P31E101-434 플랜 2.4, 427 T13). 합성 데이터와 작은 모델로 CPU에서 돈다."""

from __future__ import annotations

import csv
import json
import shutil
from pathlib import Path

import pytest

pytest.importorskip("torch")  # torch 없는 환경(CI verify-ml)에서는 이 파일 전체를 건너뛴다
import train_classifier as tc  # noqa: E402
from test_train_classifier import _make_dataset, _small_cfg  # noqa: E402


def _v2_dataset(tmp: Path, n_classes: int = 3) -> Path:
    """분할 v2 변환기 출력처럼 test 행이 없고 stats.json에 분할 v2 정보가 있는 합성 데이터셋."""
    ds = _make_dataset(tmp, n_classes=n_classes)
    with open(ds / "labels.csv", encoding="utf-8", newline="") as f:
        reader = csv.DictReader(f)
        fields, kept = reader.fieldnames, [r for r in reader if r["split"] != "test"]
    with open(ds / "labels.csv", "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=fields)
        w.writeheader()
        w.writerows(kept)
    (ds / "stats.json").write_text(json.dumps({"dataset_version": "aihub-union-split-v2+test", "split_version": "aihub-union-split-v2",
                                               "freeze_record_sha256": "f" * 64}), encoding="utf-8")
    return ds


def _w09a_cfg(ds: Path, name: str, **kw) -> dict:
    return _small_cfg(ds, name, dataset_labels_sha256=tc.sha256_file(ds / "labels.csv"), torch_threads=2, **kw)


def _trained_checkpoint(tmp_path: Path, ds: Path) -> tuple[Path, Path]:
    """작은 모델을 한 번 학습해 시작 가중치(best.pt)와 그 run의 classes.json을 만든다."""
    tc.train(_small_cfg(ds, "base"), tmp_path / "runs")
    out = tmp_path / "runs" / "base"
    return out / "best.pt", out / "classes.json"


def _init_cfg(ds: Path, name: str, ckpt: Path, classes: Path, **kw) -> dict:
    return _w09a_cfg(ds, name, init_checkpoint=str(ckpt), init_checkpoint_sha256=tc.sha256_file(ckpt),
                      init_classes_json=str(classes), **kw)


def test_init_checkpoint(tmp_path: Path):
    """D7: SHA가 다르거나 클래스 순서가 다르면 시작 전에 거부하고, 맞으면 가중치를 그대로 싣는다."""
    import torch

    ds = _v2_dataset(tmp_path)
    ckpt, classes = _trained_checkpoint(tmp_path, ds)
    codes = tc.class_codes(classes)
    good = _init_cfg(ds, "init", ckpt, classes)
    state = torch.load(ckpt, map_location="cpu", weights_only=True)
    loaded = tc.make_model(good, codes).state_dict()
    assert loaded.keys() == state.keys() and all(torch.equal(loaded[k], state[k]) for k in state)

    with pytest.raises(tc.ConfigError, match="SHA"):
        tc.make_model(dict(good, init_checkpoint_sha256="0" * 64), codes)
    reordered = tmp_path / "reordered.json"
    doc = json.loads(classes.read_text(encoding="utf-8"))
    reordered.write_text(json.dumps([dict(c, index=len(doc) - 1 - c["index"]) for c in doc]), encoding="utf-8")
    with pytest.raises(tc.ConfigError, match="순서"):
        tc.make_model(dict(good, init_classes_json=str(reordered)), codes)
    with pytest.raises(tc.ConfigError, match="init_checkpoint_sha256"):
        tc.validate_w09a(dict(good, init_checkpoint_sha256=None))
    with pytest.raises(tc.ConfigError, match="16진"):
        tc.validate_w09a(dict(good, init_checkpoint_sha256=1.2e34))


def _row(path: str, det: bool) -> tc.Row:
    return tc.Row(path, "C", "train", (10, 10, 50, 50), (100, 100), (12, 12, 48, 48) if det else None)


def test_det_crop_mix():
    """D8: 대응 상자가 없는 행은 늘 정답 상자, 있는 행은 확률대로 탐지 상자다. 같은 (seed, epoch)면 같은 선택이다."""
    rows = [_row("a", True), _row("b", False)]
    for prob in (0.5, 0.25):
        ds = tc.FoodDataset(rows, Path("."), {"C": 0}, None, 0.1, prob, seed=7)
        picks = [ds.pick_box(e * 2 + 0)[1] == rows[0].det_box for e in range(4000)]
        assert abs(sum(picks) / len(picks) - prob) < 0.03
        assert all(ds.pick_box(e * 2 + 1) == (1, rows[1].box) for e in range(200))
        again = tc.FoodDataset(rows, Path("."), {"C": 0}, None, 0.1, prob, seed=7)
        assert [again.pick_box(e * 2)[1] for e in range(100)] == [ds.pick_box(e * 2)[1] for e in range(100)]
    assert not tc.use_det_crop(1, 0, 0, 0.0) and tc.use_det_crop(1, 0, 0, 1.0)
    sampler = tc.EpochTaggedSampler(None, 5, seed=3)
    sampler.set_epoch(2)
    assert sorted(sampler) == [10, 11, 12, 13, 14] and len(sampler) == 5


def _write_crops(path: Path, ds: Path, code_override: str | None = None, extra: bool = False) -> Path:
    with open(ds / "labels.csv", encoding="utf-8") as f:
        train = [r for r in csv.DictReader(f) if r["split"] == "train"]
    lines = [{"source": "aihub74", "stem": r["stem"], "split": "train", "code": code_override or r["code"],
              "work_path": r["work_path"], "det_box": [22, 17, 98, 73], "iou": 0.9, "score": 0.5} for r in train[:4]]
    if extra:
        lines.append(dict(lines[0], work_path="work1024/none.jpg"))
    lines.append(dict(lines[0], split="val"))  # val 행은 학습에 쓰지 않는다
    path.write_text("".join(json.dumps(x) + "\n" for x in lines), encoding="utf-8")
    return path


def test_det_crop_source_in_training(tmp_path: Path):
    """D8: 크롭 원천 SHA·코드·행이 맞지 않으면 시작 전에 거부하고, 맞으면 혼합 학습이 끝까지 돈다."""
    ds = _v2_dataset(tmp_path)
    crops = _write_crops(tmp_path / "crops.jsonl", ds)
    cfg = _w09a_cfg(ds, "mix", det_crop_source=str(crops), det_crop_source_sha256=tc.sha256_file(crops), det_crop_prob=0.5)
    result = tc.train(cfg, tmp_path / "runs")
    assert result["pins"]["det_crop_source"] == tc.sha256_file(crops)
    with pytest.raises(tc.ConfigError, match="SHA"):
        tc.train(dict(cfg, name="x1", det_crop_source_sha256="0" * 64), tmp_path / "runs")
    bad = _write_crops(tmp_path / "bad.jsonl", ds, code_override="99999999")
    with pytest.raises(tc.ConfigError, match="코드"):
        tc.train(dict(cfg, name="x2", det_crop_source=str(bad), det_crop_source_sha256=tc.sha256_file(bad)), tmp_path / "runs")
    extra = _write_crops(tmp_path / "extra.jsonl", ds, extra=True)
    with pytest.raises(tc.ConfigError, match="학습 행에 없다"):
        tc.train(dict(cfg, name="x3", det_crop_source=str(extra), det_crop_source_sha256=tc.sha256_file(extra)), tmp_path / "runs")
    with pytest.raises(tc.ConfigError, match="det_crop_source"):
        tc.validate_w09a(_small_cfg(ds, "x4", det_crop_prob=0.5))


def test_distill_existing396_only():
    """427 T13: 증류 손실의 기울기는 교사 클래스에 대응하는 학생 logit에만 간다. 교사 입력은 교사 정규화로 바뀐다."""
    import torch

    torch.manual_seed(0)
    student = torch.randn(4, 10, requires_grad=True)
    teacher = torch.randn(4, 3)
    index = torch.tensor([7, 2, 5])
    tc.distill_loss(student, teacher, index, 2.0).backward()
    grad = student.grad.abs().sum(dim=0)
    outside = [i for i in range(10) if i not in index.tolist()]
    assert torch.all(grad[outside] == 0) and torch.all(grad[index] > 0)
    assert tc.distill_loss(teacher.clone(), teacher, torch.tensor([0, 1, 2]), 2.0).item() == pytest.approx(0, abs=1e-6)

    raw = torch.rand(2, 3, 4, 4)
    s_mean, s_std, t_mean, t_std = (0.48, 0.45, 0.40), (0.26, 0.26, 0.27), tc.IMAGENET_MEAN, tc.IMAGENET_STD
    x = (raw - torch.tensor(s_mean).view(1, 3, 1, 1)) / torch.tensor(s_std).view(1, 3, 1, 1)
    expected = (raw - torch.tensor(t_mean).view(1, 3, 1, 1)) / torch.tensor(t_std).view(1, 3, 1, 1)
    assert torch.allclose(tc.renormalize(x, s_mean, s_std, t_mean, t_std), expected, atol=1e-5)


def test_distill_mapping():
    """D9: 병합으로 사라진 교사 코드는 병합 뒤 코드로 맞추고, 학생에 없거나 겹치면 거부한다."""
    merges = tc.read_merges()
    assert merges["06013003"] == "07014002"
    student = ["01011001", "07014002", "09000001"]
    assert tc.teacher_index(["09000001", "06013003"], student, merges) == [2, 1]
    with pytest.raises(tc.ConfigError, match="없다"):
        tc.teacher_index(["01011001", "55555555"], student, merges)
    with pytest.raises(tc.ConfigError, match="겹친다"):
        tc.teacher_index(["06013003", "07014002"], student, merges)


def test_distill_training_runs(tmp_path: Path):
    """증류를 켠 작은 학습이 끝까지 돌고 교사 SHA를 결과에 남긴다."""
    ds = _v2_dataset(tmp_path)
    ckpt, classes = _trained_checkpoint(tmp_path, ds)
    cfg = _w09a_cfg(ds, "kd", distill_teacher=str(ckpt), distill_teacher_sha256=tc.sha256_file(ckpt),
                     distill_teacher_model="resnet18", distill_classes_json=str(classes), distill_weight=0.5)
    assert tc.train(cfg, tmp_path / "runs")["pins"]["distill_teacher"] == tc.sha256_file(ckpt)


def test_arm_stop_below_a0(tmp_path: Path, monkeypatch):
    """D10: 시작 가중치 val 대비 10‰ 하락은 계속, 넘으면 그 epoch 뒤 멈춘다. 분모가 달라도 정수로 비교한다."""
    assert not tc.below_by(500, 1000, 490, 1000, 10) and tc.below_by(500, 1000, 489, 1000, 10)
    assert not tc.below_by(50, 100, 196, 400, 10) and tc.below_by(50, 100, 195, 400, 10)

    ds = _v2_dataset(tmp_path)
    ckpt, classes = _trained_checkpoint(tmp_path, ds)
    real = tc.evaluate
    seq = iter([1000, 990, 989])  # A0, epoch 0(−10‰), epoch 1(−11‰)

    def fake(model, loader, device, amp):
        ev = real(model, loader, device, amp)
        c = next(seq, None)
        return ev if c is None else dict(ev, correct1=c, n=1000, top1=c / 1000)

    monkeypatch.setattr(tc, "evaluate", fake)
    cfg = dict(_init_cfg(ds, "stop", ckpt, classes, arm_stop_permille=10, save_epoch_checkpoints=True), epochs=3)
    result = tc.train(cfg, tmp_path / "runs")
    assert result["a0_val"]["correct"] == 1000 and result["stopped"] == {"reason": "arm_below_a0", "epoch": 1}
    history = json.loads((tmp_path / "runs/stop/history.json").read_text(encoding="utf-8"))
    assert len(history) == 2 and all("ckpt_sha256" in h for h in history)
    with pytest.raises(tc.ConfigError, match="init_checkpoint"):
        tc.validate_w09a(_small_cfg(ds, "x", arm_stop_permille=10))


def test_no_test_split_skips_test(tmp_path: Path):
    """분할 v2 변환기 출력처럼 test 행이 없으면 test 평가를 건너뛰고 결과에 null을 남긴다. image_root로 사진을 찾는다."""
    ds = _v2_dataset(tmp_path)
    images = tmp_path / "images"
    images.mkdir()
    shutil.move(str(ds / "work1024"), str(images / "work1024"))
    result = tc.train(_small_cfg(ds, "notest", image_root=str(images)), tmp_path / "runs")
    assert result["test_n"] == 0 and result["test_top1"] is None


# ----------------------------------------------------------------------------- 434 W1 리뷰 반영(F1·F2·F4·F9)


def test_v2_dataset_required(tmp_path: Path):
    """리뷰 F1: W09-a 기능이 켜지면 분할 v2 변환기 출력만 받는다. 거부하면 run 폴더를 만들지 않는다."""
    ds = _v2_dataset(tmp_path)
    ckpt, classes = _trained_checkpoint(tmp_path, ds)
    good = _init_cfg(ds, "ok", ckpt, classes)
    result = tc.train(good, tmp_path / "runs")
    assert result["pins"]["dataset_labels_csv"] == tc.sha256_file(ds / "labels.csv")
    assert result["pins"]["init_classes_json"] == tc.sha256_file(classes) and result["pins"]["freeze_record"] == "f" * 64

    def rejected(cfg: dict, match: str) -> None:
        with pytest.raises(tc.ConfigError, match=match):
            tc.train(cfg, tmp_path / "runs")
        assert not (tmp_path / "runs" / cfg["name"]).exists()

    rejected(dict(good, name="r1", dataset_labels_sha256="0" * 64), "SHA")
    stats = json.loads((ds / "stats.json").read_text(encoding="utf-8"))
    (ds / "stats.json").write_text(json.dumps({k: v for k, v in stats.items() if k != "split_version"}), encoding="utf-8")
    rejected(dict(good, name="r2"), "분할 v2")
    (ds / "stats.json").write_text(json.dumps(stats), encoding="utf-8")
    labels = (ds / "labels.csv").read_text(encoding="utf-8").splitlines()
    (ds / "labels.csv").write_text("\n".join(labels + [labels[-1].replace(",val,", ",test,")]) + "\n", encoding="utf-8")
    rejected(_init_cfg(ds, "r3", ckpt, classes), "test")
    sealed = tmp_path / "Vision-Sealed" / "ds"
    shutil.copytree(_v2_dataset(tmp_path / "s"), sealed)
    rejected(dict(_init_cfg(sealed, "r4", ckpt, classes), image_root=str(sealed)), "봉인")
    with pytest.raises(tc.ConfigError, match="dataset_labels_sha256"):
        tc.validate_w09a(dict(good, dataset_labels_sha256=None))


def test_arm_yaml_set_restricted():
    """리뷰 F2: W09-a 팔 yaml에서는 경로·SHA·seed만 --set으로 바꾼다. 학습 매개변수 덮어쓰기는 거부한다."""
    arm = Path(tc.__file__).parent / "configs" / "w09a_a1_r11_w12.yaml"
    sha_a, sha_b = "a" * 64, "b" * 64
    cfg = tc.load_config(arm, ["dataset_dir=d", "seed=43", "det_crop_source=c", "det_crop_source_sha256=" + sha_a,
                               "dataset_labels_sha256=" + sha_b,
                               "init_checkpoint=p", "init_checkpoint_sha256=" + sha_a, "init_classes_json=c"])
    assert cfg["seed"] == 43 and cfg["lr"] == pytest.approx(1e-4)
    for kv in ("lr=1e-3", "epochs=1", "det_crop_prob=0.9", "arm_stop_permille=50"):
        with pytest.raises(tc.ConfigError, match="경로·SHA·seed"):
            tc.load_config(arm, ["dataset_dir=d", kv])


def test_main_maps_training_config_error_to_2(tmp_path: Path):
    """리뷰 F9: 학습 시작 단계의 입력 불일치도 종료 코드 2다."""
    import yaml

    ds = _v2_dataset(tmp_path)
    ckpt, classes = _trained_checkpoint(tmp_path, ds)
    cfg = {k: v for k, v in _init_cfg(ds, "bad", ckpt, classes).items() if v is not None and k != "name"}
    cfg["init_checkpoint_sha256"] = "0" * 64
    path = tmp_path / "bad.yaml"
    path.write_text(yaml.safe_dump(cfg), encoding="utf-8")
    assert tc.main(["--config", str(path), "--out", str(tmp_path / "runs")]) == 2


def test_distill_loss_enters_total(tmp_path: Path, monkeypatch):
    """리뷰 F4(a): 증류 손실은 가중치를 곱해 총손실에 더해진다. 가중치 0이면 교사를 쓰지 않는다."""
    ds = _v2_dataset(tmp_path)
    ckpt, classes = _trained_checkpoint(tmp_path, ds)
    calls = []

    def big(student, teacher, index, temperature):
        calls.append(index.tolist())
        return student.float().sum() * 0 + 1000.0

    monkeypatch.setattr(tc, "distill_loss", big)
    kd = {"distill_teacher": str(ckpt), "distill_teacher_sha256": tc.sha256_file(ckpt), "distill_teacher_model": "resnet18",
          "distill_classes_json": str(classes)}
    on = tc.train(_w09a_cfg(ds, "on", distill_weight=0.5, **kd), tmp_path / "runs")
    loss_on = json.loads((tmp_path / "runs/on/history.json").read_text(encoding="utf-8"))[0]["train_loss"]
    assert calls and calls[0] == [0, 1, 2] and loss_on > 400 and on["pins"]["distill_classes_json"] == tc.sha256_file(classes)
    calls.clear()
    tc.train(_small_cfg(ds, "off", distill_weight=0.0), tmp_path / "runs")
    loss_off = json.loads((tmp_path / "runs/off/history.json").read_text(encoding="utf-8"))[0]["train_loss"]
    assert not calls and loss_off < 50


def test_teacher_gets_teacher_normalization(tmp_path: Path, monkeypatch):
    """리뷰 F4(b): 학생(CLIP 상수)과 교사(ImageNet 상수)의 정규화가 다르면 교사 입력은 교사 상수로 다시 정규화된다."""
    import timm
    import torch

    ds = _v2_dataset(tmp_path)
    ckpt, classes = _trained_checkpoint(tmp_path, ds)
    clip_mean, clip_std = (0.48145466, 0.4578275, 0.40821073), (0.26862954, 0.26130258, 0.27577711)
    real, made, seen = timm.create_model, [], {}

    def create(*args, **kwargs):
        model = real(*args, **kwargs)
        role = "student" if not made else "teacher"
        made.append(role)
        if role == "student":
            model.pretrained_cfg = {**model.pretrained_cfg, "mean": clip_mean, "std": clip_std}
        handle = None

        def hook(m, inp, r=role):  # 첫 순전파만 잡고 떼어 낸다(ONNX 내보내기에 걸리지 않게)
            seen.setdefault(r, inp[0].detach().float().clone())
            handle.remove()

        handle = model.register_forward_pre_hook(hook)
        return model

    monkeypatch.setattr(timm, "create_model", create)
    tc.train(_w09a_cfg(ds, "norm", distill_teacher=str(ckpt), distill_teacher_sha256=tc.sha256_file(ckpt),
                       distill_teacher_model="resnet18", distill_classes_json=str(classes), distill_weight=0.5), tmp_path / "runs")
    expected = tc.renormalize(seen["student"], clip_mean, clip_std, tc.IMAGENET_MEAN, tc.IMAGENET_STD)
    assert made[:2] == ["student", "teacher"]
    assert torch.allclose(seen["teacher"], expected, atol=1e-4) and not torch.allclose(seen["teacher"], seen["student"], atol=1e-2)


def test_getitem_crops_detected_box(tmp_path: Path):
    """리뷰 F4(c): 탐지 크롭이 뽑히면 `__getitem__`이 정답 상자가 아니라 탐지 상자 영역을 자른다."""
    from PIL import Image
    from torchvision import transforms as T

    im = Image.new("RGB", (100, 100), (0, 0, 255))
    im.paste((255, 0, 0), (0, 0, 50, 100))  # 정답 상자 영역은 빨강, 탐지 상자 영역은 파랑
    im.save(tmp_path / "a.png")
    row = tc.Row("a.png", "C", "train", (0, 0, 50, 100), (100, 100), (50, 0, 100, 100))
    for prob, index, channel in ((1.0, 3, 2), (0.0, 0, 0)):  # prob 1이면 색인에 epoch가 실린다(epoch 3, 행 0)
        x, _ = tc.FoodDataset([row], tmp_path, {"C": 0}, T.ToTensor(), 0.0, prob, seed=1)[index]
        assert x[channel].mean().item() == pytest.approx(1.0) and tuple(x.shape[1:]) == (100, 50)


def test_sampler_epoch_tags_and_inner_order(tmp_path: Path, monkeypatch):
    """리뷰 F4(d): 학습 샘플러가 epoch마다 색인 태그를 바꾸고, 안쪽 균형 샘플러에도 epoch를 넘겨 순서가 바뀐다."""
    ds = _v2_dataset(tmp_path)
    crops = tmp_path / "crops.jsonl"
    with open(ds / "labels.csv", encoding="utf-8") as f:
        train = [r for r in csv.DictReader(f) if r["split"] == "train"]
    crops.write_text("".join(json.dumps({"source": "aihub74", "stem": r["stem"], "split": "train", "code": r["code"],
                                         "work_path": r["work_path"], "det_box": [22, 17, 98, 73]}) + "\n" for r in train),
                     encoding="utf-8")
    seen: list[int] = []
    real = tc.FoodDataset.__getitem__

    def spy(self, i):
        if self.det_prob > 0:
            seen.append(i)
        return real(self, i)

    monkeypatch.setattr(tc.FoodDataset, "__getitem__", spy)
    cfg = _w09a_cfg(ds, "tag", det_crop_source=str(crops), det_crop_source_sha256=tc.sha256_file(crops), det_crop_prob=0.5,
                    class_balance_power=0.5)
    tc.train(dict(cfg, epochs=2), tmp_path / "runs")
    n = len(train)
    e0, e1 = [i for i in seen if i < n], [i - n for i in seen if n <= i < 2 * n]
    assert len(e0) == len(e1) == len(seen) // 2 == n  # 두 epoch 모두 태그가 붙고, 둘째 epoch는 n을 더한 색인이다
    assert e0 != e1  # 안쪽 BalancedDistributedSampler가 epoch마다 다른 순서를 낸다


# ----------------------------------------------------------------------------- 434 CPU 상한 W1 리뷰 반영(H2·H3)


def test_cpu_budget_enforced_for_w09a(tmp_path: Path):
    """H2: W09-a 기능을 켜면 torch_threads가 필요하고, 데이터 로더 + torch + interop 1이 48을 넘으면 시작 전에 거부한다.
    옛 팔 설정(num_workers 48, torch_threads 없음)은 경로를 주면 거부된다."""
    assert tc.TRAIN_CPU_BUDGET == 48 and set(tc.THREAD_ENV) == {
        "OMP_NUM_THREADS", "MKL_NUM_THREADS", "OPENBLAS_NUM_THREADS", "NUMEXPR_NUM_THREADS"}
    ds = _v2_dataset(tmp_path)
    base = _w09a_cfg(ds, "b", init_checkpoint="x", init_checkpoint_sha256="a" * 64, init_classes_json="c")
    tc.check_cpu_budget(dict(base, num_workers=39, torch_threads=8))
    for over in ({"num_workers": 40, "torch_threads": 8}, {"torch_threads": None}, {"torch_threads": 0}):
        with pytest.raises(tc.ConfigError, match="torch_threads|CPU 상한"):
            tc.check_cpu_budget(dict(base, **over))
    tc.check_cpu_budget(_small_cfg(ds, "plain"))  # W09-a 기능이 꺼진 기존 학습은 그대로 돈다
    old = Path(tc.__file__).parent / "configs" / "w09a_a1_r11.yaml"
    with pytest.raises(tc.ConfigError, match="torch_threads"):
        tc.load_config(old, ["dataset_dir=d", "dataset_labels_sha256=" + "b" * 64, "init_checkpoint=p",
                             "init_checkpoint_sha256=" + "a" * 64, "init_classes_json=c", "det_crop_source=s",
                             "det_crop_source_sha256=" + "c" * 64])
    with pytest.raises(tc.ConfigError, match="CPU 상한"):  # 경로를 dict로 바로 넘겨도 학습 폴더를 만들기 전에 막는다
        tc.train(dict(base, name="over", num_workers=40, torch_threads=8), tmp_path / "runs")
    assert not (tmp_path / "runs" / "over").exists()


def test_training_records_runtime_and_threads(tmp_path: Path):
    """H2·H3: 학습은 torch 스레드를 설정 값으로 정하고 결과에 실행 때의 CPU 설정을 남긴다. ONNX 검증 세션도 스레드를 정한다."""
    import torch

    ds = _v2_dataset(tmp_path)
    ckpt, classes = _trained_checkpoint(tmp_path, ds)
    result = tc.train(_init_cfg(ds, "rt", ckpt, classes), tmp_path / "runs")
    rt = result["runtime"]
    assert rt["torch_threads"] == 2 == torch.get_num_threads() and rt["num_workers"] == 0
    assert set(rt["env"]) == {"OMP_NUM_THREADS", "MKL_NUM_THREADS", "OPENBLAS_NUM_THREADS", "NUMEXPR_NUM_THREADS"}
    assert tc.VERIFY_ORT_THREADS == 8 and result["onnx_max_abs_diff"] < 1e-3
