#!/usr/bin/env python3
"""键盘外观几种半透明各量一遍：弹出、打字、收起一共花多少，放着不动还画不画，有没有卡住（#1440，安卓 11 上设成透明常卡死）。

    python3 -I scripts/look_cost.py --apk 包.apk --out 目录

每种外观做同样的事，和「不透明」比。模拟器没有真显卡，画面由处理器算，所以 surfaceflinger 的耗时能当「叠图有多贵」看，绝对数不能当真机的。
"""
import argparse
import random
import re
import sys
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from ui_fuzz import DATA, IME, PACKAGE, PREFS, Fuzz

CLEAR = {f"frosted_glass_{k}_{a}": 0.0 for k in ("background_opacity", "key_opacity") for a in ("dark", "light")}
CLEAR["frosted_glass_opacity_split"] = True
LOOKS = {
    "不透明": {"frosted_glass_enabled": False},
    "玻璃（默认浓淡）": {"frosted_glass_enabled": True},
    "玻璃（全透明）": {"frosted_glass_enabled": True, **CLEAR},
    "液态玻璃（全透明）": {"frosted_glass_enabled": True, "glass_liquid": True, **CLEAR},
    "整块键盘 30%": {"frosted_glass_enabled": False, "keyboard_opacity": 0.3},
    "不透明（再来一遍）": {"frosted_glass_enabled": False},
}


class Look(Fuzz):
    def style(self, values):
        d = self.d
        d.sh(f"am force-stop {PACKAGE}")
        text = re.sub(r"\s*<map\s*/>", "\n<map>\n</map>", d.sh(f"cat {PREFS}"))
        every = {k for look in LOOKS.values() for k in look} | {"setup_completed", "setup_guide_shown"}
        for name in every:
            text = re.sub(rf'\s*<\w+ name="{re.escape(name)}"[^>]*?(?:/>|>[^<]*</\w+>)', "", text)
        body = ""
        for name, v in {**values, "setup_completed": True, "setup_guide_shown": True}.items():
            body += f'    <{"boolean" if isinstance(v, bool) else "float"} name="{name}" value="{str(v).lower()}" />\n'
        self.write(PREFS, text.replace("</map>", body + "</map>"))
        self.fix_owner()
        d.sh(f"ime enable {IME}; ime set {IME}")

    def clock(self):
        """本应用、surfaceflinger 用掉的处理器时间（1/100 秒）。"""
        out = []
        for name in (PACKAGE, "surfaceflinger"):
            stat = self.d.sh(f"cat /proc/$(pidof {name} | cut -d' ' -f1)/stat").rsplit(")", 1)[-1].split()
            out.append(int(stat[11]) + int(stat[12]) if len(stat) > 12 else 0)
        return out

    def frames(self):
        info = self.d.sh(f"dumpsys gfxinfo {PACKAGE}", timeout=40)
        get = lambda p: int((re.search(p, info) or [0, -1])[1])
        return {"帧": get(r"Total frames rendered: (\d+)"), "慢帧": get(r"Janky frames: (\d+)"),
                "中位": get(r"50th percentile: (\d+)"), "九五": get(r"95th percentile: (\d+)"), "九九": get(r"99th percentile: (\d+)")}

    def memory(self):
        m = re.search(r"TOTAL PSS:\s*(\d+)|TOTAL\s+(\d+)", self.d.sh(f"dumpsys meminfo {PACKAGE}", timeout=40))
        return int(next(g for g in m.groups() if g)) // 1024 if m else 0

    def measure(self, name, values):
        d, rng = self.d, random.Random(7)
        self.schema, self.config, self.actions, self.rng = name, values, [], random.Random(3)
        self.style(values)
        if not self.open_field():
            self.log(name, "键盘没弹出来"); self.picture("no-" + str(self.episodes)); return
        time.sleep(6)
        self.picture(f"look-{self.episodes}")
        x0, y0, x1, y1 = self.region
        before, start = self.memory(), self.read_to
        d.sh(f"dumpsys gfxinfo {PACKAGE} reset"); a = self.clock(); t = time.time()
        for _ in range(self.o.rounds):
            lines = []
            for _ in range(8):
                lines.append(f"input tap {rng.randint(x0 + 20, x1 - 20)} {int(y0 + (y1 - y0) * rng.uniform(.3, .75))}")
            lines += ["sleep 0.4", "input keyevent KEYCODE_BACK", "sleep 0.5", f"input tap {self.field[0]} {self.field[1]}", "sleep 0.8"]
            d.sh("\n".join(lines), timeout=90)
        b, f, spent = self.clock(), self.frames(), time.time() - t
        up = self.wait_keyboard(8)
        time.sleep(5)
        d.sh(f"dumpsys gfxinfo {PACKAGE} reset"); c = self.clock(); time.sleep(15); e = self.clock(); idle = self.frames()
        self.check()
        with self.logfile.open("rb") as file:
            file.seek(start); raw = file.read(self.read_to - start).decode("utf-8", "replace")
        skipped = [int(n) for n in re.findall(r"Choreographer.*?Skipped (\d+) frames", raw)]
        slow = len(re.findall(r"Looper.*?Slow (?:dispatch|delivery)", raw))
        self.log(f"LOOK {name}：{spent:.0f} 秒，本应用 {(b[0] - a[0]) / 100:.1f} 秒，合成 {(b[1] - a[1]) / 100:.1f} 秒；帧 {f}；"
                 f"不动 15 秒：帧 {idle['帧']}，本应用 {(e[0] - c[0]) / 100:.2f} 秒，合成 {(e[1] - c[1]) / 100:.2f} 秒；"
                 f"跳帧最多 {max(skipped, default=0)}、共 {len(skipped)} 次，慢派发 {slow}；内存 {before} → {self.memory()} MB；键盘{'在' if up else '不在'}")
        self.episodes += 1

    def run(self):
        self.setup(); self.canary()
        for name, values in LOOKS.items():
            self.measure(name, values)
        self.log("RESULT 不同的问题", len(self.seen))
        return 0


if __name__ == "__main__":
    p = argparse.ArgumentParser()
    p.add_argument("--serial", default="emulator-5554"); p.add_argument("--apk", required=True); p.add_argument("--out", required=True)
    p.add_argument("--rounds", type=int, default=30); p.add_argument("--seed", type=int, default=1); p.add_argument("--pictures", type=int, default=9)
    p.add_argument("--models"); p.add_argument("--mapping"); p.add_argument("--retrace")
    look = Look(p.parse_args())
    try:
        code = look.run()
    finally:
        if getattr(look, "reader", None):
            look.reader.kill()
    sys.exit(code)
