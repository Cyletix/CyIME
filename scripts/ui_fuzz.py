#!/usr/bin/env python3
"""键盘乱点测试：装真的 Release 包（压缩混淆过的），在模拟器里照种子随机点、滑、长按键盘，换方案、换开关、转屏、切应用，查闪退和没响应。

    python3 -I scripts/ui_fuzz.py --apk 包.apk --seed 1 --minutes 50 --out 目录 [--models 目录] [--mapping mapping.txt]

单元测试和真引擎回放都不经过真的窗口和触摸；这个只管「会不会崩、会不会卡死、键盘还弹不弹得出来」，不管打得准不准。
每一局：停掉应用 → 随机换一个方案、随机拨十来个开关（和设置页写同样的键）→ 点开一个输入框 → 乱点一百多下 → 看日志。
同一处崩溃（栈顶几行相同）只报一次，报的时候带上这一局的开关和最后几十下动作。只连模拟器。
"""
import argparse
import base64
import io
import json
import random
import re
import subprocess
import sys
import time
from pathlib import Path

PACKAGE = "com.cyletix.cyime"
IME = f"{PACKAGE}/com.kingzcheung.xime.service.XimeInputMethodService"
DATA = f"/data/data/{PACKAGE}"
PREFS = f"{DATA}/shared_prefs/kime_settings.xml"
SOURCES = Path(__file__).resolve().parent.parent / "app/src/main/java"
SCHEMAS = ["rime_ice", "t9_pinyin", "pinyin_14jian", "double_pinyin_flypy", "wubi86", "stroke", "cyime_zhuyin", "cyime_english", "japanese",
           "japanese_kana", "cyime_cangjie", "wubi86_pinyin", "korean", "french"]
# 迁移标记、同意书、要联网的、和按键无关的不拨。
SKIP = re.compile(r"current_schema|migrat|_v\d+$|saved|setup|guide|consent|sync|auto_update|metered|prompt|transcribe|caption|plugin|license|merged|adopted|added|"
                  r"defaults|deduped|dismissed|sms|enter_sends|verbose|debug|android\.|\$|deployment|last_|^enabled$|^active$|^handled|report|easter|alert")
KEEP = {"bottom_punctuation_swipe_up_v3", "candidate_emoji_v2", "glide_typing_v2", "show_press_bubble_v2", "flick_direction_disc_v2", "qwerty_period_key_v2",
        "even_merged_keys"}
TARGETS = [
    ["-a", "android.intent.action.INSERT", "-t", "vnd.android.cursor.dir/contact"],
    ["-a", "android.intent.action.SENDTO", "-d", "sms:5550100"],
    ["-a", "android.intent.action.SENDTO", "-d", "sms:5550100"],
    ["-n", f"{PACKAGE}/com.kingzcheung.xime.MainActivity"],
]


class Device:
    def __init__(self, serial):
        if not serial.startswith("emulator-"):
            sys.exit("只在模拟器上跑")
        self.adb = ["adb", "-s", serial]

    def run(self, *args, timeout=120, data=None):
        try:
            done = subprocess.run([*self.adb, *args], input=data, capture_output=True, timeout=timeout)
            return done.stdout
        except subprocess.TimeoutExpired:
            return b""

    def sh(self, command, timeout=60):
        return self.run("shell", command, timeout=timeout).decode("utf-8", "replace")


def switches():
    """源码里 getBoolean(键, 默认值) 的键：改了名、加了新开关不用改这里。"""
    found = {}
    for path in SOURCES.rglob("*.kt"):
        text = path.read_text(encoding="utf-8")
        names = dict(re.findall(r'const val (\w+)\s*(?::\s*String)?\s*=\s*"([^"]+)"', text))
        for key, default in re.findall(r'getBoolean\(\s*([\w.]+|"[^"]+")\s*,\s*(true|false)\s*\)', text):
            name = key.strip('"') if key[0] == '"' else names.get(key.split(".")[-1])
            if name and (name in KEEP or not SKIP.search(name)):
                found.setdefault(name, default == "true")
    return found


