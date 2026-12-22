# 按键落点纠错的模拟回放（不用真机）

**目的**：26 键按偏一个键时，想打的词要出得来、排得前；按得准的、打对的不能被纠错改掉。没有手机平板时也要能量出来改得好不好。

## 怎么模拟

- **键位**：`geom.json` 是 2026-12-17 在平板 SM-X800 横屏上量出的 26 个字母键（键帽外框）；`plan/meta.json` 里是每个键的触摸范围（键缝取中线）和中心。
- **落点**：每个想按的字母，在它的键中心周围按二维正态分布抽一个点，标准差 = k × 键距（横向 184.4 px、纵向行距 172.5 px）。点落在哪个键的范围里就算按了哪个键。
- **三档**：`plan/plan-n03.jsonl`、`n08`、`n15` 分别约 3%、8%、15% 的字母落到别的键（k = 0.214 / 0.259 / 0.306），268 句日常短句，种子固定。
- **更多句子**：`gen2.py SRC OUT clean|slip|wrong` 用同一套键位给任意「编号、全拼、目标」表抽落点。`clean` = 落到别的键就重抽（字母全对、落点仍有偏，用来查「打对的不许变」）；`slip` = 落在哪算哪；`wrong` = 有一个字母认错了键、端端正正按在旁边的键上（落点这时说明不了什么，**这一档必须一起量**：只按落点算代价时它会大幅变差）。
- **交给引擎的落点**（`sim.py`，格式同 app 的 `keyboard/TouchCosts.kt`）：每个字母一段，`按到的字母` + `可能想按的字母 + 代价×10`，代价 = log P(落点|按到的键) − log P(落点|那个键)，模型标准差默认 0.26 个键距（`--sigma` 可改，用来查模型估错时会不会变差）；邻键的代价最高约 `--slip`（默认 4.6，和没有落点时的固定代价一样）。

## 怎么跑

```
tools/ime_lab/host_replay/cloud_setup.sh <CyIME 仓库> <工作目录>     # 第一次约 20 分钟
CP=<工作目录>/cls; mkdir -p $CP; <工作目录>/hostcache/dependencies/javac -d $CP tools/ime_lab/android_replay/RimeEngine.java tools/ime_lab/host_replay/TouchProbe.java
LIB=$(python3 -c "import json; print(json.load(open('<工作目录>/paths.json'))['engine'])"); TPL=<工作目录>/tpl
python3 -I <仓库>/tools/ime_lab/touch_sim/sim.py cases <仓库>/tools/ime_lab/touch_sim/plan/plan-n08.jsonl c-n08.tsv
PROBE_CLASSES=$CP <仓库>/tools/ime_lab/touch_sim/run_probe.sh base-n08 $LIB c-n08.tsv plain $TPL
PROBE_CLASSES=$CP <仓库>/tools/ime_lab/touch_sim/run_probe.sh touch-n08 $LIB c-n08.tsv touch $TPL
python3 -I <仓库>/tools/ime_lab/touch_sim/score.py c-n08.tsv out-base-n08.tsv out-touch-n08.tsv   # 首选、前 4 加权分，按偏/没按偏分开
python3 -I <仓库>/tools/ime_lab/touch_sim/cmp.py c-n08.tsv out-base-n08.tsv out-touch-n08.tsv 20  # 逐句比，列出变差的
```

- `plain` = 不给落点，`touch` = 每键前交落点，`oraclenb` = 只允许把真正按偏的那个键纠回去（看「候选生成」本身缺不缺）。
- 一个探针进程大部分时间在等整句模型，两核机器上可以同时跑十个。
- 改了排序或纠错后的验收：打对的首选不变，按偏、认错键两类的首选和前 4 加权都不明显变差，不给落点时和改前逐字一样。

## 结果（2026-12-22，两核云端容器，真引擎，未真机）

首选正确的个数，改前（固定代价）→ 只按落点算（邻键代价不封顶）→ 现在（邻键代价最高 4.6）：

| 用例 | 改前 | 不封顶 | 现在 |
| --- | --- | --- | --- |
| 268 句，约 3% 字母按偏 | 155 | 162 | 159 |
| 268 句，约 8% | 107 | 111 | 111 |
| 268 句，约 15% | 51 | 62 | 65 |
| 268 句，有一个字母认错了键 | 133 | **84** | 132 |
| 800 个常用词，约 15% 字母按偏 | 407 | 431 | 422 |
| 800 个常用词，有一个字母认错了键 | 296 | **171** | 293 |
| 268 句、800 个常用词，全打对 | 189、800 | 不变 | 不变（首选一个没变） |

## 小鹤双拼（2026-12-22，两核云端容器，真引擎，未真机）

量的是「双拼也交落点」值不值得做：引擎这边本来就收落点（`nativeSetTouchCosts` 不看方案），只是键盘不交。

```
python3 -I tools/ime_lab/touch_sim/flypy_cases.py tools/ime_lab/touch_sim/plan/plan-n08.jsonl sp268.tsv   # 264 句（4 句读音对不上，不要）
python3 -I tools/ime_lab/touch_sim/gen2.py sp268.tsv c-wrong.tsv wrong                                       # 其余档同上
# 用户目录：tpl 复制一份，default.custom.yaml 的 schema_list 加 double_pinyin_flypy，删掉 build 后用 SeedReplay 部署一次
PROBE_CLASSES=$CP tools/ime_lab/touch_sim/run_probe.sh touch-wrong $LIB c-wrong.tsv touch $TPLSP . double_pinyin_flypy
```

只看按偏了的那些，首选对 / 前二 / 前五（800 个常用词取自雾凇 base 词库权重前 6000 里随机抽）：

| 用例 | 不给落点 | 给落点（邻键最高 4.6） | 最高 3.0 | 最高 2.0 |
| --- | --- | --- | --- | --- |
| 264 句，约 8% 字母按偏（188 句有偏） | 19 / 51 / 55 | 22 / 57 / 61 | 16 / 49 / 53 | 11 / 38 / 43 |
| 264 句，有一个字母认错了键 | 31 / 90 / 93 | 32 / 87 / 93 | 27 / 77 / 82 | 21 / 66 / 72 |
| 800 个常用词，约 15% 按偏（419 个有偏） | 28 / 235 / 322 | 38 / 275 / 354 | 37 / 265 / 349 | 37 / 258 / 348 |
| 800 个常用词，有一个字母认错了键 | 81 / 574 / 755 | **68 / 527 / 738** | 79 / 545 / 749 | 76 / 534 / 741 |
| 全打对的 264 句、800 词 | 186、748 | 不变 | 不变 | 不变 |

- **结论：双拼先不交落点。** 按偏的好一点，认错键的常用词变差（前二 574 → 527），过不了上面的验收；封顶调低，句子也一起变差。
- 双拼的纠错本来就弱：有一个字母认错键的句子，首选对的只有 31/264（26 键全拼 133/268）；只许纠回真正按偏的那个键（`oraclenb`）也只有 43/238。原因是双拼按偏了多半还是一个读得通的音节（wjtm 读成「玩天」），打出来的读音照「打对的拼音排第一」的规矩排在前面，纠回来的「三天」最多排第二（`jntm` 出「叫天｜今天」）。要让双拼按偏也首选就对，得改这条规矩，不是落点的事。

## 局限

- 只模拟「手指散布」这一种按偏；拼错、漏打、多打、按反顺序不在这里。
- 散布是圆的、各键一样，真人的指腹偏移（拇指往下偏、两边键更散）没模拟。
- 键位是平板横屏一种；手机竖屏键更窄，按偏比例会更高。
- 结果只能说明方向，不能当真机效果报告。
