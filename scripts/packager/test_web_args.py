"""图形界面点「用这个」再打包，和命令行 --preset 选的要是同一套东西（要有 node；没有就跳过）。

图形界面以前把预设里的几项漏在半路：整句重排模型没带上（长句首选差一大截）、老人包和朋友包没按各自的规格构建和检查。
"""
import json
import shutil
import subprocess
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import cyime_packager as cp

HERE = Path(__file__).resolve().parent
CONFIG = json.loads((HERE / "config.json").read_text(encoding="utf-8"))
SCRIPT = """
const html = require('fs').readFileSync(process.argv[1], 'utf8'), info = JSON.parse(process.argv[2]);
const take = name => { const at = html.indexOf('function ' + name + '('); return html.slice(at, html.indexOf('\\n}', at) + 2); };
const state = JSON.parse(process.argv[3]), save = () => {}, render = () => {};
const pick = new Function('state', 'info', 'save', 'render', 'const offlineIds = () => state.offline_ids || [];' +
  take('applyPreset') + take('buildArgs') + 'if (info.pick) applyPreset(info.pick); return buildArgs();');
console.log(JSON.stringify(pick(state, info, save, render)));
"""


@unittest.skipUnless(shutil.which("node"), "没有 node")
class WebArgumentsTest(unittest.TestCase):
    OFFLINE = [{"id": i} for i in sorted({i for p in CONFIG["presets"].values() for i in p.get("offline_ids", [])} | {"extra"})]

    def args(self, state, pick=None):
        info = {"presets": CONFIG["presets"], "offline": self.OFFLINE, "pick": pick}
        out = subprocess.run(["node", "-e", SCRIPT, str(HERE / "web/index.html"), json.dumps(info), json.dumps(state)],
                             capture_output=True, text=True, encoding="utf-8", check=True).stdout
        return json.loads(out)

    def options(self, args):
        seen = {}
        original = cp.build_options_from_args
        class Stop(Exception):
            pass
        def catch(parsed, config):
            seen["options"] = original(parsed, config)
            raise Stop
        cp.build_options_from_args = catch
        try:
            cp.main(args)
        except Stop:
            pass
        finally:
            cp.build_options_from_args = original
        return seen["options"]

    def test_every_preset_builds_the_same_from_the_window_and_the_command_line(self):
        for name in CONFIG["presets"]:
            with self.subTest(preset=name):
                window = vars(self.options(self.args({}, name)))
                command = vars(cp.BuildOptions(**cp.apply_preset(name, CONFIG)))
                normal = lambda key, value: None if key.startswith("t9_") and value == "none" else value
                for key in ("build_type", "offline_models", "offline_ids", "t9_model", "t9_rerank", "t9_second", "exclude_dicts",
                            "install", "push_banks", "audience", "dev_tools", "private_gloss", "cylm"):
                    self.assertEqual(normal(key, command[key]), normal(key, window[key]), key)

    def test_settings_saved_before_the_rerank_model_was_passed_on(self):
        self.assertEqual("@best_public", self.options(self.args({"t9_model": "words.lm"})).t9_rerank)
        self.assertEqual("none", self.options(self.args({"t9_model": "none", "t9_rerank": "@best_public"})).t9_rerank)

    def test_choosing_an_ordinary_package_after_the_elder_one_forgets_the_audience(self):
        elder = {"audience": "elder", "t9_model": "@best_private", "install": False}
        self.assertEqual("elder", self.options(self.args(elder)).audience)
        self.assertEqual("", self.options(self.args(elder, "完整发布包")).audience)


if __name__ == "__main__":
    unittest.main()
