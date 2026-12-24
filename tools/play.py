"""Plays the game by touch on a 1080x2400 phone emulator and keeps screenshots.

python tools/play.py <debug apk> <re-signed release apk> <output folder>
The boats sent off are read back from the app's own save, so a tap that only looks right does not pass.
What lies where is read from what the game tells a screen reader, and the rule is written again here to judge the game by.
"""
import re, subprocess, sys, time
from pathlib import Path

DEBUG, RELEASE, OUT = sys.argv[1], sys.argv[2], Path(sys.argv[3])
PKG = "com.jeiel85.jongibae.debug"; D = 2.625
OUT.mkdir(parents=True, exist_ok=True)

def adb(*a, raw=False):
    r = subprocess.run(["adb", *a], capture_output=True, check=True).stdout
    return r if raw else r.decode("utf-8", "replace")
def sh(c): return adb("shell", c)
def shot(name): (OUT / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p", raw=True)); print("shot", name, flush=True)
def save(): return sh(f"run-as {PKG} cat shared_prefs/play.xml 2>/dev/null || true")
def sent():
    """The cells of the boats sent off, in order, and how often a boat was stopped."""
    m = re.search(r'name="log">([^<]*)<', save()); cells, _, bumps = (m[1] if m else "").partition("|")
    return [int(c) for c in cells.split(",") if c], int(bumps or 0)
def number(): m = re.search(r'name="pond" value="(\d+)"', save()); return int(m[1]) if m else 1
def screen(tries=3):
    xml = sh("uiautomator dump /data/local/tmp/u.xml >/dev/null 2>&1; cat /data/local/tmp/u.xml 2>/dev/null; rm -f /data/local/tmp/u.xml")
    # Another app of the emulator that hangs puts its dialog over the game: it is told to wait, and the screen is read again.
    m = re.search(r'text="Wait"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if not m or not tries: return xml
    x0, y0, x1, y1 = map(int, m.groups()); sh(f"input tap {(x0 + x1) // 2} {(y0 + y1) // 2}"); time.sleep(1)
    return screen(tries - 1)
def drag(a, b, ms=260): sh(f"input swipe {int(a[0])} {int(a[1])} {int(b[0])} {int(b[1])} {ms}"); time.sleep(.5)
def tap(p): sh(f"input tap {int(p[0])} {int(p[1])}"); time.sleep(.7)
def check(ok, what, seconds=6):
    """ok may be a function: it is then asked again for a few seconds. The game writes its save a moment after the screen shows the change,
    and on a slow emulator that moment can outlast the pause after a tap."""
    if callable(ok):
        end = time.time() + seconds; good = ok()
        while not good and time.time() < end: time.sleep(.5); good = ok()
        ok = good
    print("ok" if ok else "FAILED", what, flush=True)
    if not ok: shot("failed"); raise SystemExit(what)
BULB = "한 척 띄워 주기"; W = 1080; bar, gap = 60 * D, 20 * D; top, low = 128, 63
def measure(xml):
    """Where things are is taken from the game's own screen: the bars of the emulator are not always there, and then everything lies a little lower."""
    global top, low, H, bulb, again
    b = re.search(rf'content-desc="{BULB}"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml); t = re.search(r'text="\d+번째 [^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if b and t and abs((int(b[1]) + int(b[3])) / 2 - (W - 40 * D)) < 4:
        low = round(2400 - 30 * D - (int(b[2]) + int(b[4])) / 2); top = round((int(t[2]) + int(t[4])) / 2 - 30 * D)
    H = 2400 - top - low; bulb = (W - 16 * D - 24 * D, 2400 - low - 30 * D); again = (bulb[0] - 48 * D, bulb[1])
    print("bars", top, low, flush=True)
def start(n=None):
    sh(f"am force-stop {PKG}")
    if n:
        xml = f'<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><int name="pond" value="{n}" /></map>'
        subprocess.run(["adb", "shell", f"run-as {PKG} sh -c 'mkdir -p shared_prefs; cat > shared_prefs/play.xml'"], input=xml.encode(), check=True)
    sh(f"am start -W -n {PKG}/com.jeiel85.jongibae.ui.MainActivity"); began = time.time()
    while "번째 연못" not in screen():
        if time.time() - began > 40: check(False, "the game came up")
    time.sleep(1); measure(screen())

adb("install", "-r", DEBUG)
sh("settings put global hide_error_dialogs 1")  # dialogs about other apps of the emulator would cover the game
sh("cmd overlay enable com.android.internal.systemui.navbar.gestural || true"); time.sleep(3)
start()

SIZES = [(4, 5), (5, 6), (5, 7), (6, 7), (6, 8), (7, 8), (7, 9), (8, 9), (8, 10)]   # three ponds of each
SIDE = {"위": 0, "오른": 1, "아래": 2, "왼": 3}; DX = (0, 1, 0, -1); DY = (-1, 0, 1, 0)
def pond(xml=None):
    """What lies on the pond, as the game tells a screen reader: boats, lily pads and currents by cell (x, y), and where to touch each."""
    boats, pads, flows, where = {}, set(), {}, {}
    for m in re.finditer(r'content-desc="(\d+)행 (\d+)열, ([^"]*)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml or screen()):
        cell = (int(m[2]) - 1, int(m[1]) - 1); what = m[3]; where[cell] = ((int(m[4]) + int(m[6])) / 2, (int(m[5]) + int(m[7])) / 2)
        if what == "연잎": pads.add(cell)
        elif what.endswith("종이배"): boats[cell] = SIDE[what.split("쪽")[0]]
        else: flows[cell] = SIDE[what.split("쪽")[0]]
    return boats, pads, flows, where
def leaves(cell, boats, pads, flows, size):
    """Whether the boat of a cell can sail off: the rule of the game, written again here from its description alone."""
    (x, y), d, seen = cell, boats[cell], set()
    while True:
        x += DX[d]; y += DY[d]
        if not (0 <= x < size[0] and 0 <= y < size[1]): return True
        if (x, y) in pads or (x, y) in boats or (x, y, d) in seen: return False
        seen.add((x, y, d)); d = flows.get((x, y), d)
def sort(n):
    """The boats of pond n that can leave now and those that cannot, with where to touch them."""
    size = SIZES[min((n - 1) // 3, len(SIZES) - 1)]; boats, pads, flows, where = pond()
    free = [c for c in boats if leaves(c, boats, pads, flows, size)]
    return free, [c for c in boats if c not in free], where, (boats, pads, flows), lambda c: c[1] * size[0] + c[0]

shot("1-start")
free, shut, where, (boats, pads, flows), index = sort(1)
check(len(boats) == 13 and not pads and not flows, f"the first pond tells of its {len(boats)} boats")
check(free and shut, f"{len(free)} of them have open water ahead and {len(shut)} have not")
tap(where[shut[0]]); check(lambda: sent() == ([], 1), "a boat with another in its way came back, and the bump was counted")
tap(where[free[0]]); check(lambda: sent() == ([index(free[0])], 1), "a boat with open water ahead sailed off")
check(lambda: free[0] not in pond()[0], "and the pond no longer tells of it")
tap(again); check(lambda: sent() == ([], 1), "the button brought it back")
tap(bulb); check(lambda: len(sent()[0]) == 1, "help sent one boat off"); helped = sent()[0]
start(); check(sent() == (helped, 1), "the pond is as it was after a restart")
for round in range(14):
    free, shut, where, _, index = sort(1)
    if not free: break
    before = len(sent()[0])
    if round == 1: sh(f"input tap {int(where[free[0]][0])} {int(where[free[0]][1])}"); shot("2-sailing"); time.sleep(.5)
    for c in free[round == 1:]: tap(where[c])   # all that can leave may leave in any order: a boat that goes is in nobody's way
    check(lambda: len(sent()[0]) == before + len(free), f"{len(free)} boats were sent off by touch")
check(lambda: len(sent()[0]) == 13 and sent()[1] == 1 and "다음 연못으로" in screen(), "the first pond was cleared by touch")
time.sleep(3); shot("3-done")
tap((540, 2400 - low - 24 * D - 28 * D)); time.sleep(1.5); check(lambda: number() == 2, "the next pond came")

for n in (2, 7, 12, 16, 22, 26):
    start(n)
    if n in (7, 12, 22):
        # The game and the rule as written here agree on every boat they are tried on, lily pads and currents included.
        free, shut, where, (boats, pads, flows), index = sort(n)
        check(bool(pads) and bool(flows) == (n >= 10), f"pond {n} tells of {len(boats)} boats, {len(pads)} lily pads and {len(flows)} currents")
        for c in shut[:8]: tap(where[c])
        check(lambda: sent() == ([], len(shut[:8])), f"none of {len(shut[:8])} boats without a way out left")
        for c in free: tap(where[c])
        check(lambda: sorted(sent()[0]) == sorted(index(c) for c in free), f"all {len(free)} boats with a way out left")
    else:
        for _ in range(5): tap(bulb)
    shot(f"pond-{n:02d}")
start(14); tap((1080 - 8 * D - 24 * D, top + 30 * D)); time.sleep(6); shot("4-album")
for size in ("2400x1080", "1080x420", "420x1080"):  # a phone on its side, and a sliver of a split screen both ways
    sh(f"wm size {size}"); time.sleep(3); start(21); shot(f"size-{size}")
    w, h = map(int, size.split("x"))
    for x, y in ((.3, .6), (.7, .8), (.5, .5), (.2, .5)): tap((x * w, y * h))
sh("wm size reset"); time.sleep(3); start(23)
print(sh(f"monkey -p {PKG} -s 7 --throttle 15 --pct-touch 45 --pct-motion 45 --pct-rotation 5 --pct-syskeys 0 --pct-appswitch 5 --ignore-security-exceptions 3000 2>&1 | tail -3"))
sh("cmd statusbar collapse")  # the monkey sometimes leaves the shade of the system open over the game
# Other apps on the emulator crash too, so keep every trace but judge only by this game's.
crashes = adb("logcat", "-b", "crash", "-d"); (OUT / "crashes.txt").write_text(crashes, "utf-8")
check(f"Process: {PKG}" not in crashes and f">>> {PKG} <<<" not in crashes, "the game never crashed"); print(adb("logcat", "-d", "-s", "Jongibae:W")[-300:])
adb("install", "-r", RELEASE); sh("am start -W -n com.jeiel85.jongibae/.ui.MainActivity"); time.sleep(4)
check("com.jeiel85.jongibae/" in sh("dumpsys activity activities | grep topResumed"), "the shrunk release build runs"); shot("5-release")
