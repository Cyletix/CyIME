// Mix a second, smaller T9 word trigram model into an existing one (static linear interpolation, as SRILM's
// -mix-lm writes it), keeping the first model's words and ids:
//
//   P(w | h) = lambda * P_base(w | h) + (1 - lambda) * P_add(w | h)
//
// for every n-gram stored in either model, each side computed with its own backoff; the backoff weights are then
// renormalized the way ngram_build.cc does (rest / rest of the lower order). The words of the added model are matched
// to the base model's by text hash, so the added model must be version 2 (full hashes; ngram_build --format 2). Its
// words the base model lacks are dropped (the engine scores them as unseen, as before).
//
// N-grams only the added model has are kept when they raise the base model's estimate by at least --gain nats
// (default 0.5), so the file grows by what changes the scores. --lambda 1 rewrites the base model through the same
// code (a check: the output should score as the input does).
//
// --max-added2 N / --max-added3 N keep only the N added bigrams / trigrams that matter most (probability of the
// n-gram in the added model times the nats it gains, as relative-entropy pruning ranks them): a size cap.
//
// Usage: ngram_mix base.lm add.lm out.lm [--lambda 0.8] [--gain 0.5] [--max-added2 N] [--max-added3 N] [--format 3|2]
//
// 2026-12-31: the word model was trained on comments and chat and has never seen everyday family talk (学校、带娃、
// 装修、做饭); the base file's corpus is not public, so instead of rebuilding it a model of public everyday text is
// mixed in (tools/ime_lab/ngram_life/README.md).
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <fstream>
#include <iostream>
#include <limits>
#include <string>
#include <vector>

#include "ngram_write.h"
#include "t9_ngram_format.h"

namespace {

using namespace cyime_t9_ngram;

struct Model {
  ModelTables t;
  uint64_t capacity = 0;
  std::vector<uint64_t> slots3;  // version 3 hash slots (high 40 bits | id + 1)
  bool compact = false;

  // Model id of a word by its full text hash, or -1.
  int64_t Find(uint64_t key) const {
    if (!key) return -1;
    const uint64_t mask = capacity - 1;
    if (compact) {
      for (uint64_t i = key & mask;; i = (i + 1) & mask) {
        const uint64_t s = slots3[i];
        if (!s) return -1;
        if ((s & kKeyMask) == (key & kKeyMask)) return static_cast<int64_t>((s & 0xFFFFFF) - 1);
      }
    }
    // version 2: keys of the words; linear search would be slow, so a hash table of our own
    return -2;
  }

  // ln P(w | v); w < 0 is an unseen word, v < 0 an unseen history.
  double Bigram(int64_t v, int64_t w) const {
    const double lower = w < 0 ? t.unseen_lower : t.entries[w].ln_lower;
    if (v < 0) return lower;
    if (w >= 0) {
      const auto b = t.next.begin() + t.begin[v], e = t.next.begin() + t.begin[v + 1];
      const auto f = std::lower_bound(b, e, static_cast<uint32_t>(w));
      if (f != e && *f == static_cast<uint32_t>(w)) return t.logp[f - t.next.begin()];
    }
    return t.entries[v].ln_backoff + lower;
  }

  // Index of the stored bigram (u, v), or -1.
  int64_t BigramIndex(int64_t u, int64_t v) const {
    if (u < 0 || v < 0) return -1;
    const auto b = t.next.begin() + t.begin[u], e = t.next.begin() + t.begin[u + 1];
    const auto f = std::lower_bound(b, e, static_cast<uint32_t>(v));
    return f != e && *f == static_cast<uint32_t>(v) ? f - t.next.begin() : -1;
  }

