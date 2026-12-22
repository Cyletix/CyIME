#ifndef CYIME_T9_SENTENCE_SCORER_H_
#define CYIME_T9_SENTENCE_SCORER_H_
#include <string>
#include <vector>
namespace rime {
// Explicit opt-in only. The retired masked model uses a different vocabulary and graph.
inline bool T9UsesKvScorer(const std::string& model) {
  return model == "t9_rerank" ||
      (model.size() > 10 && model.compare(model.size() - 10, 10, "/t9_rerank") == 0);
}
// Fast cached file-existence check (<50 ns after first lookup; auto-invalidates on model reload).
bool T9SentenceModelAvailable(const std::string& model);
// Inference owns no Rime objects. Requests coalesce to the latest text batch.
bool T9RequestSentenceScores(const std::string& model, const std::string& left_context,
                             const std::vector<std::string>& texts, std::vector<double>* scores);
inline bool T9RequestSentenceScores(const std::string& model, const std::vector<std::string>& texts,
                                    std::vector<double>* scores) {
  return T9RequestSentenceScores(model, std::string(), texts, scores);
}
// Synchronous Tree-Attention KV scoring used inside post-pause RefineOmission on letter layouts.
bool T9ScoreSentencesSync(const std::string& model, const std::string& left_context,
                          const std::vector<std::string>& texts, std::vector<double>* scores);
int T9SentenceRefinementState();
// Nine keys, t9/pause_eos_weight: the sentence end would change the first sentence, so a pause has something to
// refine even when no neural score was asked for (fewer than four characters). Set on every decode outside a
// refinement; T9SentenceRefinementState then reports 2 (ready) when nothing else is pending.
void T9SetPauseEosPending(bool pending);
void T9CancelSentenceScores();
bool T9RefiningSentences();
void T9SetRefiningSentences(bool active);
void T9ReleaseSentenceScorer();
void T9SetGrammarStatus(bool loaded);
std::string T9ScoringStatus();
bool T9SentenceScorerReady();
}
#endif
