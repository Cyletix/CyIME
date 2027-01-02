# 独立整句评测（公开对话语料，不用真机）

**目的**：改整句排序、重排模型之前和之后，用同一批没参与过训练的句子，在真引擎上量九键、14 键、26 键全拼、小鹤双拼「首选对不对」。

## 语料

- CrossWOZ（Zhu 等 2020，Apache-2.0）的用户和客服话语，取自 PyPI 上 ConvLab-3 3.0.1 源码包（`convlab`，Apache-2.0）里的 NLG 模板。只用 PyPI 下载，不用别的网站。
- 话题偏出行（订酒店、找餐馆、问景点），口语，不是闲聊。闲聊另有 `fixtures/daily_chat_*`，两个一起看。
- 只用来量，**不许**进词库、训练文本或安装包。整句模型的训练文本是 LCCC，和它不重合。
- `build_set.py` 切成 4–14 个汉字的分句，去重；词库读音和 pypinyin 按上下文读出的读音逐字一致才留（避免多音字标错）。按文字的哈希分成两半：`tune` 调参用，`final` 只用来记改前改后的数。
- 2026-12-22：82351 条话语 → 43230 个分句（`final` 21639，其中用户 14513、客服 7126）。读音不一致丢掉 745 个。

- `shop-cases.tsv`（2026-12-28，`build_shop_set.py`）：网购、快递、退换货、客服这类话，SnowNLP 自带的购物评论（PyPI `snownlp` 0.12.3，MIT）里带「发货、到货、下单、收货、客服……」的 4–14 字分句，795 句，两半照同一个哈希分。别的几套几乎没有这类话，整句模型又是聊天训的。`request.json` 里写 `"cases": "shop-cases.tsv"`，`"half": "all"`。同样只用来量

- `everyday-cases.tsv`（2026-12-29，`build_everyday_set.py`）：Tatoeba 的中文例句（tatoeba.org，CC BY 2.0 FR），4–20 字的分句 8.9 万句，两半照同一个哈希分。上面几套调了一百多次，这一套谁都没调过，**拿来看有没有调偏**，别拿它挑参数。`request.json` 里写 `"cases": "everyday-cases.tsv"`，`"every": 4` 约一万句

- `wechat-cases.tsv`（2026-12-29，`build_wechat_set.py`）：照现在的人发微信的说法自己写的 1128 句（约人、上班、快递、看病、带娃、租房、吵架安慰、网络说法）。`"cases": "wechat-cases.tsv"`，`"half": "all"`。`tune` 半逐句看过错在哪，`final` 半只记数。34 MB 重排、开发分支 `25985c594`：九键 84.8%、14 键 88.6%、26 键 93.6%；加第二个模型 85.8 / 88.7 / 94.4%

- `life-cases.tsv`（2026-12-29，`build_life_set.py`）：过日子说的话 12 个话题各 120 句（学校、带娃、装修、搬家家居、健身减肥、养生身体、做饭、宠物、出游、游戏追剧、农村老家、开车骑车），写的人没看过词表和规则。`"cases": "life-cases.tsv"`。`tune` 半逐句看过错在哪，`final` 半只记数
- `term-cases.tsv`、`termlist-cases.tsv`（2027-01-02，`build_term_set.py`）：句子里夹着三个字以上的专门词。前一份手写 165 句（药、病、化学材料、地方、办事技术、吃用动植物），后一份从词典照词尾抽 300 个词、各套一句常说的话，多半是词组模型没见过的。`"cases": "termlist-cases.tsv"`。`tune` 半定过数，`final` 半只记数

- `season-cases.tsv`（2027-01-02，`build_season_set.py`）：过年、上班、找工作、感情、理财、看球、电脑手机、办事、天气、聚会十类平常话 600 句，写的时候没看过词表和引擎。`tune` 半逐句看过错在哪，`final` 半只记数。`"cases": "season-cases.tsv"`
- `desk-cases.tsv`（同日，`build_desk_set.py`）：353 个办事、理财、请假、抢票的词各写两句，`modern_words.h` 的 `kDeskWords` 是照 `tune` 半挑的；`final` 半是同一批词另写的句子