  // ln P(w | u, v).
  double Trigram(int64_t u, int64_t v, int64_t w) const {
    const double bigram = Bigram(v, w);
    const int64_t b = BigramIndex(u, v);
    if (b < 0) return bigram;
    if (w >= 0) {
      const auto s = t.tri_next.begin() + t.tri_begin[b], e = t.tri_next.begin() + t.tri_begin[b + 1];
      const auto f = std::lower_bound(s, e, static_cast<uint32_t>(w));
      if (f != e && *f == static_cast<uint32_t>(w)) return t.tri_logp[f - t.tri_next.begin()];
    }
    return t.bigram_backoff[b] + bigram;
  }
};

template <class T>
void ReadAt(const std::vector<char>& data, uint64_t offset, uint64_t n, std::vector<T>* out) {
  out->resize(n);
  if (n) std::memcpy(out->data(), data.data() + offset, n * sizeof(T));
}

bool Load(const char* path, Model* m) {
  std::ifstream in(path, std::ios::binary);
  if (!in) return false;
  std::vector<char> data((std::istreambuf_iterator<char>(in)), std::istreambuf_iterator<char>());
  if (data.size() < sizeof(Header)) return false;
  ModelTables& t = m->t;
  if (std::memcmp(data.data(), kMagic3, 8) == 0) {
    Header3 h;
    std::memcpy(&h, data.data(), sizeof(h));
    m->compact = true;
    m->capacity = h.hash_capacity;
    t.eos = h.eos; t.bos = h.bos; t.unseen_lower = h.unseen_lower; t.unseen_ml = h.unseen_ml;
    ReadAt(data, h.hash_offset, h.hash_capacity, &m->slots3);
    std::vector<int16_t> words;
    ReadAt(data, h.word_offset, static_cast<uint64_t>(h.words) * 3, &words);
    t.entries.resize(h.words);
    for (uint32_t w = 0; w < h.words; ++w)
      t.entries[w] = {static_cast<float>(DequantizeLog(words[w * 3])), static_cast<float>(DequantizeLog(words[w * 3 + 1])),
                      static_cast<float>(DequantizeLog(words[w * 3 + 2])), 0};
    ReadAt(data, h.begin_offset, static_cast<uint64_t>(h.words) + 1, &t.begin);
    t.next.resize(h.bigrams);
    const uint8_t* p = reinterpret_cast<const uint8_t*>(data.data() + h.next_offset);
    for (uint64_t i = 0; i < h.bigrams; ++i) t.next[i] = ReadId24(p + 3 * i);
    std::vector<int16_t> q;
    ReadAt(data, h.logp_offset, h.bigrams, &q);
    t.logp.resize(h.bigrams);
    for (uint64_t i = 0; i < h.bigrams; ++i) t.logp[i] = static_cast<float>(DequantizeLog(q[i]));
    ReadAt(data, h.bigram_backoff_offset, h.bigrams, &q);
    t.bigram_backoff.resize(h.bigrams);
    for (uint64_t i = 0; i < h.bigrams; ++i) t.bigram_backoff[i] = static_cast<float>(DequantizeLog(q[i]));
    std::vector<uint32_t> base;
    std::vector<uint16_t> lo;
    ReadAt(data, h.tri_base_offset, (h.bigrams >> h.tri_block_shift) + 1, &base);
    ReadAt(data, h.tri_lo_offset, h.bigrams + 1, &lo);
    t.tri_begin.resize(h.bigrams + 1);
    for (uint64_t b = 0; b <= h.bigrams; ++b) t.tri_begin[b] = base[b >> h.tri_block_shift] + lo[b];
    t.tri_next.resize(h.trigrams);
    p = reinterpret_cast<const uint8_t*>(data.data() + h.tri_next_offset);
    for (uint64_t i = 0; i < h.trigrams; ++i) t.tri_next[i] = ReadId24(p + 3 * i);
    ReadAt(data, h.tri_logp_offset, h.trigrams, &q);
    t.tri_logp.resize(h.trigrams);
    for (uint64_t i = 0; i < h.trigrams; ++i) t.tri_logp[i] = static_cast<float>(DequantizeLog(q[i]));
    // Keys for the writer: the stored high 40 bits plus the slot index as the low bits. Each word then starts its
    // probe at the slot it already holds, so the rewritten table is the same table and lookups by the real hash
    // find the same ids (the capacity does not change, the word count being the same).
    t.keys.assign(h.words, 0);
    for (uint64_t i = 0; i < h.hash_capacity; ++i) {
      const uint64_t s = m->slots3[i];
      if (s) t.keys[(s & 0xFFFFFF) - 1] = (s & kKeyMask) | i;
    }
    return true;
  }
  if (std::memcmp(data.data(), kMagic, 8) != 0) return false;
  Header h;
  std::memcpy(&h, data.data(), sizeof(h));
  m->capacity = h.hash_capacity;
  t.eos = h.eos; t.bos = h.bos; t.unseen_lower = h.unseen_lower; t.unseen_ml = h.unseen_ml;
  std::vector<HashSlot> slots;
  ReadAt(data, h.hash_offset, h.hash_capacity, &slots);
  t.keys.assign(h.words, 0);
  for (const auto& s : slots) if (s.key) t.keys[s.id] = s.key;
  ReadAt(data, h.word_offset, h.words, &t.entries);
  ReadAt(data, h.begin_offset, static_cast<uint64_t>(h.words) + 1, &t.begin);
  ReadAt(data, h.next_offset, h.bigrams, &t.next);
  ReadAt(data, h.logp_offset, h.bigrams, &t.logp);
  ReadAt(data, h.bigram_backoff_offset, h.bigrams, &t.bigram_backoff);
  ReadAt(data, h.tri_begin_offset, h.bigrams + 1, &t.tri_begin);
  ReadAt(data, h.tri_next_offset, h.trigrams, &t.tri_next);
  ReadAt(data, h.tri_logp_offset, h.trigrams, &t.tri_logp);
  return true;
}

// The score the max-th best of scores has (everything at or above it is kept); -inf keeps all.
double Threshold(std::vector<double> scores, uint64_t max) {
  if (!max || scores.size() <= max) return -std::numeric_limits<double>::infinity();
  std::nth_element(scores.begin(), scores.begin() + (max - 1), scores.end(), std::greater<double>());
  return scores[max - 1];
}

double LogMix(double lambda, double a, double b) {
  if (lambda >= 1) return a;
  const double x = std::log(lambda) + a, y = std::log1p(-lambda) + b;
  const double hi = std::max(x, y);
  return hi + std::log(std::exp(x - hi) + std::exp(y - hi));
}

}  // namespace

