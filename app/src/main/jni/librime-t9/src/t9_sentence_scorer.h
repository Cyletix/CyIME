#ifndef CYIME_T9_SENTENCE_SCORER_H_
#define CYIME_T9_SENTENCE_SCORER_H_
#include <chrono>
#include <memory>
#include <string>
#include <unordered_set>
#include <utility>
#include <vector>
namespace rime {
// Explicit opt-in only. The retired masked model uses a different vocabulary and graph.
inline bool T9UsesKvScorer(const std::string& model) {
  return model == "t9_rerank" ||
      (model.size() > 10 && model.compare(model.size() - 10, 10, "/t9_rerank") == 0);
}
// Fast cached file-existence check (<50 ns after first lookup; auto-invalidates on model reload).
bool T9SentenceModelAvailable(const std::string& model);
// Ends the context of an empty text box that the app filled with the message the keyboard committed there just
// before (PreviousMessage.kt). A mark, so the user dictionary's places (learned_context.h) and the word model's first
// word (T9DecodeJoint) read the start of a sentence, as for an empty box; the sentence model reads the characters
// before it (ExtractTrailingHanContext reads on over marks), for whole sentences and, since 2026-12-24, for the first
// word of two or three characters (ChooseWord, as after a comma).
constexpr char kPreviousMessageEnd = '\x1d';
// The longest sentence the sentence model reads, in characters: with 64 characters of a previous message before it 124 of
// the 126 places the model has. Until 2026-12-26 it was 36, and the pause took no more than 80 letters (some 27 characters of
// full pinyin): one key more, and nothing of the whole input was refined, so that what the pause had put right before
// went back to what the word model alone makes of it.
constexpr size_t kT9MostCharacters = 60;
#if defined(CYIME_T9_WORK_COUNTERS)
size_t T9MostCharacters();  // host comparisons: CYIME_MOST_CHARACTERS
#else
constexpr size_t T9MostCharacters() { return kT9MostCharacters; }
#endif
// The text right after the cursor (what the app reports, as it stands; empty: none, or not known), for a word put right or
// put in in the middle of a sentence (2026-12-26). The models read what is typed together with the Han characters that
// follow it: 「我们下午去 | 吃饭」 canguan is 餐馆, not the 参观 just deleted. For what is typed up to the last key only: the
// beginnings of a search (T9ScoreBeginnings) are read without it. Any thread.
void T9SetTextAfter(const std::string& raw);
// The characters of it that are read; empty: none. Part of what a choice made earlier was made for.
std::string T9TextAfter();
// What the user has just deleted right before the cursor, nothing typed or moved since; empty: nothing. Typed again with the
// same keys it is not what is wanted, or why delete it: what the sentence model makes of it counts for less (WeighRemoved),
// and what was learned from it when it went in counts for nothing. `left_context`: the text before the cursor there.
void T9SetTextRemoved(const std::string& raw, const std::string& left_context);
std::string T9TextRemoved();
// The same for what is typed right after `left_context`: empty where that is another place (part of the input was picked).
std::string T9TextRemovedAt(const std::string& left_context);
// The same where a pause has weighed those keys there before (candidate_policy.cc, DeletedBehind), ln: nothing of what was learned
// speaks for it then, so less is enough. Pieces of 2-6 characters typed after their text, deleted and typed again, 14 keys: of
// 363 that were wrong 75, 87, 97, 109, 122 come right at 1.5, 2, 2.5, 3, 4, of 330 that were right 21, 33, 50, 66, 108 give way.
double T9RemovedCost();
// Whether `text` is, or begins with, what was removed there.
inline bool T9BeginsWith(const std::string& text, const std::string& removed) {
  return !removed.empty() && text.size() >= removed.size() && !text.compare(0, removed.size(), removed);
}
// While one lives, this thread's sentences are pieces of the input that do not reach its end: neither counts.
struct T9PieceOnly {
  T9PieceOnly();
  ~T9PieceOnly();
};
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
// For texts whose last character is typed with its first key only (last_key.h): ln of how likely one of `characters` (with
// the ln of the share of each that counts) is in its place, less ln P of the one that stands there. Read by the rerank model
// computed here alone; false, and nothing to go by, where ONNX Runtime does it, or a key waits.
bool T9LastCharacterGains(const std::string& model, const std::string& left_context, const std::vector<std::string>& texts,
                          const std::vector<std::pair<std::string, float>>& characters, std::vector<double>* gains);
// How much too little the sentence model makes of each of `words`, ln, 0 for nearly all of them. It reads characters and
// learnt from chat: 氯雷他定 standing alone is e^-36 to it where the word counts say e^-16, and a sentence with such a word lost
// to any other reading of its keys, however little sense that made (旅客划定快用完了). That is its not knowing the word, not
// something about the sentence: a word that is dear in the sentence (`at`: where some of `texts`, read after `left_context`,
// have it) is asked about standing alone, once, and what is missing there is the same wherever it stands. 抽屉里 is dear
// alone, and not after 放在: nothing is missing. False, and nothing to go by, where ONNX Runtime does it, or a key waits.
struct T9CountedWord {
  std::string text;
  double counts;                              // ln P by the word counts
  std::vector<std::pair<size_t, size_t>> at;  // number of the text, bytes before the word in it
};
bool T9UnreadWords(const std::string& model, const std::string& left_context, const std::vector<std::string>& texts,
                   const std::vector<T9CountedWord>& words, std::vector<double>* help);
// The most the counts may say of a word that is asked about: the model knows every common one.
double T9UnreadCount();
// A word the word model has never seen (its corpus ends about 2020: 拼多多, 科目二, 盒马) counts for what the dictionary weighs it at plus
// T9UncountedToModel(); one below T9UncountedWeight() for nothing.
double T9UncountedWeight();
double T9UncountedToModel();
double T9ModernToModel();
// How much each of `words` has to give back in a comparison of sentences, ln: 0 unless it is of one or two characters and the sentence model lacks one. It knows
// 8000; the other fifteen hundred of the dictionary (𪨊, 鳎, 婳, 覅) are all one <unk> to it, and each got what they have
// together: 𪨊站长说的 went before 宋站长说的, 蒟蒻 before 律所 (2026-12-29). `known`: gets the characters of `words` it does know.
// Empty: the model is not there.
std::vector<double> T9UnknownWordShares(const std::string& model, const std::vector<std::string>& words,
                                        std::unordered_set<std::string>* known);
// The same as T9ScoreSentencesSync for the beginnings of sentences, of any length from one character on, in a search from the first key to the
// last: T9BeginSentenceSearch, then a T9ScoreBeginnings at every place. What one call reads is there for the next, so a
// beginning costs its last characters only; it is given back when the refinement ends (T9SetRefiningSentences(false)).
// Begin says whether to search at all: not where ONNX Runtime computes the model (it would read all of it every time),
// not once a key waits, and not for a commit that waits for the result when input of `keys` keys would take too long.
bool T9BeginSentenceSearch(const std::string& model, size_t keys, bool further = false);
// Whether there is time in this pause for one more look (nobody waits, less than three quarters of its time gone).
bool T9SearchMayAdd();
// The next refinement leaves that further look out (T9SearchMayAdd is false) and T9FurtherLookLeft says so afterwards: the keyboard
// shows what the search found first, then refines once more for the look. For one refinement; none is left out when nothing else
// was asked for (T9WantRefinement), nor unless what the search found is kept (T9SentencesKept): looked for again in what is left of
// the time, it might come out worse than what is shown already.
void T9LeaveFurtherLook(bool leave);
void T9SentencesKept();
bool T9FurtherLookLeft();
// More to leave out, where the sentences the keys read as typed are found and read well (T9DecodeJoint): the wider pass, the search
// through slips and edits, and what the menu looks up beside them. True: leave them, this refinement shows what it has. The one that
// follows finds the sentences again (what the sentence model read of them is kept) and has the time of a pause of its own.
bool T9LeaveRest();
// The next one leaves out nothing but that (the letter layouts, whose further look costs little).
void T9LeaveOnlyRest();
bool T9RestLeft();
// Keeps something for that step, until it is made or dropped (T9DropFurtherLook).
void T9HoldForRest(std::shared_ptr<void> held);
// Right before the refinement that makes the look: it goes on with the time, with the keys counted and with what was read by the
// one that left it. False: nothing was left, or something was queued since; then T9DropFurtherLook.
bool T9GoOnToLook();
// The look is not made after all: gives back what was read for it. Always after T9LeaveFurtherLook; does nothing once it was made.
void T9DropFurtherLook();
// False: no more of this search (a key waits, or its time is up); take what there is without it.
bool T9ScoreBeginnings(const std::string& model, const std::string& left_context,
                       const std::vector<std::string>& texts, std::vector<double>* scores);
// The search reached the last key.
void T9SentenceSearchDone();
// Whether a second, wider pass may follow: nobody waits for the result, and there is time left.
bool T9SearchMayGoOn();
// Whether something that takes `share` of the time the search has taken so far would still end in time: a slow phone does the
// smaller one instead of losing all of it. In the second step of a pause (T9LeaveRest), where all is read already, the time the
// first took. `wider`: in time for what T9SearchMayGoOn ends, sooner than the rest.
bool T9SearchHasTimeFor(double share, bool wider = false);
// Whether the first pass over so many keys takes less than a fifth of the time there is, going by the searches before: what
// makes every pass a little longer is for such phones only.
bool T9SearchIsQuick(size_t keys);
// The same for a short one where what the first pass found makes little sense: until the wider pass would have to end.
bool T9SearchHasTime();
// Any thread, no lock. A key was queued behind the refinement: it stops at the next place, with what it has. With
// `commit` the queued action puts the first candidate into the text (space, a punctuation mark): it is worth a moment.
void T9KeyWaiting(bool commit);
// The same for somebody who reads on in the list of candidates (the opened page): the second, wider pass of a search stops,
// the first goes on, since what it finds leads that list too.
void T9ListWaiting();
// Before a refinement that a commit waits for already: later keys do not stop it, and it has less time.
void T9SetRefinementAwaited(bool awaited);
bool T9RefinementAwaited();
// Around the pause's choice of a single word (RefineWordChoice), which is no sentence refinement: a key queued meanwhile
// stops the second model there too (T9SecondScores), where it used to read to the end.
void T9SetChoosingWords(bool active);
// Whether the model can score right now. Not read yet: it is read in the background and this says false, so that the
// first word after the keyboard starts does not hold up the next key.
bool T9SentenceModelLoaded(const std::string& model);
// The suggestions after a commit (2026-12-26): what the sentence model makes of each of `texts` (words, single characters)
// going on right after `left_context`, ln P; NaN for one with a character the model does not know. Any thread, no engine
// lock. Only a model that is in memory already is asked, none is read for this. False, and nothing to go by, without one,
// once a key is queued after `keys` were (T9KeysQueued, taken before the first of several calls), and after `limit_ms`.
bool T9ScoreContinuations(const std::string& left_context, const std::vector<std::string>& texts, unsigned keys,
                          double limit_ms, std::vector<double>* scores);
unsigned T9KeysQueued();
// The same without the commits (space, a punctuation mark), which want the refinement they wait for.
unsigned T9LettersQueued();
// The second opinion (second_opinion in tools/ime_lab, 2026-12-24): where the pause chooses among whole sentences, the best few
// of today's choice are read once more by another public language model, t9_second.onnx beside t9_rerank.onnx (the same
// characters, t9_rerank.vocab, and the same network, so T9RerankModel reads it), which learnt from other text than t9_rerank
// did. `gains`: what today's choice gives each of `texts` (comparable among them, NaN: may not lead), `today` the one it
// chose; `learned`: the sentence has a word the user chose (those are left as they are). Returns the one to put first:
// `today` when there is no such file, it is not read yet (it is read in the background the first time it is asked for, and
// on the host at once), or a key waits. `ending`: what is added to its own score of each (T9WeighLastKey; empty: nothing).
size_t T9ChooseWithSecond(const std::string& model, const std::string& left_context, const std::vector<std::string>& texts,
                          const std::vector<double>& gains, const std::vector<char>& learned, size_t today,
                          const std::vector<double>* ending = nullptr);
// The ones T9ChooseWithSecond reads again, best first: of `gains`, the best few as close as it looks to `today`'s.
std::vector<size_t> T9SecondNear(const std::vector<double>& gains, size_t today);
// Whether T9ChooseWithSecond may be asked at all: the file is there (it may not be read yet). For the work before it.
bool T9SecondWanted(const std::string& model);
// What the second model makes of each of `texts` after `left_context` (log probability, as T9ChooseWithSecond reads it), for
// the words weighed one at a time (CandidatePolicy::ChooseWord, 2026-12-25). False, and nothing to go by, where
// T9ChooseWithSecond would keep today's choice: no such file, not read yet, a key waits.
bool T9SecondScores(const std::string& model, const std::string& left_context, const std::vector<std::string>& texts,
                    std::vector<double>* scores);
// Nine keys, no scores asked for: the pause is still to look at these keys (T9SentenceRefinementState 2), for words
// typed by their initials (T9ShorthandSentences). The sentences as typed stay as they are then, T9RefiningSentences is
// false: this may be a pause in the middle of typing.
void T9WantRefinement();
void T9ForgetWanted();  // another layout: its pause is one of its own
// While one lives, the time does not count against the search's (kIdleMs): for work that decides nothing about the first
// candidate (KeepUntaught in t9_sentence_rescore.cc). The rules after it, which do, stop where they would without it.
struct T9TimeAside {
  T9TimeAside();
  ~T9TimeAside();
  std::chrono::steady_clock::time_point began;
};
// A refinement of either kind is under way.
bool T9InPause();
// A key, or a commit nobody waited with, was queued since it began.
bool T9KeyCame();
// While one lives, a refinement of the second kind counts as one of the first (T9RefiningSentences).
struct T9WholePause {
  T9WholePause();
  ~T9WholePause();
};
// The system is short of memory: gives back what the second model takes (about 60 MB) and leaves it for three minutes; then
// the next pause reads it again. Meanwhile the choice is the one without the file. Any thread but the interface's: waits
// for a sentence being read.
void T9RestSecondModel();
int T9SentenceRefinementState();
void T9CancelSentenceScores();
bool T9RefiningSentences();
// While one lives, a refinement under way reads as typing does (T9RefiningSentences is false): the word model alone, no search
// by both models. For what is read by the way, in case it is wanted (2026-12-28).
struct T9AsTyped {
  T9AsTyped();
  ~T9AsTyped();
  T9AsTyped(const T9AsTyped&) = delete;
  T9AsTyped& operator=(const T9AsTyped&) = delete;
};
// During a refinement (T9SetRefiningSentences) somebody's key waits, and this candidate list is gone in a moment: what has
// not begun need not begin. False for a commit, which takes what the refinement makes.
bool T9KeyWaitsForRefinement();
// A refinement that puts back the candidates it showed when it gives way to a key (cyime::RefineOmission with its sentences,
// cyime::TakeFurtherLook): in it, the look-ups that make the words of a sentence (ScriptTranslation::PrepareForMakingSentence)
// may stop half way once a key waits, which T9LookUpMayStop says. Not elsewhere: the nine keys' first step keeps what it made.
struct T9PutsBack {
  T9PutsBack();
  ~T9PutsBack();
  T9PutsBack(const T9PutsBack&) = delete;
  T9PutsBack& operator=(const T9PutsBack&) = delete;
};
bool T9LookUpMayStop();
// The refinement that ended last left something out for a key. What it made is half done: not shown, and to be made again
// when the key turns out to change nothing, or when a space queued before that key wants it.
bool T9RefinementGaveWay();
void T9SetRefiningSentences(bool active);
void T9ReleaseSentenceScorer();
void T9SetGrammarStatus(bool loaded);
std::string T9ScoringStatus();
bool T9SentenceScorerReady();
}
#endif