- `campus-cases.tsv`（同日，`build_campus_set.py`）：校园、打游戏、二手买卖、追剧、同事之间、穿搭、旅行、心情、吐槽、群通知、点菜、人情往来十二类平常话 600 句，写的时候没看过词表和引擎。`tune` 半逐句看过错在哪，`final` 半只记数
- `office-cases.tsv`（同日，`build_office_set.py`）：欠款借贷、单位办事、看病、家里用的东西 129 个词各写四句。词是拿公开词频和词组模型比出来的。`tune` 半用来挑词，`final` 半由没看过结果的人另写，只记数
- `de-piece-cases.tsv`（同日，`build_de_piece_set.py`）：前面的字已经上屏，从「的、得、地」接着打的一段（做｜得很好）

- `number-talk-cases.tsv`（2026-12-29，`build_number_talk_set.py`）：平常说话里用拼音打的数（价钱零头、工资、身高体重、打折、楼层、日期、比分）和听着像数其实不是的，自己写的。`"cases": "number-talk-cases.tsv"`，`"half": "all"`。`tune` 半照着定过规则，`final` 半只记数

- `counter-cases.tsv`（2026-12-29，`build_counter_set.py`）：照每条规则的条件**反着写**的平常话，规则不该动它们，自己写的。公开语料「一句没变」看不出误伤，**新加或放宽规则先往这里加几十句再量**。`"cases": "counter-cases.tsv"`，`"half": "all"`

- `long-cases.tsv`（2026-12-23）：一整句话去掉句中标点连着打，15–28 字，两半共 5519 句，挨着店名、价格空缺的半截话不要。`request.json` 里写 `"cases": "long-cases.tsv"`。4–14 字的分句看不出「好句子半路被丢掉」，长句才看得出。

## 怎么跑

```
tools/ime_lab/host_replay/cloud_setup.sh <仓库> <工作目录>         # 第一次约 20 分钟，要带 t9_rerank.vocab
pip install --break-system-packages pypinyin                       # 只有建用例时要
curl -L -o convlab.tar.gz https://files.pythonhosted.org/packages/source/c/convlab/convlab-3.0.1.tar.gz
python3 -I tools/ime_lab/public_eval/build_set.py convlab.tar.gz <工作目录>/chinese/build/generated/chinese-assets/rime_ice <工作目录>/eval
python3 -I tools/ime_lab/public_eval/keys.py <工作目录>/eval/cases.tsv <工作目录>/eval/keys-final.tsv --half final
```

用户目录：把 `<工作目录>/tpl` 复制成 `<工作目录>/tpl4`，`default.custom.yaml` 的 schema_list 里在 rime_ice 后面加一行 `- schema: double_pinyin_flypy`，删掉 `tpl4/build` 让第一次运行重新部署。然后：

```
J=<工作目录>/hostcache/dependencies/javac; mkdir -p <工作目录>/evcls
$J -d <工作目录>/evcls tools/ime_lab/android_replay/RimeEngine.java tools/ime_lab/host_replay/T9MixedLearnProbe.java tools/ime_lab/public_eval/SentenceEvalProbe.java
tools/ime_lab/public_eval/run.sh <工作目录> <工作目录>/eval/keys-final.tsv base 4
python3 -I tools/ime_lab/public_eval/score.py summary <工作目录>/eval/keys-final.tsv <工作目录>/eval/out-base-*.tsv
python3 -I tools/ime_lab/public_eval/score.py compare <工作目录>/eval/keys-final.tsv <改前各分片,逗号分开> <改后各分片> --list 20
```

- 每句连续按完（26 键、双拼不打隔音符），先读一次候选（「不停顿」），再像键盘停顿时那样做一次整理（九键的整句重排、其他键盘的拼写和整句重排），再读一次（「首选」）。只读，不选候选，不学习。
- 首选错了要点几下、滑几下才改得好：`FixupProbe.java`（`-Dstrategy=strip` 按手机候选栏的宽度算）和 `fixup.py`。
- 输出最后一列是引擎的打分状态：每行都应该是 `sentence=ready`。如果是 `not_requested`，说明重排模型没读上（多半缺 `t9_rerank.vocab`），量的就不是安装包里的引擎。
- 两核机器 4 个进程，2.2 万句 × 4 种键盘约一小时。`keys.py --every 100` 取 1% 先试。
- 验收（两周冲刺）：九键、14 键首选错的句子少四分之一以上；26 键不变差；同一套 `compare` 看变错的句子，`p` 是符号检验。

## 结果（云端两核容器，主机版真引擎，未真机）