class Fuzz:
    def __init__(self, options):
        self.o = options
        self.d = Device(options.serial)
        self.rng = random.Random(options.seed)
        self.out = Path(options.out)
        self.out.mkdir(parents=True, exist_ok=True)
        self.actions, self.config, self.seen, self.field = [], {}, {}, None
        self.size = (1080, 2400)
        self.region = None
        self.steps = self.episodes = self.no_keyboard = self.pictures = self.blind = 0

    # -- 设备 --------------------------------------------------------------
    def log(self, *words):
        print(time.strftime("%H:%M:%S"), *words, flush=True)

    def picture(self, name):
        data = self.d.run("exec-out", "screencap", "-p", timeout=30)
        if not data:
            return
        (self.out / f"{name}.png").write_bytes(data)
        if self.pictures >= self.o.pictures:
            return
        self.pictures += 1
        try:  # 附件不一定下得到：小图直接写进日志
            from PIL import Image
            image = Image.open(io.BytesIO(data)).convert("RGB")
            image.thumbnail((420, 420 * 3))
            small = io.BytesIO()
            image.save(small, "JPEG", quality=45)
            print(f"PICTURE {name} {base64.b64encode(small.getvalue()).decode()}", flush=True)
        except Exception as error:
            print("没有小图", error)

    def setup(self):
        d = self.d
        d.run("root"); time.sleep(3); d.run("wait-for-device")
        d.sh("settings put secure show_ime_with_hard_keyboard 1; settings put global hide_error_dialogs 1; settings put system accelerometer_rotation 0;"
             "settings put secure immersive_mode_confirmations confirmed; svc power stayon true; am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS")
        self.log(d.run("install", "-r", "-g", self.o.apk, timeout=600).decode().strip()[-60:])
        for _ in range(30):
            if IME in d.sh("ime list -a -s"):
                break
            time.sleep(1)
        self.log(d.sh(f"ime enable {IME}; ime set {IME}").strip())
        d.run("logcat", "-G", "8M"); d.run("logcat", "-c")
        self.follow()
        d.sh(f"am start -W -n {PACKAGE}/com.kingzcheung.xime.MainActivity")
        self.wait_deployed(240)
        d.sh(f"am force-stop {PACKAGE}")
        self.owner = d.sh(f"stat -c %u:%g {DATA}/files").strip()
        for source in sorted(Path(self.o.models).glob("t9_*")) if self.o.models else []:
            d.run("push", str(source), f"{DATA}/files/rime/{source.name}", timeout=600)
        custom = d.sh(f"cat {DATA}/files/rime/default.custom.yaml")
        have = {name.removesuffix(".schema.yaml") for name in d.sh(f"ls {DATA}/files/rime").split() if name.endswith(".schema.yaml")}
        listed = re.findall(r"^\s*- (?:\{\s*)?schema:\s*([\w]+)", custom, re.M)
        self.schemas = [s for s in SCHEMAS if s in have]
        first = re.search(r"^(\s*)- (?:\{\s*)?schema:.*\n", custom, re.M)
        if first:
            extra = "".join(f"{first[1]}- schema: {s}\n" for s in self.schemas if s not in listed)
            custom = custom[:first.start()] + first[0] + extra + custom[first.end():]
            self.write(f"{DATA}/files/rime/default.custom.yaml", custom)
        self.fix_owner()
        self.log("方案", self.schemas, "原来列着", listed)
        d.sh(f"am start -W -n {PACKAGE}/com.kingzcheung.xime.MainActivity")
        self.wait_deployed(300)
        self.switches = switches()
        self.log(len(self.switches), "个开关")

    def follow(self):
        """日志一直收进文件：每局现读一遍，机器忙时会超时读成空的，看着就像没崩。"""
        self.logfile = self.out / "logcat.txt"
        self.logfile.touch()
        self.reader = subprocess.Popen([*self.d.adb, "logcat", "-v", "brief", "-b", "crash,main,system"], stdout=self.logfile.open("ab"),
                                       stdin=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        self.read_to = getattr(self, "read_to", 0)

    def canary(self):
        """先故意让应用崩一次：这都查不出来，后面的「没崩」就不能算数。"""
        self.d.sh(f"am start -W -n {PACKAGE}/com.kingzcheung.xime.MainActivity")
        time.sleep(3)
        self.d.sh(f"am crash {PACKAGE}")
        time.sleep(5)
        self.schema, print_only = "故意崩一次", self.pictures
        found = self.check()
        self.seen, self.pictures = {}, print_only
        if not found:
            print("故意崩的那次没查出来：测试自己坏了，这次不算数", flush=True)
            sys.exit(3)
        self.log("故意崩的那次查得出来，开始")

    def wait_deployed(self, seconds):
        """部署完：build 目录里的文件一阵子没再变，进程也不忙。"""
        last, still, until = "", 0, time.time() + seconds
        while time.time() < until and still < 6:
            time.sleep(3)
            now = self.d.sh(f"ls -l {DATA}/files/rime/build 2>/dev/null | cksum; ls {DATA}/files/rime/build | wc -l")
            still = still + 1 if now == last and not now.strip().endswith("\n0") else 0
            last = now
        self.log("部署", " ".join(last.split()))

    def write(self, path, text):
        local = self.out / "push.tmp"
        local.write_text(text, encoding="utf-8")
        self.d.run("push", str(local), path)

    def fix_owner(self):
        self.d.sh(f"chown -R {self.owner} {DATA}/files {DATA}/shared_prefs; restorecon -R {DATA}")

    def configure(self):
        """停掉应用，直接写设置文件：和设置页拨开关写同样的键。"""
        d, rng = self.d, self.rng
        d.sh(f"am force-stop {PACKAGE}")
        text = d.sh(f"cat {PREFS}")
        chosen = {}
        if "<map" in text and self.episodes:  # 第一局用刚装好的样子
            for name in rng.sample(sorted(self.switches), min(rng.choice([4, 10, 20, 35]), len(self.switches))):
                chosen[name] = not self.switches[name] if rng.random() < 0.8 else self.switches[name]
            schema = rng.choice(self.schemas)
            text = re.sub(r"\s*<map\s*/>", "\n<map>\n</map>", text)
            for name in [*self.config, *chosen, "current_schema", "current_schema_dual", "setup_completed", "setup_guide_shown"]:
                text = re.sub(rf'\s*<\w+ name="{re.escape(name)}"[^>]*?(?:/>|>[^<]*</\w+>)', "", text)
            body = "".join(f'    <boolean name="{name}" value="{str(value).lower()}" />\n' for name, value in chosen.items())
            body += '    <boolean name="setup_completed" value="true" />\n    <boolean name="setup_guide_shown" value="true" />\n'
            body += f'    <string name="current_schema">{schema}</string>\n    <boolean name="current_schema_dual" value="true" />\n'
            self.write(PREFS, text.replace("</map>", body + "</map>"))
            self.fix_owner()
            self.config = chosen
            self.schema = schema
        else:
            self.schema = "默认"
        # 强行停止默认输入法，系统会把默认换回自带的键盘：不设回来，点的就是别人的键盘（第一次跑四个任务全是这样空过的）。
        d.sh(f"ime enable {IME}; ime set {IME}")
        d.sh(f"settings put system user_rotation {1 if rng.random() < 0.15 else 0}; cmd uimode night {'yes' if rng.random() < 0.3 else 'no'};"
             f"settings put system font_scale {rng.choice([1.0, 1.0, 1.0, 0.85, 1.3])}")

    # -- 输入框、键盘 ------------------------------------------------------
    def open_field(self):
        d = self.d
        self.target = self.rng.choice(TARGETS)
        # 通知栏拉下来了、开着相机：收起、回桌面，再从头开。桌面没停稳就开，安卓 13 上常又退回桌面（52526998147）
        started = d.sh("cmd statusbar collapse; input keyevent KEYCODE_HOME; sleep 2; am start -W -f 0x10008000 " + " ".join(self.target) + " 2>&1", timeout=40)
        if "Error" in started:
            self.log("打不开", " ".join(self.target), started.strip()[-200:])
        time.sleep(1.5)
        self.field, dump = None, ""  # 不拿上一局的位置去点
        for _ in range(6):
            dump = d.sh("rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; cat /sdcard/ui.xml", timeout=40)
            # 「给旧版安卓做的」「不是正式安装包」这类弹窗挡着输入框
            button = re.search(r'text="(?:OK|Got it|知道了|确定|Skip|跳过|Allow|While using the app|CANCEL|Cancel|DISCARD|Discard)"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', dump)
            if button:
                x0, y0, x1, y1 = map(int, button.groups())
                d.sh(f"input tap {(x0 + x1) // 2} {(y0 + y1) // 2}"); time.sleep(1)
                continue
            boxes = re.findall(r'class="[\w.]*(?:EditText|AutoCompleteTextView)"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', dump)
            if boxes:
                x0, y0, x1, y1 = map(int, self.rng.choice(boxes))
                self.field = ((x0 + x1) // 2, (y0 + y1) // 2)
                break
            time.sleep(1)
        self.tap_field()
        if self.wait_keyboard(12):
            return True
        # 是测试没点到输入框，还是真的弹不出来：当时在前面的窗口、屏幕上的字、系统记的输入法状态。
        self.log("没弹出来时", " ".join(d.sh("dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' | head -3; dumpsys input_method | "
                 "grep -E 'mInputShown|mServedView|mCurMethodId|mCurId|mShowRequested|mLastBindTime|mHaveConnection|mBoundToMethod' | head -9; "
                 f"settings get secure default_input_method; pidof {PACKAGE}", timeout=30).split())[:900])
        print("屏幕上", re.findall(r'(?:text|content-desc)="([^"]{1,40})"', dump)[:25], flush=True)
        return False

    def tap_field(self):
        if self.field:
            self.d.sh(f"input tap {self.field[0]} {self.field[1]}")

    def look(self):
        """键盘窗口能点的地方；没弹出来是 None。"""
        state = self.d.sh("dumpsys window InputMethod; echo ======; dumpsys input_method | grep -E 'mInputShown|mWindowVisible'; settings get secure default_input_method; wm size", timeout=30)
        size = re.findall(r"(\d+)x(\d+)", state.split("======")[-1])
        if size:
            w, h = map(int, size[-1])
            frame = re.search(r"mDisplayFrame=\[0,0\]\[(\d+),(\d+)\]|displayFrame=\[0,0\]\[(\d+),(\d+)\]", state)
            if frame:
                w, h = [int(v) for v in frame.groups() if v][:2]
            self.size = (w, h)
        if IME not in state.split("======")[-1] or not re.search(r"mInputShown=true|mWindowVisible=true", state):
            self.region = None
            return None
        found = re.findall(r"touchable region=SkRegion\((.*)\)", state)
        rects = [tuple(map(int, r)) for r in re.findall(r"\((\d+),(\d+),(\d+),(\d+)\)", found[0])] if found else []
        if rects:
            self.region = (min(r[0] for r in rects), min(r[1] for r in rects), max(r[2] for r in rects), max(r[3] for r in rects))
        else:
            w, h = self.size
            self.region = (0, int(h * 0.6), w, h - 60)
        return self.region

    def wait_keyboard(self, seconds):
        until = time.time() + seconds
        while time.time() < until:
            if self.look():
                return True
            time.sleep(0.7)
        return False

    # -- 乱点 --------------------------------------------------------------
    def batch(self):
        rng = self.rng
        x0, y0, x1, y1 = self.region
        y0 = max(y0, 140)  # 不碰状态栏
        w, h = x1 - x0, y1 - y0
        lines = []

        def point(top=0.2, bottom=1.0, left=0.0, right=1.0):
            return int(x0 + w * rng.uniform(left, right)), int(min(y0 + h * rng.uniform(top, bottom), y1 - 2))

        def pause(low, high):
            lines.append(f"sleep {rng.uniform(low, high):.2f}")

        for _ in range(rng.randint(6, 14)):
            kind = rng.random()
            if kind < 0.40:  # 打几个键
                for _ in range(rng.randint(1, 9)):
                    x, y = point(0.22, 0.98)
                    lines.append(f"input tap {x} {y}")
                if rng.random() < 0.4:
                    pause(0.2, 0.9)
            elif kind < 0.50:  # 候选栏
                x, y = point(0.0, 0.2)
                lines.append(f"input tap {x} {y}")
            elif kind < 0.55:
                a, b = point(0.0, 0.2), point(0.0, 0.2)
                lines.append(f"input swipe {a[0]} {a[1]} {b[0]} {b[1]} {rng.randint(40, 400)}")
            elif kind < 0.70:  # 在键上滑
                x, y = point()
                step = rng.choice([30, 80, 160, 400])
                lines.append(f"input swipe {x} {y} {max(1, x + rng.randint(-step, step))} {max(1, y + rng.randint(-step, step))} {rng.randint(30, 500)}")
            elif kind < 0.78:  # 长按
                x, y = point()
                lines.append(f"input swipe {x} {y} {x + rng.randint(0, 3)} {y} {rng.choice([450, 700, 1500])}")
            elif kind < 0.84:  # 长按再滑
                a, b = point(), point(0.0, 1.0)
                lines.append(f"input draganddrop {a[0]} {a[1]} {b[0]} {b[1]} {rng.randint(100, 900)}")
            elif kind < 0.88:  # 右下角一带连按：退格、回车、空格
                x, y = point(0.55, 0.98, 0.5, 1.0)
                lines += [f"input tap {x} {y}"] * rng.randint(2, 6)
            elif kind < 0.91:  # 面板里往下翻
                a, b = point(0.5, 1.0), point(0.0, 0.4)
                lines.append(f"input swipe {a[0]} {a[1]} {b[0]} {b[1]} {rng.randint(60, 250)}")
            elif kind < 0.935:  # 实体键盘
                lines.append("input keyevent " + " ".join(rng.choice(
                    ["KEYCODE_N", "KEYCODE_I", "KEYCODE_SPACE", "KEYCODE_DEL", "KEYCODE_ENTER", "KEYCODE_DPAD_LEFT", "KEYCODE_DPAD_DOWN", "KEYCODE_TAB",
                     "KEYCODE_1", "KEYCODE_SHIFT_LEFT", "KEYCODE_PAGE_DOWN", "KEYCODE_ESCAPE", "KEYCODE_A", "KEYCODE_COMMA"]) for _ in range(rng.randint(1, 6))))
            elif kind < 0.955 and self.field:  # 点输入框挪光标
                lines.append(f"input tap {self.field[0] + rng.randint(-80, 80)} {self.field[1]}")
            elif kind < 0.965:
                lines.append("input keyevent KEYCODE_BACK"); pause(0.2, 0.6)
            elif kind < 0.973:
                lines.append(f"settings put system user_rotation {rng.choice([0, 0, 1, 3])}"); pause(0.0, 1.2)
            elif kind < 0.980:
                lines.append("input keyevent KEYCODE_HOME"); pause(0.1, 0.8)
                lines.append("am start " + " ".join(self.target) + " >/dev/null 2>&1"); pause(0.3, 1.0)
            elif kind < 0.985:
                lines += ["input keyevent KEYCODE_SLEEP", "sleep 0.6", "input keyevent KEYCODE_WAKEUP", "wm dismiss-keyguard"]
            elif kind < 0.990:
                lines.append(f"cmd uimode night {rng.choice(['yes', 'no'])} >/dev/null")
            elif kind < 0.994:
                lines.append("am send-trim-memory " + PACKAGE + " RUNNING_CRITICAL")
            else:
                pause(0.5, 2.0)
        self.actions += lines
        self.steps += len(lines)
        self.d.sh("\n".join(lines), timeout=120)

    # -- 查日志 ------------------------------------------------------------
    def retrace(self, text):
        if not (self.o.mapping and self.o.retrace):
            return text
        try:
            done = subprocess.run([self.o.retrace, self.o.mapping], input=text.encode(), capture_output=True, timeout=120)
            return done.stdout.decode("utf-8", "replace") or text
        except Exception as error:
            return f"{text}\n（没还原：{error}）"

    def check(self):
        d = self.d
        time.sleep(1)
        with self.logfile.open("rb") as file:
            file.seek(self.read_to)
            raw = file.read()
        self.read_to += len(raw)
        raw = raw.decode("utf-8", "replace")
        if self.reader.poll() is not None or not raw:
            self.blind += 1
            self.log("这一局没收到日志")
            if self.reader.poll() is not None:
                self.follow()
        problems = []
        lines = raw.splitlines()
        java = [l for l in lines if re.match(r"E/AndroidRuntime", l)]
        blocks, current = [], []
        for line in java:
            body = re.sub(r"^E/AndroidRuntime\(\s*\d+\):\s?", "", line)
            if body.startswith("FATAL EXCEPTION") or body.startswith("*** FATAL"):
                current = [body]; blocks.append(current)
            elif blocks:
                current.append(body)
        problems += [("闪退", "\n".join(b)) for b in blocks if any(PACKAGE in l for l in b[:4])]
        native = [re.sub(r"^F/DEBUG\s*\(\s*\d+\):\s?", "", l) for l in lines if l.startswith("F/DEBUG")]
        if any(PACKAGE in l for l in native):
            problems.append(("原生闪退", "\n".join(native[:70])))
        for i, line in enumerate(lines):
            if f"ANR in {PACKAGE}" in line:
                trace = d.sh("f=$(ls -t /data/anr/* | head -1); sed -n '/\"main\" prio/,/^$/p' $f | head -45", timeout=30)
                reason = next((l for l in lines[i:i + 6] if "Reason:" in l), "")
                problems.append(("没响应", reason + "\n" + trace))
        for kind, text in problems:
            top = [re.sub(r":\d+\)|0x[0-9a-f]+|\d+", "", l.strip()) for l in text.splitlines() if l.strip().startswith(("at ", "#"))][:6]
            key = kind + "|".join(top or [text[:200]])
            self.seen[key] = self.seen.get(key, 0) + 1
            if self.seen[key] > 1:
                continue
            self.log("！！！", kind, "种子", self.o.seed, "第", self.episodes, "局 方案", self.schema)
            print(self.retrace(text)[:9000])
            print("开关", json.dumps(self.config, ensure_ascii=False))
            print("最后的动作\n  " + "\n  ".join(self.actions[-40:]), flush=True)
            self.picture(f"crash-{len(self.seen)}")
        return bool(problems)

    def run(self):
        self.setup()
        self.canary()
        until = time.time() + 60 * self.o.minutes
        while time.time() < until:
            if self.d.run("get-state", timeout=20).strip() != b"device":
                self.log("模拟器自己没了，停在这里：只算前面的局")
                self.episodes = max(0, self.episodes - 1)  # 它死的那一局不算
                break
            self.actions = []
            self.configure()
            if self.o.settings:  # 设置页和别的页面：系统自带的 monkey，只许待在本应用里
                self.schema = "设置页"
                seed = self.rng.randint(1, 10 ** 6)
                self.actions = [f"monkey -p {PACKAGE} -s {seed} --throttle 25 --pct-syskeys 0 --pct-appswitch 3 --pct-anyevent 0 --pct-rotation 2 "
                                "--ignore-crashes --ignore-timeouts --ignore-security-exceptions 4000"]
                self.steps += 4000
                done = self.d.sh(self.actions[0] + " 2>&1 | tail -3", timeout=400)
                self.log(" ".join(done.split())[:160])
                if self.episodes % 2 == 1:
                    self.picture(f"settings-{self.episodes}")
                self.check()
                self.log("第", self.episodes, "局 设置页 种子", seed)
                self.episodes += 1
                continue
            print("和默认不一样的开关", " ".join(f"{n}={'开' if v else '关'}" for n, v in self.config.items() if v != self.switches[n]), flush=True)
            shown = self.open_field()
            if not shown:
                self.no_keyboard += 1
                self.log("第", self.episodes, "局 键盘没弹出来", self.schema, self.target[-1], self.field)
                self.picture(f"no-keyboard-{self.episodes}")
                print("开关", json.dumps(self.config, ensure_ascii=False), flush=True)
            elif self.episodes in (0, 1, 3, 6):
                time.sleep(2)
                self.picture(f"start-{self.episodes}-{self.schema}")
                self.log("键盘在", self.region, "屏幕", self.size)
            for _ in range(self.o.batches if shown else 0):
                self.batch()
                if not self.look():
                    self.d.sh("cmd statusbar collapse; am start " + " ".join(self.target) + " >/dev/null 2>&1")
                    time.sleep(0.8)
                    self.tap_field()
                    if not self.wait_keyboard(5) and not self.open_field():
                        break
            if self.episodes % 8 == 2:
                self.picture(f"end-{self.episodes}-{self.schema}")
            self.check()
            memory = re.search(r"TOTAL PSS:\s*(\d+)|TOTAL\s+(\d+)", self.d.sh(f"dumpsys meminfo {PACKAGE}", timeout=40))
            self.log("第", self.episodes, "局", self.schema, len(self.config), "个开关", len(self.actions), "下",
                     "内存", (int(next(g for g in memory.groups() if g)) // 1024) if memory else "没有进程", "MB")
            self.episodes += 1
            if self.episodes == 6 and self.no_keyboard >= 5:
                self.log("前六局几乎都没弹出键盘，不往下跑了")
                break
        good = self.episodes - self.no_keyboard - self.blind
        self.log(f"RESULT 真点到、收到日志的 {good} 局。种子 {self.o.seed}：{self.episodes} 局 {self.steps} 下，没收到日志 {self.blind} 局，不同的问题 {len(self.seen)} 处，键盘没弹出来 {self.no_keyboard} 局")
        for key, count in self.seen.items():
            print(f"  {count} 次 {key[:300]}")
        if good < 3:
            print("真点到的局太少，这次不算数")
            return 2
        return 1 if self.seen else 0


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--serial", default="emulator-5554")
    parser.add_argument("--apk", required=True)
    parser.add_argument("--seed", type=int, default=1)
    parser.add_argument("--minutes", type=float, default=50)
    parser.add_argument("--batches", type=int, default=12)
    parser.add_argument("--pictures", type=int, default=10)
    parser.add_argument("--out", required=True)
    parser.add_argument("--settings", action="store_true", help="点设置页，不点键盘")
    parser.add_argument("--models")
    parser.add_argument("--mapping")
    parser.add_argument("--retrace")
    fuzz = Fuzz(parser.parse_args())
    try:
        code = fuzz.run()
    finally:
        if getattr(fuzz, "reader", None):
            fuzz.reader.kill()  # 不关掉它，任务到超时才结束
    sys.exit(code)


if __name__ == "__main__":
    main()
