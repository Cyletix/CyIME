# 上屏后的联想准不准

联想（上屏后猜下一个词）默认开着。`collect.py` 把公开对话切成词，一到四个词一次地「上屏」，每次记下联想表给的词、整句模型（`t9_rerank.onnx`）
给它们和自己接的词的分；`eval.py` 数接下来真要打的在不在前 1、3、5 个里。只用来量，里头的句子不进词库、模型和应用。

```sh
pip install onnxruntime onnx numpy jieba
python3 collect.py app/src/main/assets t9_rerank-r6-pro.onnx t9_rerank-v1.vocab out.pkl crosswoz:convlab-3.0.1.tar.gz kdconv:KdConv cped:CPED
python3 eval.py out.pkl --half tune --sweep
```

- `today` 是改前照联想表的顺序，`loglin own 0.2/1` 是键盘里现在的做法（`SentenceContinuations.kt`）；`order only` 只重排、不加词
- 和键盘不同的：没算词库自己的整词接续（要先构建），也没有个人学习；分词用 jieba
- 云端跑：旁支名以 `claude/autodev-ev-nextword` 开头，改到这个目录就跑（`next-word.yml`）
- `word@5`：前五个里有盖满下一个整词的；`chars@5`：平均一次点中省几个字
