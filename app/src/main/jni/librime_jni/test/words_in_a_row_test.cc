// 仓颉速成连着打几个字（#1199）：码表里有单字，也有按各字编码连起来的词。argv[1]：还不存在的目录。
// - 打一个字（两码以内）只出单字，和没有词的时候一样；
// - 再长：先出整串对得上的词，再出整句，最后总是列得出开头的词和字，先选一个字也行。
// 不写 translator/single_code_length 的方案（仓颉、五笔）照旧。走完整的引擎：部署小码表、按键、看候选。
#include <rime_api.h>
#include <cstdio>
#include <filesystem>
#include <fstream>
#include <string>

namespace {
RimeApi* api;
int failures = 0;

void Expect(RimeSessionId session, const char* code, const std::string& wanted) {
  api->clear_composition(session);
  for (const char* key = code; *key; ++key) api->process_key(session, *key, 0);
  std::string all;
  RimeCandidateListIterator it = {0};
  if (api->candidate_list_begin(session, &it)) {
    while (api->candidate_list_next(&it)) all += (all.empty() ? "" : " ") + std::string(it.candidate.text);
    api->candidate_list_end(&it);
  }
  std::printf("%s %s：%s\n", all == wanted ? "对" : "错", code, all.c_str());
  if (all != wanted) {
    std::printf("   应为：%s\n", wanted.c_str());
    ++failures;
  }
}

void Schema(const std::filesystem::path& root, const std::string& id, const char* extra) {
  std::ofstream(root / (id + ".schema.yaml")) << "schema: {schema_id: " << id << ", name: " << id << R"(, version: '1'}
engine:
  processors: [speller, selector, express_editor]
  segmentors: [abc_segmentor, fallback_segmentor]
  translators: [table_translator]
  filters: [uniquifier]
speller: {alphabet: abcdefghijklmnopqrstuvwxyz}
translator:
  dictionary: words
  enable_user_dict: false
  enable_sentence: true
)" << extra;
}
}  // namespace

int main(int argc, char** argv) {
  if (argc != 2 || !std::filesystem::create_directory(argv[1])) return 1;
  const auto root = std::filesystem::absolute(argv[1]);
  std::filesystem::create_directory(root / "user");
  std::ofstream(root / "default.yaml") << "config_version: '1'\nschema_list:\n  - schema: quick\n  - schema: plain\n";
  Schema(root, "quick", "  single_code_length: 2\n");
  Schema(root, "plain", "");
  // 我 的 hi，们 on，们的另一种写法 os；说明 yuab；日 a，明 ab。
  std::ofstream(root / "words.dict.yaml") << R"(---
name: words
version: '1'
sort: by_weight
use_preset_vocabulary: false
columns: [text, code, weight]
encoder:
  rules:
    - {length_equal: 2, formula: "AaAzBaBz"}
    - {length_equal: 3, formula: "AaAzBaBzCaCz"}
...

)" << "的\thi\t900\n我\thi\t800\n们\tos\t500\n人\to\t700\n说\tyu\t300\n就\tyu\t400\n日\ta\t600\n明\tab\t200\n月\tb\t100\n"
      << "我们\t\t90\n说明\t\t30\n说明的\t\t20\n";
  api = rime_get_api();
  const auto shared = root.string(), user = (root / "user").string();
  RIME_STRUCT(RimeTraits, traits);
  traits.shared_data_dir = shared.c_str();
  traits.user_data_dir = user.c_str();
  traits.app_name = "rime.test";
  api->setup(&traits);
  api->initialize(&traits);
  if (api->start_maintenance(True)) api->join_maintenance_thread();
  const auto session = api->create_session();
  if (!api->select_schema(session, "quick")) return 3;
  Expect(session, "y", "就 说");             // 一码：只补全到单字，不带出「说明」
  Expect(session, "hi", "的 我");            // 两码：单字，不带出「我们」
  Expect(session, "hios", "我们 的们 的 我");  // 整串对得上的词、整句、开头的字
  Expect(session, "yua", "就日 就 说");        // 打到一半：同以前，词不抢在前面
  Expect(session, "yuab", "说明 就明 就 说");
  Expect(session, "yuabhi", "说明的 说明 就 说");  // 整句和词一样时只出一个
  Expect(session, "hiosyu", "我们就 我们 的 我");
  if (!api->select_schema(session, "plain")) return 3;
  Expect(session, "hios", "我们");           // 没写这个设置的方案：照旧
  Expect(session, "hi", "的 我 我们");
  api->destroy_session(session);
  api->finalize();
  return failures ? 2 : 0;
}
