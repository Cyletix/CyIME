// Host comparisons only (CYIME_T9_WORK_COUNTERS), included inside t9_joint_decoder.cc's namespace: where the sentence meant
// is lost before the pause chooses (tools/ime_lab/recall/recall_at_k.py), and beams that keep lines apart.
//   CYIME_RECALL_WANT=<file>   rows "keys<TAB>sentence meant"
//   CYIME_RECALL_TRACE=<file>  written: one row "S" per pause (what the finished lines are) and one "T" (where it was lost)
//   CYIME_RECALL_WIDE=1        the budgets of the schema may go up to 1024, the sentences of the pause to 256
//   CYIME_CAP_KIND, CYIME_CAP  the beam keeps at most CAP lines of a kind at a place: tail (the word model goes on from the
//                              same two words), head (the same text before the last word), first (the same first word)
int T9RecallMost(int usual, int wide) {
  static const bool on = std::getenv("CYIME_RECALL_WIDE") != nullptr;
  return on ? wide : usual;
}

string T9LineKind(const T9Line& line, char kind) {
  if (kind == 't') return std::to_string(line.lm_prev) + " " + std::to_string(line.lm_id);
  if (kind == 'h') return line.previous ? line.previous->text : string();
  const T9Line* word = &line;
  while (word->previous && word->previous->entry) word = word->previous.get();
  return word->entry ? word->entry->text : string();
}

void T9KeepLines(vector<an<T9Line>>* target, const an<T9Line>& added, size_t beam) {
  static const char kind = [] { const char* v = std::getenv("CYIME_CAP_KIND"); return v && *v ? *v : '\0'; }();
  static const size_t cap = [] { const char* v = std::getenv("CYIME_CAP"); return v && *v ? static_cast<size_t>(std::atoi(v)) : size_t{0}; }();
  if (kind && cap) {
    const string mine = T9LineKind(*added, kind);
    size_t same = 0;
    for (auto it = target->begin(); it != target->end(); ++it)
      if (T9LineKind(**it, kind) == mine && ++same > cap) { target->erase(it); return; }
  }
  if (target->size() > beam) target->pop_back();
}

