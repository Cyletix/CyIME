-- 云候选插件（异步候选提供者）
--
-- 宿主在打字停顿后调用 provideCandidates(request)：本脚本按来源请求百度 / 谷歌，
-- 解析候选文本返回。停顿、加载占位、超时、取消、候选栏插入、去重和选中学习都由宿主负责。
-- 密码框、无痕、终端、内部输入框不会发起调用；请求只带编码、读音和输入形态。

local plugin = {}

local KEY_PROVIDER = "provider"
local BAIDU = "百度"
local GOOGLE = "谷歌"
local DEFAULT_PROVIDER = BAIDU

local BAIDU_URL = "https://olimenew.baidu.com/py?input=%s&inputtype=py&resultcoding=utf-8"
local GOOGLE_URL = "https://www.google.com/inputtools/request?ime=pinyin&num=10&text=%s"
local HTTP_TIMEOUT_MS = 2500
local MAX_RESULTS = 10
local MAX_CACHE = 64

local cache = {}
local cacheOrder = {}

local function trim(s)
  return (tostring(s or ""):gsub("^%s+", ""):gsub("%s+$", ""))
end

local function normalizePinyin(s)
  return (tostring(s or ""):lower():gsub("[^a-z]", ""))
end

local function providerId()
  return trim(host.config.get(KEY_PROVIDER)) == GOOGLE and "google" or "baidu"
end

local function cacheKey(provider, reading)
  return provider .. "|" .. reading
end

local function cacheGet(key)
  return cache[key]
end

local function cachePut(key, items)
  if cache[key] == nil then
    cacheOrder[#cacheOrder + 1] = key
  end
  cache[key] = items
  while #cacheOrder > MAX_CACHE do
    cache[table.remove(cacheOrder, 1)] = nil
  end
end

local function hostHeader()
  return { ["User-Agent"] = "CyIME/cloud-candidates" }
end

-- 百度返回 result 分组：组内每项 [文本, 分数, { pinyin, type }]。
local function parseBaidu(body, reading)
  local data = host.json.decode(body or "")
  if type(data) ~= "table" or data.status ~= "T" or tonumber(data.errno) ~= 0 then return nil end
  local items = {}
  local seen = {}
  local groups = data.result
  if type(groups) ~= "table" then return items end
  for _, group in ipairs(groups) do
    if type(group) == "table" then
      for _, entry in ipairs(group) do
        if type(entry) == "table" and #items < MAX_RESULTS then
          local text = trim(entry[1])
          local meta = entry[3]
          local metaReading = type(meta) == "table" and normalizePinyin(meta.pinyin) or ""
          if text ~= "" and (metaReading == "" or metaReading == reading) and not seen[text] then
            seen[text] = true
            items[#items + 1] = { text = text, comment = "" }
          end
        end
      end
    end
  end
  return items
end

-- 谷歌 Input Tools 返回 ["SUCCESS", [[输入, [候选...], [], {...}]]]。
local function parseGoogle(body)
  local data = host.json.decode(body or "")
  if type(data) ~= "table" or data[1] ~= "SUCCESS" then return nil end
  local items = {}
  local seen = {}
  local groups = data[2]
  if type(groups) ~= "table" then return items end
  for _, group in ipairs(groups) do
    local texts = type(group) == "table" and group[2] or nil
    if type(texts) == "table" then
      for _, value in ipairs(texts) do
        if type(value) == "string" and #items < MAX_RESULTS then
          local text = trim(value)
          if text ~= "" and not seen[text] then
            seen[text] = true
            items[#items + 1] = { text = text, comment = "" }
          end
        end
      end
    end
  end
  return items
end

local function fetch(provider, reading)
  local url = string.format(provider == "google" and GOOGLE_URL or BAIDU_URL, reading)
  local resp = host.http.request("GET", url, hostHeader(), nil, HTTP_TIMEOUT_MS)
  if not resp or resp.status ~= 200 then return nil end
  local body = resp.text or ""
  if provider == "google" then return parseGoogle(body) end
  return parseBaidu(body, reading)
end

-- 只做全拼；26 键可直接从输入还原，14 键/九键靠宿主给的候选读音（reading）。
local function usableReading(request)
  if request.language ~= "zh" or request.scheme ~= "pinyin" or request.mode ~= "keyboard" then return nil end
  local reading = normalizePinyin(request.reading)
  -- 26 键等字母直输布局的原始编码本身就是全拼，优先用它，避免候选注释不全时查错。
  if request.layout_kind == "alphabetic" then
    local typed = normalizePinyin(request.input_text)
    if #typed >= 2 then reading = typed end
  end
  if #reading < 2 or #reading > 64 then return nil end
  return reading
end

function plugin.getSettingsSchema()
  return {
    {
      key = KEY_PROVIDER,
      label = "云候选来源",
      type = "select",
      options = { BAIDU, GOOGLE },
      defaultValue = DEFAULT_PROVIDER,
      helpText = "国内选百度；谷歌需能访问 Google",
    },
  }
end

function plugin.provideCandidates(request)
  if type(request) ~= "table" or not host.http or not host.http.request then return nil end
  local reading = usableReading(request)
  if reading == nil then return nil end
  local provider = providerId()
  local key = cacheKey(provider, reading)
  local cached = cacheGet(key)
  if cached ~= nil then return { candidates = cached } end
  local items = fetch(provider, reading)
  if items == nil then return nil end
  cachePut(key, items)
  return { candidates = items }
end

function plugin.onLoad()
  cache = {}
  cacheOrder = {}
end

function plugin.onUnload()
  cache = {}
  cacheOrder = {}
end

return plugin
