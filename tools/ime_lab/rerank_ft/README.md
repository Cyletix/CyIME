# 整句重排模型接着训（rerank_ft）

把键盘里的整句重排模型 `t9_rerank.onnx`（int8 ONNX）还原成 PyTorch，用一份文本接着训一轮，再导出成输入输出不变的 int8 ONNX，原样替换文件。不改引擎、不改设置。

- `model.py`：按 ONNX 里的权重自动认出层数和宽度（198 MB 档 6 层 384 维，24 MB 档 4 层 256 维）。还原后的打分和原文件差 0.1–0.3（量化误差）。
- `train.py OUT LR EPOCHS KL THREADS`：文本由环境变量 `MSGS` 给（空行分段，每段一条消息）。按汉字段切成 2–20 字的句子，带同一行前 20 个字当上文。损失 = 交叉熵 + KL × KL(原模型 ‖ 新模型)，KL 拉住原模型，通用句子不被学坏。末 8% 当验证。
- `export.py PT OUT.onnx`：导出并 int8 量化（输入 ids/pos/tgt/past_k/past_v/mask，输出 logp/new_k/new_v，和原文件一样）。

环境：`pip install torch onnx onnxruntime numpy`（PyPI 的 torch，CPU 即可）。`BASE` 指定要接着训的原模型，`RERANK_DIR` 指定词表所在目录。

经验（CPU、一轮约 4–8 分钟）：只训一轮最好，多训在留出集上变差；6 层用 lr 2e-4、KL 0.1，4 层用 lr 1e-4、KL 0.3（4 层用 2e-4 时通用句变差）。评测要按时间切，训练和评测的文本分开。
