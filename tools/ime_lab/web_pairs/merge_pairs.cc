// 把几台机器的 count_pairs 结果加起来，挑出网页里常连着写、词组模型却估得低很多的词对。
//   merge_pairs MODEL.lm 最少篇数 最多几对 输出.tsv 前缀1 前缀2 …
// 输出一行一对：前词、后词、篇数、前词后面接过词的篇数、词组模型现在给的 ln P。按「篇数 ×（ln P 网页 − ln P 现在）」从大到小取。
#include <algorithm>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <fstream>
#include <string>
#include <vector>

#include "t9_ngram_model.h"

int main(int argc, char** argv) {
  const auto model = T9NgramModel::Open(argv[1]);
  if (!model) return 1;
  const uint32_t least = std::atoi(argv[2]);
  const size_t most = std::atoll(argv[3]);
  std::vector<uint64_t> hist(model->Words());
  std::vector<std::string> texts(model->Words());
  struct Row { uint32_t a, b, n; };
  struct Pick { uint32_t a, b, n; float now, worth; };
  std::vector<Pick> picks;
  for (int f = 5; f < argc; ++f) {
    std::ifstream h(std::string(argv[f]) + ".hist", std::ios::binary);
    std::vector<uint64_t> one(hist.size());
    h.read(reinterpret_cast<char*>(one.data()), one.size() * 8);
    for (size_t i = 0; i < one.size(); ++i) hist[i] += one[i];
    std::ifstream w(std::string(argv[f]) + ".words");
    for (std::string line; std::getline(w, line);) {
      const size_t tab = line.find('\t');
      texts[std::stoul(line.substr(0, tab))] = line.substr(tab + 1);
    }
  }
  uint64_t pairs = 0, enough = 0, unseen = 0, tokens = 0, low = 0;
  for (uint32_t part = 0; part < 8; ++part) {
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
      ++pairs; tokens += sum.n;
      if (sum.n < least) continue;
      ++enough;
      const double now = model->LogProb(sum.a, sum.b);
      const double web = std::log(static_cast<double>(sum.n) / hist[sum.a]);
      if (web - now < 1) continue;
      ++unseen; low += sum.n;
      picks.push_back({sum.a, sum.b, sum.n, static_cast<float>(now), static_cast<float>(sum.n * (web - now))});
    }
  }
  std::sort(picks.begin(), picks.end(), [](const Pick& x, const Pick& y) { return x.worth > y.worth; });
  std::fprintf(stderr, "pairs %llu, tokens %llu; at least %u: %llu; web higher by 1 or more: %llu (%llu tokens)\n", (unsigned long long)pairs,
               (unsigned long long)tokens, least, (unsigned long long)enough, (unsigned long long)unseen, (unsigned long long)low);
  if (picks.size() > most) picks.resize(most);
  std::ofstream out(argv[4]);
  for (const Pick& p : picks) out << texts[p.a] << '\t' << texts[p.b] << '\t' << p.n << '\t' << hist[p.a] << '\t' << p.now << '\n';
}
