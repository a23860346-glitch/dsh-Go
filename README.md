# 独立 WebView 验证（Android 10+，v0.4）

与现有 DSH APK 使用不同包名（`org.dshprobe.webview`），不需要卸载或替换 DSH，无须无障碍、悬浮窗、ADB 或 Ubuntu Chromium。仅用于验证原生 WebView 后台与锁屏执行能力，不是评论读取补丁。

1. **本地后台多轮测试**：安装独立 debug APK，启动后点击按钮 1。程序加载离线多轮模拟页并主动退回桌面（切后台时会弹出提示以区分正常退回桌面与异常闪退），在后台完成展开回复与 4 轮滚动分页，验证后台 `onscroll` 是否被 WebView 延迟派发及仅离线夹具允许定时器补发后的增量结果（预期 `commentTrack=6->12->16->20->24`，`scrollTrack=0->360->720->1080->1440`）。
2. **公开网页后台多轮测试**：粘贴公开分享链接（支持直接粘贴含文案的分享文本），点击按钮 2。程序仅执行正常 HTTPS 页面加载与 4 轮普通滚动，统计滚动位移、估算的评论 DOM 节点数量变化（不等于真实评论条数）、“展开回复/评论”按钮计数、事件执行次数（`nativeScroll`、`synthScroll`、`timer`、`raf`）及 `appOnlyCommentWall` 状态。
   - **客户端唤起与推广跳转抑制**：不放宽 `PUBLIC_PAGE_HOSTS` 白名单。遇到 `xhsdiscover://`、`intent://` 等唤起协议仅拦截并记录；已进入公开笔记详情页后，若遇到跳往 `sem.xhscdn.com` 等推广/下载 CDN 或无手势回跳短链域名，取消跳转并停止测试，记录脱敏属性（仅 `scheme`、`host`、`path`、`redir`、`gest`、`round`，绝不记录查询参数或 Cookie），同时通过 `DownloadListener` 拒绝下载。
   - **门禁停止原则**：遇到登录、验证码、App 专属评论墙或访问限制（URL 或 DOM 检测）会立即以 `access_gate` 停止，绝不绕过。
3. **独立锁屏多轮测试**：点击按钮 3 后，在 10 秒内按电源键锁屏并保持约 15 秒，再解锁查看报告。`lockscreen_background_pass` 表示息屏/锁屏期间 4 轮滚动与模拟加载全部完成。
4. **生命周期与异常诊断**：修复后台 IO 线程与 `WebView.destroy()` 并发重入问题；接入进程级未捕获异常记录与同步运行状态追踪，重启后自动区分“正常退回桌面”与“Java 崩溃 / 系统回收强杀”。

不提供 JS 原生桥，不接受文件/内容 URI，不忽略 TLS 错误，不接入 MCP。卸载不会删除 DSH。
