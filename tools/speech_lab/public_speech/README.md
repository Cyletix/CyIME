# 本机语音识别：公开录音上量，逐处融合的判定模型从这里训练

**目的**：换识别模型、改定稿的做法以前和以后，用同一批没人为它调过的公开录音，量安装包里那几份模型各错多少字；`assets/speech/` 里的 `fusion-model.json`（两个识别结果有分歧的每一处听谁的）和 `speech-policy.json`（错字率、哪一对融合更好）都由这里的数来。

## 录音（只拿来量和训练那份判定模型，录音本身不进仓库、不进安装包）

`clips.py` 照编号的哈希取固定的一批，哪台机器取的都一样：

| 组 | 是什么 | 许可 |
| --- | --- | --- |
| wild | SpeechIO 中文榜 27 类真实录音：直播、访谈、讲课、游戏解说、闲聊（`TaurenMountain/Speechio-Formal` 里照原话写的那份文字） | CC-BY-4.0 |
| ascend | ASCEND，两个人随口聊天，只取全中文的句子 | CC-BY-SA-4.0 |
| fleurs | Google FLEURS，朗读新闻、百科 | CC-BY-4.0 |
| aishell | AISHELL-1，朗读短句 | Apache-2.0 |
| cv | Common Voice 19，网友各自录的朗读，百科句子、人名地名多 | CC0-1.0 |
| yuefleurs | Google FLEURS 粤语，朗读新闻、百科 | CC-BY-4.0 |
| yuecv | Common Voice 19 粤语、香港中文，网友各自录的，口语多 | CC0-1.0 |

这几份公开录音，识别模型训练时多半见过一部分，绝对的数会偏好看；比较只看同一批上谁高谁低。

## 怎么跑

改 `request.json` 推到 `claude/autodev-speecheval*` 分支就开跑（`.github/workflows/speech-eval.yml`，公开仓库免费机器）：

```json
{"groups": ["wild", "ascend", "fleurs", "aishell", "cv"], "more": 3, "parts": 12, "models": ["frames", "sense", "xasr", "xstream", "para", "zip", "qwen3"]}
```

- `"clips": 运行号` 用以前那次备好的录音，`"from": 运行号` 只重新整理那次听出来的结果。
- `hear.py` 用安装包里同一份模型文件听；`frames.py` 记 SenseVoice 每 60 毫秒最像的 20 个字（和 `SenseVoiceCtc.kt` 同一个算法）；`fusion.py` 算每一处分歧「换个写法，声音上差多少」。
- `"only": "yue"` 只听组名这样开头的几组。
- `tongues.py`（模型名写 `tongues`）：SenseVoice 按普通话、按粤语、自动判断各解一遍，记下开头那一帧觉得是哪种语言，看粤语认不认得出来。
- 逐句结果压成一行行字写进 `tell` 那一步的日志（`DUMP 文件名 …`，base64 + xz），取回来每个文件拼起来解开就是 tsv。
- `wrong.py` 量字错率、分类（同音、漏字……）。字错率不算标点和大小写，数字按念法算，括号里注的外文没人念、不算漏。

## 重新训练判定模型

```
python3 fit.py 结果目录 app/src/main/assets/speech/fusion-model.json            # 五份轮着量，和现在那份比
python3 fit.py 结果目录 …/fusion-model.json 新的.json 金标准.json                # 写出来
```

特征和 Kotlin、C# 那边逐项相同，金标准样例（`app/src/test/resources/speech/fusion-golden.json`，电脑版 `speech/CyIME.SpeechHost/Speech/`）由同一个脚本写，两端的测试拿它核对。

## 粤语（2027-01-01，#1413）

字错率（%，繁简先统一；`wrong.py` 没统一繁简，不能直接拿来量粤语）：

| | 段数 | SenseVoice 按普通话 | 按粤语 | X-ASR | 流式 X-ASR | 流式 Paraformer |
| --- | --- | --- | --- | --- | --- | --- |
| FLEURS 粤语 | 817 | 6.9 | 6.7 | 77.9 | 100.6 | 144.1 |
| Common Voice 粤语 | 2601 | 10.4 | 8.1 | 101.0 | 116.9 | 110.4 |
| Common Voice 香港中文 | 2820 | 8.7 | 7.2 | 99.6 | 114.0 | 119.1 |

- 提示写着按普通话听时，粤语录音开头那一帧最像的多半仍是普通话，但粤语的分只差几分（ln P），普通话录音差十几分。门槛 9：粤语认出 99.9 / 95.8 / 94.4%，普通话 8998 段认错 44 段，这 44 段换成 SenseVoice 的字，错字 195 → 117。
- SenseVoice 没在听时，流式首遍和 X-ASR 差一半以上：粤语 60～99%，普通话 0～5%。
- 普通话录音按粤语听会变差（闲聊 8.3 → 20.0），所以两遍里留更顺的那遍，不能一律按粤语听。