`final` 半每隔一句取一句，10820 句。「首选」是停顿整理后；「宽」把只差他/她/它的算对；「不停顿」是刚按完最后一键。

| 引擎 | 键盘 | 首选 | 宽 | 不停顿 | 前 5 | 加权 |
| --- | --- | --- | --- | --- | --- | --- |
| 安卓 `claude/autodev` `e92ff23`（12-22） | 九键 | 73.7% | 77.8% | 62.9% | 84.6% | 79.1 |
| 同上 | 14 键 | 78.5% | 82.6% | 58.3% | 81.5% | 79.9 |
| `0a48b72`（合进学习第 1–3 步、A146，九键两处排序） | 九键 | 73.7%（+1 句，0 句变错） | 77.8% | 62.9% | 84.5% | 79.1 |
| 同上 | 14 键 | 78.5%（不变） | 82.6% | 58.3% | 81.8% | 80.1 |

- 九键首选错的 2404 句（宽口径）：1036 句正确答案在第 2、3 位，1335 句不在候选里。常见混淆：哪/那、呢/么、在/再、评/情、家/俩、菜/才、高/好。
- 26 键、双拼还没跑全量；先试的 217 句：首选 79.7%、80.6%。

- 小鹤以外的双拼（首道、自然码、智能ABC、拼音加加、微软、乱序十七）：`../double_schemas/write.sh <工作目录> [kotlinc]` 用 App 自己的
  `DoublePinyinScheme.kt` 写出方案并部署，跑的时候 `PROBE_JAVA="-Ddouble.codes=<工作目录>/eval/codes.tsv"`，方案名照写。

## 在云端机器上跑

改 `request.json`（写法见 `ci.py` 开头）推到 `claude/autodev-*` 分支就开跑，结果在 Sentence Eval 那次运行 score 一步的日志里。第一次编引擎约 25 分钟，之后同一份引擎不重编。`"pool": true` 会把停顿时挑过的整句连分数记下来，用 `pool.py` 离线比各种权重。

## 正确的句子丢在哪一步（2026-12-22，`tune` 半 5398 句，`0f87afb`）

| | 九键 | 14 键 |
| --- | --- | --- |
| 首选对 | 74.0% | 78.0% |
| 停顿时可挑的整句里有正确答案 | 93.0% | 90.8% |

- 九键「不在候选里」的，多数引擎其实拼出来了，只是整句最多显示两条（`display_sentences: 2`）。全部显示时前 5 从 4552 句到 4946 句，首选不变（3996 → 3992，p=0.62）。
- 主要差在挑哪一句。搜得更宽（`sentence_beam` 64、挑 32 句）首选 3996 → 3982，没有用；`dictionary_beam` 64 也没有用。
- 重排权重、门槛、句尾概率换了九十组离线比，最好的一组只多对几句，在误差以内，不改。
- 换成目录里已有的大一档重排模型（`t9_rerank-r6-pro.onnx`，34 MB）：九键 3996 → 4138（变对 309、变错 167），14 键 4211 → 4307（变对 227、变错 131）。

## 开着模糊音、带口音打的（2026-12-25）

`request.json` 的 run 里写 `"fuzzy": "z_zh,c_ch,s_sh"` 打开这几组模糊音（写法同设置页），`"accent": "flat"`（平翘舌不分）、`nasal`（前后鼻音不分）、`south`（两样都有）、`some`（偶尔打混）换成带口音的按键，想要的字不变，见 `fuzzy.py`。改这块时同时看三样：没开模糊音、开了但打得准、开了按口音打。14 键的省写（do、to、gozuo）全拼的用例里没有，要另外比一遍开关关着时变没变。

## 局限

- 重排模型的整数运算在不同型号的处理器上略有差别：同一版引擎放在两台机器上，1080 句里九键变了 12 句。要比的几个版本必须在同一台机器上跑（`ci.py` 已经这样做，同机两次逐句相同）；上面 2026-12-22 那张对照是分在不同机器上量的，差十几句以内的不能当真。
- 每句的按键是「全对」的，不含按偏、漏打；按偏看 `../touch_sim/`。
- 没有上文（每句单独打），整句模型的「接着上一句」没量到。
- 客服话语里有不少店名、景点名，专名打不出来的句子会拉低所有方案的数，比较时看前后差，不看绝对值。
- 引擎在电脑上跑，速度只能前后比，不能当手机上的耗时。
