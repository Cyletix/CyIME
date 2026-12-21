// 按键落点（会话属性 cyime_touch，librime NearSearchCorrector::RefreshTouch）。argv[1]：还不存在的目录。
// - 不给落点：邻键代价都一样，按词的常用程度排，和以前一样；
// - 给了落点：手指偏向哪个键，就先出按那个键读的词；
// - 删掉最后一个字母后，剩下的字母落点照算（键盘下一次按键才重发）；
// - 落点说的不是这串字母（换了一串）：当没有。
// - 打的字母本身读得通：不管按得多偏，打出来的字都排第一。
#include <rime_api.h>
#include <cstdio>
#include <filesystem>
#include <fstream>
#include <string>

namespace {
RimeApi* api;
RimeSessionId session;
int failures = 0;

std::string List() {
  std::string all;
  RimeCandidateListIterator it = {0};
  if (api->candidate_list_begin(session, &it)) {
    while (api->candidate_list_next(&it)) all += (all.empty() ? "" : " ") + std::string(it.candidate.text);
    api->candidate_list_end(&it);
  }
  return all;
}

void Expect(const char* what, const std::string& got, const std::string& wanted) {
  std::printf("%s %s：%s\n", got == wanted ? "对" : "错", what, got.c_str());
  if (got == wanted) return;
  std::printf("   应为：%s\n", wanted.c_str());
  ++failures;
}

// 像键盘那样：每个键之前先交到这个键为止的落点。
std::string Type(const std::string& code, const std::string& touch) {
  api->clear_composition(session);
  size_t at = 0;
  for (size_t i = 0; i < code.size(); ++i) {
    if (!touch.empty()) {
      at = touch.find(';', at + (i > 0));
      api->set_property(session, "cyime_touch", touch.substr(0, at).c_str());
      if (at == std::string::npos) at = touch.size();
    }
    api->process_key(session, code[i], 0);
  }
  return List();
}
}  // namespace

int main(int argc, char** argv) {
  if (argc != 2 || !std::filesystem::create_directory(argv[1])) return 1;
  const auto root = std::filesystem::absolute(argv[1]);
  std::filesystem::create_directory(root / "user");
  std::ofstream(root / "default.yaml") << "config_version: '1'\nschema_list:\n  - schema: touch\n";
  std::ofstream(root / "touch.schema.yaml") << R"(schema: {schema_id: touch, name: touch, version: '1'}
engine:
  processors: [speller, selector, express_editor]
  segmentors: [abc_segmentor, fallback_segmentor]
  translators: [script_translator]
  filters: [uniquifier]
speller: {alphabet: abcdefghijklmnopqrstuvwxyz}
translator:
  dictionary: letters
  enable_user_dict: false
  enable_correction: true
  cyime_neighbor_correction: true
)";
  std::ofstream(root / "letters.dict.yaml") << R"(---
name: letters
version: '1'
sort: by_weight
use_preset_vocabulary: false
...

)" << "很\then\t1000\n汉\than\t300\n包\tbao\t500\n";
  api = rime_get_api();
  const auto shared = root.string(), user = (root / "user").string();
  RIME_STRUCT(RimeTraits, traits);
  traits.shared_data_dir = shared.c_str();
  traits.user_data_dir = user.c_str();
  traits.app_name = "rime.test";
  api->setup(&traits);
  api->initialize(&traits);
  if (api->start_maintenance(True)) api->join_maintenance_thread();
  session = api->create_session();
  if (!api->select_schema(session, "touch")) return 3;
  api->set_property(session, "cyime_neighbors", "a:se;s:ae;e:sa");
  Expect("没有落点", Type("hsn", ""), "很 汉");
  Expect("偏向 a", Type("hsn", "h;sa3e60;n"), "汉 很");
  Expect("偏向 e", Type("hsn", "h;se3a60;n"), "很 汉");
  Expect("隔壁键太远、不交", Type("hsn", "h;sa3;n"), "汉");
  Type("hsnb", "h;sa3e60;n;b");
  api->process_key(session, 0xff08, 0);  // BackSpace
  Expect("删掉最后一个字母", List(), "汉 很");
  api->set_property(session, "cyime_touch", "b;sa3e60;n");
  Expect("落点是别的字母的", Type("hsn", ""), "很 汉");
  Expect("打的读得通", Type("han", "h;ae1s70;n"), "汉 很");
  api->destroy_session(session);
  api->finalize();
  return failures ? 2 : 0;
}
