"""코드 흐름 다이어그램용 .excalidraw 생성·렌더링 도구.

사용: 그림 스크립트에서 `from excalidraw_kit import *` 한 뒤 zone/box/arrow/text로 요소를 놓고
`save(경로_확장자_없이)`를 부른다. `<경로>.excalidraw`와 `<경로>.png`가 생긴다.
PNG는 headless Chrome에서 Excalidraw 0.17.6 exportToBlob으로 만든다(인터넷 필요: unpkg).
요소 목록 `els`는 모듈 전역이다. 스크립트 하나에서 그림 하나만 그리고 `save`는 한 번만 부른다.
"""
import base64, json, os, random, re, shutil, subprocess, sys, tempfile
from pathlib import Path

random.seed(513)
els = []
FONT = 2  # Helvetica 계열. 한글은 시스템 글꼴로 대체된다

# 팔레트: (선 색, 채움 색)
PURP, PURP_F = "#7c3aed", "#d0bfff"   # backend 클래스
BLUE, BLUE_F = "#2563eb", "#a5d8ff"   # ai·클라이언트 클래스
GREEN, GREEN_F = "#15803d", "#b2f2bb"  # 핵심 계산·도메인 로직
ORNG, ORNG_F = "#c2410c", "#ffd8a8"   # 외부 호출 어댑터, 외부 시스템
TEAL, TEAL_F = "#0f766e", "#c3fae8"   # 저장소, 다른 도메인
GRAY, GRAY_F = "#495057", "#e9ecef"   # 가짜·mock·현재 안 쓰는 경로
YEL_F = "#fff3bf"                     # 설정(properties, yml, env)
WHITE = "#ffffff"                     # 인터페이스·Protocol·스키마


def tw(s, fs):
    """글자 폭 추정. 한글은 fs, 나머지는 0.56fs."""
    return sum(fs * (1.0 if ord(ch) > 0x2E80 else 0.56) for ch in s)


def base(t, i, x, y, w, h, **kw):
    e = dict(id=i, type=t, x=x, y=y, width=w, height=h, angle=0,
             strokeColor=kw.pop("stroke", "#1e1e1e"),
             backgroundColor=kw.pop("bg", "transparent"),
             fillStyle="solid", strokeWidth=kw.pop("sw", 2),
             strokeStyle=kw.pop("style", "solid"), roughness=kw.pop("rough", 1),
             opacity=kw.pop("opacity", 100), groupIds=[], frameId=None,
             roundness=kw.pop("round", {"type": 3}),
             seed=random.randint(1, 2**31), version=1,
             versionNonce=random.randint(1, 2**31), isDeleted=False,
             boundElements=[], updated=1762236000000, link=None, locked=False)
    e.update(kw)
    els.append(e)
    return e


def text(i, x, y, s, fs=16, color="#1e1e1e", container=None):
    lines = s.split("\n")
    w = max(tw(l, fs) for l in lines)
    h = len(lines) * fs * 1.25
    if container:
        x = container["x"] + (container["width"] - w) / 2
        y = container["y"] + (container["height"] - h) / 2
        container["boundElements"].append({"type": "text", "id": i})
    return base("text", i, x, y, w, h, stroke=color, round=None, text=s,
                fontSize=fs, fontFamily=FONT,
                textAlign="center" if container else "left",
                verticalAlign="middle" if container else "top",
                containerId=container["id"] if container else None,
                originalText=s, lineHeight=1.25, autoResize=True)


def box(i, x, y, w, h, label, bg, stroke, fs=16):
    """클래스 상자. label 첫 줄은 클래스 이름, 둘째 줄은 역할 한 구절."""
    b = base("rectangle", i, x, y, w, h, bg=bg, stroke=stroke)
    text(i + "_t", 0, 0, label, fs, container=b)
    widest = max(tw(l, fs) for l in label.split("\n"))
    if widest > w - 16:
        # 콘솔 인코딩(cp949)에서 한글이 깨지므로 영문으로 남긴다. 추정치라 PNG에서 실제로 넘치는지 확인한다
        print(f"WARN box '{i}': text width ~{widest:.0f}px is close to box width {w}px", file=sys.stderr)
    return b


def zone(i, x, y, w, h, title, bg, stroke, color):
    """구역(backend, ai, 외부, infra). 반투명 배경과 왼쪽 위 제목."""
    base("rectangle", i, x, y, w, h, bg=bg, stroke=stroke, sw=1, opacity=45)
    text(i + "_t", x + 14, y + 10, title, 18, color)


FP = {"l": (0, 0.5), "r": (1, 0.5), "t": (0.5, 0), "b": (0.5, 1)}


def side(b, s):
    fx, fy = FP[s] if isinstance(s, str) else s
    return (b["x"] + b["width"] * fx, b["y"] + b["height"] * fy)


