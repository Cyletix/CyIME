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
// The Han characters right before the composition, with the "\x1e" mark of known context kept: the context of the
// sentence model as it was read before 2026-12-23 (nine keys still read it so, see ExtractTrailingHanContext).
std::string T9TrailingHanContext(const std::string& raw);
// Ends the context of an empty text box that the app filled with the message the keyboard committed there just
// before (PreviousMessage.kt). A mark, so the user dictionary's places (learned_context.h), the word model's first
// word (T9DecodeJoint) and the menu's word choice (ChooseWord) read the start of a sentence, as for an empty box;
// only the sentence model reads the characters before it (ExtractTrailingHanContext reads on over marks).
constexpr char kPreviousMessageEnd = '\x1d';
// Inference owns no Rime objects. Requests coalesce to the latest text batch.
bool T9RequestSentenceScores(const std::string& model, const std::string& left_context,
                             const std::vector<std::string>& texts, std::vector<double>* scores);
inline bool T9RequestSentenceScores(const std::string& model, const std::vector<std::string>& texts,
                                    std::vector<double>* scores) {
  return T9RequestSentenceScores(model, std::string(), texts, scores);
}
// Synchronous Tree-Attention KV scoring used inside post-pause RefineOmission on letter layouts.
// Texts shorter than min_characters get no score (NaN).
bool T9ScoreSentencesSync(const std::string& model, const std::string& left_context,
                          const std::vector<std::string>& texts, std::vector<double>* scores,
                          int min_characters = 4);
// The same for the beginnings of sentences, of any length from one character on, in a search from the first key to the
// last: T9BeginSentenceSearch, then a T9ScoreBeginnings at every place. What one call reads is there for the next, so a
// beginning costs its last characters only; it is given back when the refinement ends (T9SetRefiningSentences(false)).
// Begin says whether to search at all: not where ONNX Runtime computes the model (it would read all of it every time),
// not once a key waits, and not for a commit that waits for the result when input of `keys` keys would take too long.
bool T9BeginSentenceSearch(const std::string& model, size_t keys);
// False: no more of this search (a key waits, or its time is up); take what there is without it.
bool T9ScoreBeginnings(const std::string& model, const std::string& left_context,
                       const std::vector<std::string>& texts, std::vector<double>* scores);
// The search reached the last key.
void T9SentenceSearchDone();
// Any thread, no lock. A key was queued behind the refinement: it stops at the next place, with what it has. With
// `commit` the queued action puts the first candidate into the text (space, a punctuation mark): it is worth a moment.
void T9KeyWaiting(bool commit);
// Before a refinement that a commit waits for already: later keys do not stop it, and it has less time.
void T9SetRefinementAwaited(bool awaited);
// Whether the model can score right now. Not read yet: it is read in the background and this says false, so that the
// first word after the keyboard starts does not hold up the next key.
bool T9SentenceModelLoaded(const std::string& model);
int T9SentenceRefinementState();
void T9CancelSentenceScores();
bool T9RefiningSentences();
void T9SetRefiningSentences(bool active);
void T9ReleaseSentenceScorer();
void T9SetGrammarStatus(bool loaded);
std::string T9ScoringStatus();
bool T9SentenceScorerReady();
}
#endif
