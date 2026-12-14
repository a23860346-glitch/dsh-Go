# 独立 WebView 验证（Android 10+，v0.6）

与现有 DSH APK 使用不同包名（`org.dshprobe.webview`），不需要卸载或替换 DSH，无须无障碍、悬浮窗、ADB 或 Ubuntu Chromium。仅用于验证原生 WebView 前台、后台与锁屏执行稳定性，暂不接入 DSH 或 MCP。

1. **本地后台多轮（按钮 1）**：加载离线多轮模拟页并主动切回桌面（弹出提示区分正常切后台与闪退）。针对后台 Chromium `1000ms` 定时器对齐节流，单轮采用单层定时器测量最大节流延迟 `maxTimerLagMs` + 微任务扩容（仅离线夹具允许定时器补发 `scroll` 事件），预期 4 轮稳定达到 `commentTrack=6->12->16->20->24`、`scrollTrack=0->360->720->1080->1440`。
2. **本地锁屏多轮（按钮 2）**：点击后在 10 秒内按电源键锁屏并保持约 20 秒，再解锁查看报告。`lockscreen_background_pass` 表示息屏/锁屏期间 4 轮滚动与模拟分页全部完成。
3. **公开页前台对照（按钮 3）**：粘贴公开分享链接后在前台保持亮屏可见完成 8 轮普通滚动（不切后台、不补发合成 `scroll` 事件），用于与同一链接的后台测试直接对照，区分网页自身门禁/内存/渲染问题与系统后台机制问题。
4. **公开页后台多轮（按钮 4）**：对同一公开链接加载后切至后台执行 8 轮普通滚动，统计滚动位移、估算评论 DOM 节点数变化（不等于真实评论条数）、`nativeScroll`/`raf`/`maxTimerLagMs` 计数及 `appOnlyCommentWall` 状态。
   - **安全、白名单与门禁即停**：不放宽 `PUBLIC_PAGE_HOSTS` 白名单，路径统一经 `diagnosticPath` 脱敏为 `[redacted]`，绝不记录查询参数、正文、评论文本、账号或 Cookie。遇到登录、验证码、App 专属评论墙或访问限制立即以 `access_gate` 停止；笔记加载后遇到 `sem.xhscdn.com` 等推广/下载 CDN 或无手势短链回跳立即取消跳转并以 `promo_redirect_blocked` / `handoff_redirect_blocked` 停止，同时通过 `DownloadListener` 拒绝下载。
5. **Android 10 进程退出与微阶段诊断**：无需额外权限，记录 Java 未捕获异常、WebView 渲染器退出回调、进程自身 `/proc/self/status` 和 ActivityManager 内存快照（不代表独立渲染器全部内存）、生命周期与毫秒级微阶段轨迹。内存采样限频；同步检查点可能影响测量时序。未记录明确退出事件时报告 `ABRUPT_EXIT_CAUSE_UNKNOWN`，内存压力和后台状态仅是线索，不证明 MIUI 杀进程或 Native 崩溃。不读取 logcat。离线通过要求完整达到 6→24。

不提供 JS 原生桥，不接受文件/内容 URI，不忽略 TLS 错误。卸载不会删除 DSH。

0.6 增加公开页最多 8 轮普通滚动（每轮 520px，原有超时限制不变），记录文档与所选容器滚动轨迹、视口内候选评论节点数、两者是否到达底部（bottomTrack）及原生事件计数。不自动点击展开按钮，不补发公开页事件，不收集正文或评论文本。到达底部或节点增加均不证明完整分页。离线夹具仍为 4 轮。
