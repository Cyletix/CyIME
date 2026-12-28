// 把几台机器的 count_pairs 结果加起来，挑出网页里常连着写、词组模型却估得低很多的词对。
//   merge_pairs MODEL.lm 最少篇数 最多几对 输出.tsv 前缀1 前缀2 …
// 输出.tsv.words 一行一个词：词、接在别的词后面的篇数、前面有过几种词、模型的 ln_lower。模型没见过的搭配退一步看单个词，单个词也照网页垫一垫。
// 输出.tsv 一行一对：前词、后词、篇数、前词后面接过词的篇数、词组模型现在给的 ln P（没见过的搭配按垫过的单个词算）。
// 按「篇数 ×（ln P 网页 + kShare − ln P 现在）」从大到小取，差不到 0.5 的不要。
#include <algorithm>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <fstream>
#include <string>
#include <vector>

#include "t9_ngram_model.h"

constexpr double kShare = -1.2;

int main(int argc, char** argv) {
  const auto model = T9NgramModel::Open(argv[1]);
  if (!model) return 1;
  const uint32_t least = std::atoi(argv[2]);
  const size_t most = std::atoll(argv[3]);
  std::vector<uint64_t> hist(model->Words()), next(model->Words());
  std::vector<uint32_t> kinds(model->Words());
  std::vector<std::string> texts(model->Words());
  struct Row { uint32_t a, b, n; };
  struct Pick { uint32_t a, b, n; float now, worth; };
  std::vector<Pick> picks;
  for (int f = 5; f < argc; ++f) {
    std::ifstream h(std::string(argv[f]) + ".hist", std::ios::binary);
    std::vector<uint64_t> one(2 * hist.size());
    h.read(reinterpret_cast<char*>(one.data()), one.size() * 8);
    for (size_t i = 0; i < hist.size(); ++i) { hist[i] += one[2 * i]; next[i] += one[2 * i + 1]; }
    std::ifstream w(std::string(argv[f]) + ".words");
    for (std::string line; std::getline(w, line);) {
      const size_t tab = line.find('\t');
      texts[std::stoul(line.substr(0, tab))] = line.substr(tab + 1);
    }
  }
  uint64_t pairs = 0, enough = 0, unseen = 0, tokens = 0, low = 0;
  uint64_t all_next = 0;
  for (const uint64_t n : next) all_next += n;
  for (uint32_t step = 0; step < 16; ++step) {
    const uint32_t part = step % 8;  // 头一遍只数每个词前面有过几种词，第二遍才挑
    const bool pick = step >= 8;
    std::vector<Row> rows;
    std::vector<Row> buffer(1 << 20);
    for (int f = 5; f < argc; ++f) {
      FILE* in = std::fopen((std::string(argv[f]) + ".pairs").c_str(), "rb");
      if (!in) continue;
      for (size_t n; (n = std::fread(buffer.data(), sizeof(Row), buffer.size(), in)) > 0;)
        for (size_t i = 0; i < n; ++i) if (buffer[i].a % 8 == part) rows.push_back(buffer[i]);
      std::fclose(in);
    }
    std::sort(rows.begin(), rows.end(), [](const Row& x, const Row& y) { return x.a != y.a ? x.a < y.a : x.b < y.b; });
    for (size_t i = 0; i < rows.size();) {
      Row sum = rows[i];
      size_t j = i + 1;
      for (; j < rows.size() && rows[j].a == sum.a && rows[j].b == sum.b; ++j) sum.n += rows[j].n;
      i = j;
      if (!pick) { ++kinds[sum.b]; continue; }
      ++pairs; tokens += sum.n;
      if (sum.n < least) continue;
      ++enough;
      const double lower = model->LogProb(-1, sum.b), own = model->LogProb(sum.a, sum.b);
      const double padded = std::log(std::exp(lower) + std::exp(kShare) * next[sum.b] / all_next);
      const double now = model->HasBigram(sum.a, sum.b) ? own : own - lower + padded;
      const double web = std::log(static_cast<double>(sum.n) / hist[sum.a]) + kShare;
      if (web - now < 0.5) continue;
      ++unseen; low += sum.n;
      picks.push_back({sum.a, sum.b, sum.n, static_cast<float>(now), static_cast<float>(sum.n * (web - now))});
    }
  }
  std::sort(picks.begin(), picks.end(), [](const Pick& x, const Pick& y) { return x.worth > y.worth; });
  std::fprintf(stderr, "pairs %llu, tokens %llu; at least %u: %llu; web higher: %llu (%llu tokens)\n", (unsigned long long)pairs,
               (unsigned long long)tokens, least, (unsigned long long)enough, (unsigned long long)unseen, (unsigned long long)low);
  if (picks.size() > most) picks.resize(most);
  std::ofstream list(std::string(argv[4]) + ".words");
  for (size_t i = 0; i < next.size(); ++i)
    if (kinds[i] >= 10) list << texts[i] << '\t' << next[i] << '\t' << kinds[i] << '\t' << model->LogProb(-1, static_cast<int32_t>(i)) << '\n';
  std::ofstream out(argv[4]);
  for (const Pick& p : picks) out << texts[p.a] << '\t' << texts[p.b] << '\t' << p.n << '\t' << hist[p.a] << '\t' << p.now << '\n';
}
