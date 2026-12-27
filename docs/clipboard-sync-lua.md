# Lua 剪贴板同步插件

插件在 manifest 中声明 `type: clipboard_sync` 和 `capabilities.clipboard_sync.protocols`。用户选中并启用后，宿主观察本地复制，按键盘可见状态拉取。插件负责网络协议、投递游标和持久化。

## 复制与重试

`push(profile, event_id)` 中的 `event_id` 是宿主为这次复制分配的小写 UUID v4。同一快照的重复通知会合并。再次复制相同文本，只要系统报告了新快照，就会得到新 ID。重试沿用同一 ID 和正文，更新的复制会取代待发项。插件明确返回 `true` 才表示接收成功。

`profile` 只包含内容字段。直接序列化它不会附带事件 ID。协议需要幂等键时，插件应单独传递 ID，并在重试时复用相同的请求参数。不要用正文哈希当作复制事件 ID。

## 拉取与确认

1. 宿主会在拉取前检查 `pull` 和 `acknowledgePull`，缺少任意一个都会报错。`pull()` 无变化时返回 `nil`，请求失败时抛出错误。有投递时返回含 `text`、`hash`、`event_id` 的表。`hash` 是 UTF-8 正文的 SHA-256 小写十六进制值。`event_id` 由插件指定，限 1–256 个不含空格的可打印 ASCII 字符，须唯一标识这次投递。
2. 宿主仅接收非空纯文本。缺少标识、校验失败、本地内容已变或写入失败时不确认。系统标记的敏感内容不上传，也不会被远端内容覆盖。
3. `acknowledgePull(event_id, written)` 接收该次投递的 ID。成功写入时 `written` 为 `true`，本地已有相同正文时为 `false`。插件完成处理后返回 `true`。抛错或未返回 `true` 时，宿主在下次收发前先重试同一确认，保留首次写入结果。确认失败期间只保留最新待发项，确认成功后再推送。如果没有新复制，恢复确认的这次刷新还会继续检查下一条投递。确认操作应幂等，不能误清除后来的投递。

这些重试保证限于当前同步会话。跨进程恢复时，插件需要在返回正文前持久化写入意图，在向服务端确认前持久化处理结果。宿主无法原子地同时修改系统剪贴板和插件配置。

## 配置与网络

`host.config.commit(key, value)` 在工作线程同步提交单个字符串键值，显式传 `nil` 删除。漏传参数会失败。只有返回 `true` 才确认落盘。返回 `false` 时，内存值可能已经变化，不能依靠读回值确认保存成功。`set` 和 `remove` 用于无需等待落盘的配置。

```lua
local state = assert(host.json.encode({ id = event_id, written = written }))
assert(host.config.commit("receipt", state), "同步状态未能保存")
-- 成功后再向服务端确认该次投递。
```

`host.http.request(method, url, headers, body, timeoutMillis)` 沿用联网授权。剪贴板同步插件收到 3xx 时直接拿到响应，宿主不会跟随跳转。DELETE 可携带正文。如果协议要求 HTTPS，插件还需检查用户填写的服务地址。

```lua
local body = host.bin.utf8(assert(host.json.encode({ sessionId = session_id })))
local response = assert(host.http.request("DELETE", url, {["Content-Type"] = "application/json"}, body, 5000))
assert(response.status == 204, "服务端未确认撤销")
```