def arrow(i, a, sa, b, sb, label=None, color="#1e1e1e", dashed=False, via=None,
          labelseg=None, head="arrow"):
    """a의 sa 지점에서 b의 sb 지점으로. sa·sb는 'l','r','t','b' 또는 (fx, fy) 비율.

    via: 꺾이는 절대 좌표 목록. labelseg: 라벨을 놓을 선분 번호(기본 가운데).
    head: 'arrow'(호출·주입) 또는 'triangle'(구현, dashed=True와 함께).
    """
    (x1, y1), (x2, y2) = side(a, sa), side(b, sb)
    pts = [[0, 0]] + [[vx - x1, vy - y1] for vx, vy in via or []] + [[x2 - x1, y2 - y1]]
    xs = [p[0] for p in pts]
    ys = [p[1] for p in pts]
    fp = lambda s: list(FP[s] if isinstance(s, str) else s)
    e = base("arrow", i, x1, y1, max(xs) - min(xs), max(ys) - min(ys),
             stroke=color, style="dashed" if dashed else "solid",
             round=None, points=pts, lastCommittedPoint=None,
             startBinding={"elementId": a["id"], "focus": 0, "gap": 4, "fixedPoint": fp(sa)},
             endBinding={"elementId": b["id"], "focus": 0, "gap": 4, "fixedPoint": fp(sb)},
             startArrowhead=None, endArrowhead=head, elbowed=False)
    a["boundElements"].append({"type": "arrow", "id": i})
    b["boundElements"].append({"type": "arrow", "id": i})
    if label:
        k = labelseg if labelseg is not None else (len(pts) - 1) // 2
        mid = [(pts[k][0] + pts[k + 1][0]) / 2, (pts[k][1] + pts[k + 1][1]) / 2]
        lw, lh = tw(label, 14), 14 * 1.25
        horiz = abs(pts[k + 1][0] - pts[k][0]) >= abs(pts[k + 1][1] - pts[k][1])
        lx = x1 + mid[0] - lw / 2 if horiz else x1 + mid[0] + 6
        ly = y1 + mid[1] - lh - 3 if horiz else y1 + mid[1] - lh / 2
        base("text", i + "_t", lx, ly, lw, lh,
             stroke=color, round=None, text=label, fontSize=14, fontFamily=FONT,
             textAlign="center", verticalAlign="top", containerId=None,
             originalText=label, lineHeight=1.25, autoResize=True)
    return e


_HTML = """<!doctype html><html><head><meta charset="utf-8">
<script src="https://unpkg.com/react@18.2.0/umd/react.production.min.js"></script>
<script src="https://unpkg.com/react-dom@18.2.0/umd/react-dom.production.min.js"></script>
<script>window.EXCALIDRAW_ASSET_PATH="https://unpkg.com/@excalidraw/excalidraw@0.17.6/dist/";</script>
<script src="https://unpkg.com/@excalidraw/excalidraw@0.17.6/dist/excalidraw.production.min.js"></script>
</head><body><pre id="out">PENDING</pre><script>
const scene=__SCENE__;
(async()=>{try{
 const blob=await ExcalidrawLib.exportToBlob({elements:scene.elements,appState:{...scene.appState,exportBackground:true,exportScale:2},files:{},mimeType:"image/png",exportPadding:30});
 const r=new FileReader(); r.onload=()=>{document.getElementById("out").textContent=r.result;}; r.readAsDataURL(blob);
}catch(e){document.getElementById("out").textContent="ERR "+e.stack;}})();
</script></body></html>"""

_CHROMES = [r"C:\Program Files\Google\Chrome\Application\chrome.exe",
            r"C:\Program Files (x86)\Google\Chrome\Application\chrome.exe",
            os.path.join(os.environ.get("LOCALAPPDATA", ""), r"Google\Chrome\Application\chrome.exe"),
            "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome",
            shutil.which("google-chrome") or "", shutil.which("chromium") or ""]


def _find_chrome():
    """CHROME 환경 변수를 먼저 본다. 값을 줬는데 파일이 없으면 다른 후보로 넘어가지 않고 멈춘다."""
    given = os.environ.get("CHROME", "").strip()
    if given:
        if not os.path.exists(given):
            sys.exit(f"CHROME is set but the file does not exist: {given}")
        return given
    chrome = next((c for c in _CHROMES if c and os.path.exists(c)), None)
    if not chrome:
        sys.exit("Chrome not found. Set the CHROME environment variable to the Chrome executable path.")
    return chrome


def save(out_base):
    """<out_base>.excalidraw를 쓰고 <out_base>.png로 렌더링한다."""
    doc = {"type": "excalidraw", "version": 2, "source": "https://excalidraw.com",
           "elements": els, "appState": {"viewBackgroundColor": "#ffffff", "gridSize": None},
           "files": {}}
    scene = json.dumps(doc, ensure_ascii=False, indent=1)
    with open(out_base + ".excalidraw", "w", encoding="utf-8") as f:
        f.write(scene)
    chrome = _find_chrome()
    with tempfile.TemporaryDirectory() as tmp:
        html = os.path.join(tmp, "render.html")
        with open(html, "w", encoding="utf-8") as f:
            f.write(_HTML.replace("__SCENE__", scene))
        proc = subprocess.run([chrome, "--headless=new", "--disable-gpu", "--virtual-time-budget=60000",
                               "--dump-dom", Path(html).as_uri()],
                              capture_output=True, timeout=180)
    dom = proc.stdout.decode("utf-8", "replace")
    m = re.search(r'<pre id="out">(.*?)</pre>', dom, re.S)
    v = m.group(1) if m else None
    if not v or not v.startswith("data:image/png;base64,"):
        # 콘솔 인코딩(cp949)에서 한글이 깨지므로 오류 메시지는 영문으로 쓴다
        err = proc.stderr.decode("utf-8", "replace").strip()[-800:]
        sys.exit(f"PNG render failed (chrome exit {proc.returncode}). page: {(v or 'no output')[:500]}"
                 f"\nchrome stderr: {err or '(empty)'}\nCheck the internet connection to unpkg.com.")
    with open(out_base + ".png", "wb") as f:
        f.write(base64.b64decode(v.split(",", 1)[1]))
    print(f"{len(els)} elements -> {out_base}.excalidraw, {out_base}.png")