template <class Graph, class States, class Final>
void T9TraceRecall(const string& input, size_t total, const Graph& graph, const States& states, const Final& final, size_t from_words) {
  static std::FILE* out = [] { const char* v = std::getenv("CYIME_RECALL_TRACE"); return v && *v ? std::fopen(v, "a") : nullptr; }();
  static const std::multimap<string, string> wants = [] {
    std::multimap<string, string> read;
    const char* name = std::getenv("CYIME_RECALL_WANT");
    std::FILE* file = name && *name ? std::fopen(name, "r") : nullptr;
    char row[4096];
    while (file && std::fgets(row, sizeof row, file)) {
      string text(row);
      while (!text.empty() && (text.back() == '\n' || text.back() == '\r')) text.pop_back();
      const size_t tab = text.find('\t');
      if (tab != string::npos) read.emplace(text.substr(0, tab), text.substr(tab + 1));
    }
    if (file) std::fclose(file);
    return read;
  }();
  if (!out) return;
  // The lines both models found together come after those of the word model.
  std::set<const T9Line*> alone;
  if (const auto ends = states.find(total); ends != states.end())
    for (size_t i = 0; i < ends->second.size() && i < from_words; ++i) alone.insert(ends->second[i].get());
  // S: the finished lines, best first: score, who made it (0 the word model alone, 1 both together, 2 the one and the other), text.
  string row = "S\t" + input;
  size_t listed = 0;
  std::set<string> seen;
  for (const auto& ranked : final) {
    if (ranked.second->corrected || !seen.insert(ranked.second->text).second) continue;
    if (++listed > 256) break;
    char number[32];
    std::snprintf(number, sizeof number, "%.3f", ranked.first);
    row += string("\t") + number + " " + (!alone.count(ranked.second.get()) ? "1 " : ranked.second->searched ? "2 " : "0 ") + ranked.second->text;
  }
  std::fprintf(out, "%s\n", row.c_str());
  const auto range = wants.equal_range(input);
  for (auto want = range.first; want != range.second; ++want) {
    const string& text = want->second;
    // The places the words read can take the sentence meant to: (keys, bytes of it).
    using Place = std::pair<size_t, size_t>;
    std::set<Place> from_start{{0, 0}};
    std::map<Place, std::set<Place>> steps;
    size_t furthest = 0;
    for (auto place = from_start.begin(); place != from_start.end(); ++place) {  // ordered by keys: later ones are added ahead
      furthest = std::max(furthest, place->second);
      const auto words = graph.find(static_cast<int>(place->first));
      if (words == graph.end()) continue;
      for (const auto& end : words->second)
        for (const auto& entry : end.second)
          if (!entry->IsPredictiveMatch() && !entry->text.empty() && text.compare(place->second, entry->text.size(), entry->text) == 0) {
            const Place next{static_cast<size_t>(end.first), place->second + entry->text.size()};
            steps[*place].insert(next);
            from_start.insert(next);
          }
    }
    std::set<Place> whole;  // those a way to the end goes through
    if (from_start.count({total, text.size()})) {
      whole.insert({total, text.size()});
      for (auto place = from_start.rbegin(); place != from_start.rend(); ++place)
        for (const auto& next : steps[*place]) if (whole.count(next)) { whole.insert(*place); break; }
    }
    // At each: the number of lines before it, and with at most 1, 2, 4 lines of a kind.
    const auto rank_at = [&](const Place& place, char kind, size_t cap) -> int {
      const auto lines = states.find(place.first);
      if (lines == states.end()) return -1;
      std::map<string, size_t> kinds;
      int rank = 0;
      for (const auto& line : lines->second) {
        if ((place.first == total && !alone.count(line.get())) || line->corrected) continue;
        const bool mine = line->text.size() == place.second && text.compare(0, place.second, line->text) == 0;
        if (kind && ++kinds[T9LineKind(*line, kind)] > cap) { if (mine) return -1; continue; }
        if (mine) return rank;
        ++rank;
      }
      return -1;
    };
    string places;
    for (const auto& place : whole) {
      if (!place.first) continue;
      const auto lines = states.find(place.first);
      std::set<string> tails, heads, firsts;
      size_t count = 0;
      if (lines != states.end())
        for (const auto& line : lines->second) {
          if ((place.first == total && !alone.count(line.get())) || line->corrected) continue;
          ++count;
          tails.insert(T9LineKind(*line, 't')); heads.insert(T9LineKind(*line, 'h')); firsts.insert(T9LineKind(*line, 'f'));
        }
      places += "\t" + std::to_string(place.first) + "," + std::to_string(place.second / 3) + "," + std::to_string(rank_at(place, 0, 0));
      for (const char kind : {'t', 'h', 'f'}) for (const size_t cap : {1, 2, 4}) places += "," + std::to_string(rank_at(place, kind, cap));
      places += "," + std::to_string(count) + "," + std::to_string(tails.size()) + "," + std::to_string(heads.size()) + "," +
                std::to_string(firsts.size());
    }
    // The steps of `whole`, so the way that needs the narrowest beam can be found.
    string ways;
    for (const auto& step : steps) if (whole.count(step.first)) for (const auto& next : step.second) if (whole.count(next))
      ways += (ways.empty() ? "" : " ") + std::to_string(step.first.first) + "," + std::to_string(step.first.second / 3) + ">" +
              std::to_string(next.first) + "," + std::to_string(next.second / 3);
    std::fprintf(out, "T\t%s\t%s\t%d\t%zu\t%s%s\n", input.c_str(), text.c_str(), whole.empty() ? 0 : 1, furthest / 3,
                 ways.empty() ? "-" : ways.c_str(), places.c_str());
  }
  std::fflush(out);
}
