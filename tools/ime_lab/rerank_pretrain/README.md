# 整句重排模型的大规模接着预训练（rerank_pretrain）

**目的**：长句首选输在「挑」：正确的句子已经在停顿时给重排模型挑的那 24 句里，模型没挑中（Nova 公开评测前 1434 句，错的 551 句里 263 句）。现在的 `t9_rerank.onnx`（`t9_rerank-dr5-pro`）主要见过聊天和字幕，新闻、法律、百科、问答几乎没见过。这里用大量多领域公开中文把它接着预训练，结构不变（6 层、384 宽，手机上的耗时和内存不变），只换模型文件。

## 做法

- 从发布的 `t9_rerank-dr5-pro.onnx` 接着训，不从零开始：机器只有处理器，从零要先花很久重学它已经会的。
- 每一轮几台机器（`request.json` 的 `workers`）各读一份语料，各训约 5 小时（`minutes`），损失 = 交叉熵 + `kl` × KL(原模型 ‖ 新模型)，KL 让它不忘聊天。
- 训完把各台的权重平均；平均后的留出集损失最低就用平均，不然用最好的一台（`merge.py` 打出每个的损失）。导出成和原文件一样输入输出的 int8 ONNX（`../rerank_ft/export.py`），放进本仓库一个**不公开的草稿 Release**（`rel.py`），然后自动开下一轮，接着上一轮的模型训。
- 每一轮读的文件不同（按轮数和机器号轮换）。

## 语料（`sources.json`，Hugging Face）

中文维基、MNBVC（裁判文书、人民日报、政府报告、知乎问答）、TigerResearch pretrain_zh、Zhihu-KOL、SkyPile、HC3-Chinese。取不到的来源会在日志里写 `unavailable`，跳过。繁体按 OpenCC 转简体。

**不用的**：Nova 评测（nova-ime/nova-eval）的 23 个领域的来源一个都不用（LCCC、KdConv、OpenSubtitles、CSDN、SegmentFault、CSL、SophonPlus 的三份评论/微博、cMedQA、CAIL2018、THUCNews、webnovel-chinese、ChineseWebText 2.0、chinese-fineweb-edu、LEMON、CSCD-NS）。另外任何文档只要和 Nova 的一句话或它的上文有连续 8 个字相同，整篇丢掉。不用任何人的私人数据。

## 两条线

- `rerank-pretrain.yml` + `request.json`：17 MB 那档（`t9_rerank-dr5-pro`，6 层 384 宽，现在完整包里的）。
- `rerank-pretrain-r6.yml` + `request-r6.json`：34 MB 那档（`t9_rerank-r6-pro`，8 层 512 宽）。Nova 前 1387 句离线比：不训时 34 MB 那档挑对 882 句，17 MB 那档 836 句，所以两档都训。文件名前面带 `r6-`。

## 怎么开、怎么停

- 开：改 `request.json`（`round`、`start`）推送到本分支。`start` 是 `base`（原模型）或某一轮的文件 `round-N.pt`。
- 停：`request.json` 写 `"continue": false` 推送，当前这一轮训完就不再开下一轮；或到 `max_round`。
- 结果：每轮 merge 那一步的日志里有各台和平均的留出损失；模型文件在草稿 Release 里（`round-N.onnx`），换进引擎回放才算数（Nova 5736 句、另留的多领域长句、通用日常句、九键 / 14 键 / 26 键）。

## 结果

（每轮回放的数字写在这里。）

## 第 1 轮学到的（2026-12-23）
6 台各训约 5 小时再平均，平均后的留出损失 3.579 比最好的一台 3.543 还差：各台走得太远，平均不到一处。所以从第 2 轮起每轮只训 90 分钟、每台读的字少一些，平均得勤；合并时仍取平均和各台里留出损失最低的那个。

## 第 2、3 轮（2026-12-23）
- 34 MB：第 2 轮留出损失 3.20 → 3.16，Nova 前 1387 句离线挑对 926 → 919（没变好）；第 3 轮 3.164，上传超时断了接力。rel.py 加了重试。
- 拉住原模型的力度（kl）0.2 可能拉得太紧：第 3 轮起从 r6-round-2.pt 接着训，kl 改 0.05。
- 17 MB：第 2～4 轮 3.43 → 3.41 → 3.38，还在慢慢降。
