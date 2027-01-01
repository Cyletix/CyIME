#pragma once
#include <string>
#include <vector>

namespace rime { class Context; }

namespace cyime {
bool RefineOmission(rime::Context* context);
// Nine keys: the look the last refinement left out (T9LeaveFurtherLook). False, and the menu as it was, when a key or a commit
// waits by then or comes meanwhile.
bool TakeFurtherLook(rime::Context* context);
// The last RefineOmission stopped half way for a key and left the menu as it was: it is worth doing again. Asked once: the next
// pause may be of a scheme that has no such look-up.
bool TakeRefineOmissionGaveWay();
void NoteRefineOmissionGaveWay();  // the same for a second step that was not begun
// After a pause: which of the words that read all the keys fits what is typed before them (t9/word_choice_weight).
// True when another word leads the menu now.
bool RefineWordChoice(rime::Context* context);
// After the sentences are weighed: 他, 她 or 它 in the first one as typed here last (recent_pronoun.h), also where the engine
// made it with another one only. True when another sentence leads the menu now.
bool RefinePronoun(rime::Context* context);
// The first sentence with a homophone put right (homophone_slips.h), or with a number written as one (numeral_spans.h).
bool RefineHomophone(rime::Context* context);
// The word it chose for what is being typed no longer comes first (the user has it forgotten).
void DropWordChoice(rime::Context* context);
// After a commit: the sentences the last pause weighed go. Typed again, the same keys were given the order of a misread word
// against the one read right from before the user picked it (nine keys weigh a sentence learned whole no more; 2026-12-28).
void DropWeighedSentences();
// The sentences the pause has just weighed are kept with the keys and the text before them, in case what goes in is deleted and typed
// again (PolicyTranslation::DeletedBehind).
void NoteWeighedSentences(rime::Context* context);
void NoteWeighedLead(rime::Context* context);  // when the pause is done
// Called under the engine lock, before any schema/session is created.
// user_dir: what the user hid or pinned. shared_dir: the deployed set in use (RimePaths.active).
void InitializeCandidatePolicy(const std::string& user_dir, const std::string& shared_dir);
bool HideCandidate(const std::string& text);
bool RestoreCandidate(const std::string& text);
// Texts hidden by the former long-press "delete"; kept only so they can be restored.
std::vector<std::string> HiddenCandidates();
}