int main(int argc, char** argv) {
  if (argc < 4) { std::cerr << "usage: ngram_mix base.lm add.lm out.lm [--lambda 0.8] [--gain 0.5] [--max-added2 N] [--max-added3 N] [--format 3|2]\n"; return 2; }
  double lambda = 0.8, gain = 0.5;
  uint64_t max_added2 = 0, max_added3 = 0;
  uint32_t format = kVersion3;
  for (int i = 4; i < argc; ++i) {
    std::string a = argv[i];
    if (a == "--lambda") lambda = std::stod(argv[++i]);
    else if (a == "--gain") gain = std::stod(argv[++i]);
    else if (a == "--max-added2") max_added2 = std::stoull(argv[++i]);
    else if (a == "--max-added3") max_added3 = std::stoull(argv[++i]);
    else if (a == "--format") format = static_cast<uint32_t>(std::stoul(argv[++i]));
    else { std::cerr << "unknown option " << a << "\n"; return 2; }
  }
  Model base, add;
  if (!Load(argv[1], &base) || !Load(argv[2], &add)) { std::cerr << "cannot read the models\n"; return 1; }
  if (!base.compact && base.Find(1) == -2) {
    // version 2 base: give it the same lookup as version 3 by building version 3 style slots
    base.compact = true;
    base.slots3.assign(base.capacity, 0);
    for (uint32_t w = 0; w < base.t.words(); ++w) {
      const uint64_t key = base.t.keys[w];
      if (!key) continue;
      for (uint64_t i = key & (base.capacity - 1);; i = (i + 1) & (base.capacity - 1))
        if (!base.slots3[i]) { base.slots3[i] = (key & kKeyMask) | (w + 1); break; }
    }
  }
  if (add.compact) { std::cerr << "the added model must be version 2 (ngram_build --format 2)\n"; return 2; }
  for (const auto& e : add.t.entries)
    if (std::isnan(e.ln_lower) || std::isnan(e.ln_ml) || std::isnan(e.ln_backoff)) {
      std::cerr << "the added model has NaN values (a corpus copied several times has no count-1 n-grams to estimate the discounts)\n";
      return 2;
    }
  if (base.compact && base.capacity > (uint64_t{1} << 24)) { std::cerr << "hash table too large to rewrite\n"; return 2; }
  const uint32_t M = base.t.words(), A = add.t.words();
  // add id -> base id and back
  std::vector<int64_t> to_base(A, -1), to_add(M, -1);
  uint64_t matched = 0;
  for (uint32_t a = 0; a < A; ++a) {
    int64_t b = a == add.t.eos ? base.t.eos : a == add.t.bos ? base.t.bos : base.Find(add.t.keys[a]);
    if (b >= 0) { to_base[a] = b; to_add[b] = a; ++matched; }
  }
  std::cerr << "base words=" << M << " bigrams=" << base.t.bigrams() << " trigrams=" << base.t.trigrams()
            << "; added words=" << A << " bigrams=" << add.t.bigrams() << " trigrams=" << add.t.trigrams()
            << " matched=" << matched << "\n";

  ModelTables out;
  out.eos = base.t.eos; out.bos = base.t.bos;
  out.keys = base.t.keys;
  out.unseen_lower = static_cast<float>(LogMix(lambda, base.t.unseen_lower, add.t.unseen_lower));
  out.unseen_ml = static_cast<float>(LogMix(lambda, base.t.unseen_ml, add.t.unseen_ml));
  out.entries.resize(M);
  for (uint32_t w = 0; w < M; ++w) {
    const int64_t a = to_add[w];
    out.entries[w].ln_lower = static_cast<float>(LogMix(lambda, base.t.entries[w].ln_lower, a < 0 ? add.t.unseen_lower : add.t.entries[a].ln_lower));
    out.entries[w].ln_ml = static_cast<float>(LogMix(lambda, base.t.entries[w].ln_ml, a < 0 ? add.t.unseen_ml : add.t.entries[a].ln_ml));
    out.entries[w].ln_backoff = 0;
    out.entries[w].reserved = 0;
  }
  // Bigrams. First the scores of the candidates only the added model has, for --max-added2.
  auto ml_add = [&](int64_t a) { return a < 0 ? add.t.unseen_ml : add.t.entries[a].ln_ml; };
  double threshold2 = -std::numeric_limits<double>::infinity();
  if (max_added2 && lambda < 1) {
    std::vector<double> scores;
    for (uint32_t v = 0; v < M; ++v) {
      const int64_t av = to_add[v];
      if (av < 0) continue;
      for (uint32_t i = add.t.begin[av]; i < add.t.begin[av + 1]; ++i) {
        const int64_t w = to_base[add.t.next[i]];
        if (w < 0 || base.BigramIndex(v, w) >= 0) continue;
        const double old = base.Bigram(v, w), mixed = LogMix(lambda, old, add.t.logp[i]);
        if (mixed - old >= gain) scores.push_back(std::exp(ml_add(av) + add.t.logp[i]) * (mixed - old));
      }
    }
    threshold2 = Threshold(std::move(scores), max_added2);
  }
  uint64_t added2 = 0, fallback2 = 0;
  double backoff_change = 0;
  out.begin.assign(M + 1, 0);
  std::vector<std::pair<uint32_t, float>> row;
  for (uint32_t v = 0; v < M; ++v) {
    row.clear();
    const int64_t av = to_add[v];
    for (uint32_t i = base.t.begin[v]; i < base.t.begin[v + 1]; ++i) {
      const uint32_t w = base.t.next[i];
      const int64_t aw = to_add[w];
      row.emplace_back(w, static_cast<float>(LogMix(lambda, base.t.logp[i], add.Bigram(av, aw))));
    }
    const size_t from_base = row.size();
    if (av >= 0 && lambda < 1) {
      for (uint32_t i = add.t.begin[av]; i < add.t.begin[av + 1]; ++i) {
        const int64_t w = to_base[add.t.next[i]];
        if (w < 0) continue;
        if (base.BigramIndex(v, w) >= 0) continue;
        const double old = base.Bigram(v, w);
        const double mixed = LogMix(lambda, old, add.t.logp[i]);
        if (mixed - old < gain) continue;
        if (std::exp(ml_add(av) + add.t.logp[i]) * (mixed - old) < threshold2) continue;
        row.emplace_back(static_cast<uint32_t>(w), static_cast<float>(mixed));
        ++added2;
      }
    }
    std::sort(row.begin(), row.end());
    double kept_p = 0, kept_lower = 0;
    for (const auto& e : row) { kept_p += std::exp(e.second); kept_lower += std::exp(out.entries[e.first].ln_lower); }
    const double rest = 1 - kept_p, rest_lower = 1 - kept_lower;
    double backoff;
    if (row.empty()) backoff = LogMix(lambda, base.t.entries[v].ln_backoff, av < 0 ? 0.0 : add.t.entries[av].ln_backoff);
    else if (rest > 0 && rest_lower > 0) backoff = std::log(rest / rest_lower);
    else { backoff = LogMix(lambda, base.t.entries[v].ln_backoff, av < 0 ? 0.0 : add.t.entries[av].ln_backoff); ++fallback2; }
    out.entries[v].ln_backoff = static_cast<float>(std::max(backoff, std::log(1e-12)));
    if (from_base) backoff_change += std::fabs(out.entries[v].ln_backoff - base.t.entries[v].ln_backoff);
    for (const auto& e : row) { out.next.push_back(e.first); out.logp.push_back(e.second); }
    out.begin[v + 1] = static_cast<uint32_t>(out.next.size());
  }
  const uint64_t kept = out.next.size();
  auto out_bigram = [&](int64_t v, int64_t w) -> double {
    const double lower = out.entries[w].ln_lower;
    const auto b = out.next.begin() + out.begin[v], e = out.next.begin() + out.begin[v + 1];
    const auto f = std::lower_bound(b, e, static_cast<uint32_t>(w));
    if (f != e && *f == static_cast<uint32_t>(w)) return out.logp[f - out.next.begin()];
    return out.entries[v].ln_backoff + lower;
  };
  // Trigrams, under every kept bigram (u, v). The candidates only the added model has, scored for --max-added3.
  auto tri_score = [&](int64_t au, int64_t av, uint32_t i, double gained) {
    return std::exp(ml_add(au) + add.Bigram(au, av) + add.t.tri_logp[i]) * gained;
  };
  double threshold3 = -std::numeric_limits<double>::infinity();
  if (max_added3 && lambda < 1) {
    std::vector<double> scores;
    for (uint32_t u = 0; u < M; ++u) {
      const int64_t au = to_add[u];
      if (au < 0) continue;
      for (uint32_t b = out.begin[u]; b < out.begin[u + 1]; ++b) {
        const uint32_t v = out.next[b];
        const int64_t av = to_add[v], ab = add.BigramIndex(au, av), bb = base.BigramIndex(u, v);
        if (ab < 0) continue;
        for (uint32_t i = add.t.tri_begin[ab]; i < add.t.tri_begin[ab + 1]; ++i) {
          const int64_t w = to_base[add.t.tri_next[i]];
          if (w < 0) continue;
          if (bb >= 0) {
            const auto s = base.t.tri_next.begin() + base.t.tri_begin[bb], e = base.t.tri_next.begin() + base.t.tri_begin[bb + 1];
            const auto f = std::lower_bound(s, e, static_cast<uint32_t>(w));
            if (f != e && *f == static_cast<uint32_t>(w)) continue;
          }
          const double old = base.Trigram(u, v, w), mixed = LogMix(lambda, old, add.t.tri_logp[i]);
          if (mixed - old >= gain) scores.push_back(tri_score(au, av, i, mixed - old));
        }
      }
    }
    threshold3 = Threshold(std::move(scores), max_added3);
  }
  uint64_t added3 = 0, fallback3 = 0;
  out.bigram_backoff.assign(kept, 0.0f);
  out.tri_begin.assign(kept + 1, 0);
  std::vector<std::pair<uint32_t, float>> tri;
  for (uint32_t u = 0; u < M; ++u) {
    const int64_t au = to_add[u];
    for (uint32_t b = out.begin[u]; b < out.begin[u + 1]; ++b) {
      const uint32_t v = out.next[b];
      const int64_t av = to_add[v];
      tri.clear();
      const int64_t bb = base.BigramIndex(u, v);
      if (bb >= 0)
        for (uint32_t i = base.t.tri_begin[bb]; i < base.t.tri_begin[bb + 1]; ++i) {
          const uint32_t w = base.t.tri_next[i];
          tri.emplace_back(w, static_cast<float>(LogMix(lambda, base.t.tri_logp[i], add.Trigram(au, av, to_add[w]))));
        }
      const int64_t ab = lambda < 1 ? add.BigramIndex(au, av) : -1;
      if (ab >= 0)
        for (uint32_t i = add.t.tri_begin[ab]; i < add.t.tri_begin[ab + 1]; ++i) {
          const int64_t w = to_base[add.t.tri_next[i]];
          if (w < 0) continue;
          if (bb >= 0) {
            const auto s = base.t.tri_next.begin() + base.t.tri_begin[bb], e = base.t.tri_next.begin() + base.t.tri_begin[bb + 1];
            const auto f = std::lower_bound(s, e, static_cast<uint32_t>(w));
            if (f != e && *f == static_cast<uint32_t>(w)) continue;
          }
          const double old = base.Trigram(u, v, w);
          const double mixed = LogMix(lambda, old, add.t.tri_logp[i]);
          if (mixed - old < gain) continue;
          if (tri_score(au, av, i, mixed - old) < threshold3) continue;
          tri.emplace_back(static_cast<uint32_t>(w), static_cast<float>(mixed));
          ++added3;
        }
      std::sort(tri.begin(), tri.end());
      out.tri_begin[b] = static_cast<uint32_t>(out.tri_next.size());
      double kept_p = 0, kept_lower = 0;
      for (const auto& e : tri) { kept_p += std::exp(e.second); kept_lower += std::exp(out_bigram(v, e.first)); }
      const double rest = 1 - kept_p, rest_lower = 1 - kept_lower;
      double backoff = 0;
      if (!tri.empty()) {
        if (rest > 0 && rest_lower > 0) backoff = std::log(rest / rest_lower);
        else { backoff = bb >= 0 ? base.t.bigram_backoff[bb] : 0; ++fallback3; }
      }
      out.bigram_backoff[b] = static_cast<float>(std::max(backoff, std::log(1e-12)));
      for (const auto& e : tri) { out.tri_next.push_back(e.first); out.tri_logp.push_back(e.second); }
    }
  }
  out.tri_begin[kept] = static_cast<uint32_t>(out.tri_next.size());
  WriteStats stats;
  if (!WriteModel(argv[3], out, format, &stats)) { std::cerr << "cannot write " << argv[3] << "\n"; return 1; }
  std::printf("{\"lambda\": %.3f, \"gain\": %.3f, \"words\": %u, \"bigrams\": %llu, \"trigrams\": %llu, \"added_bigrams\": %llu, "
              "\"added_trigrams\": %llu, \"fallback_backoffs\": %llu, \"mean_backoff_change\": %.4f, \"bytes\": %llu, "
              "\"hash_collisions\": %llu, \"clamped\": %llu}\n",
              lambda, gain, M, static_cast<unsigned long long>(kept), static_cast<unsigned long long>(out.tri_next.size()),
              static_cast<unsigned long long>(added2), static_cast<unsigned long long>(added3),
              static_cast<unsigned long long>(fallback2 + fallback3), base.t.bigrams() ? backoff_change / M : 0.0,
              static_cast<unsigned long long>(stats.bytes), static_cast<unsigned long long>(stats.hash_collisions),
              static_cast<unsigned long long>(stats.clamped));
  return 0;
}
