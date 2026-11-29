# Android 10 笔记图片：调查、边界与待验收项目

基线：`a23860346-glitch/dsh-Go` 的 `android10-note-photo`，提交 `292308aa3330d2ea81e96b86b10ebbaf708dc2ca`。目标设备为 MIX 2S / Android 10；本轮未连接实体设备。

## 已确认的代码问题

旧 `legacyNotePhoto` 先调用 `target(cap)`，后隐藏控制窗口。初始窗口校验因此可能在隐藏前拒绝；隐藏返回的窗口 ID 未用于后续 `TreeCapture`。`TreeCapture` 通过根节点包名识别自身无障碍悬浮窗，根节点为空便拒绝。控制窗口清单还漏掉了 `awake`（保持亮屏的 1 像素窗口）；本轮将它加入身份识别与配对隐藏/恢复，并保持创建期间的隐藏状态。

这些是代码层面确认的问题，**不能证明用户此前每一条错误都由 DSH 自身窗口导致**。没有原始窗口快照，不能断言 `image_occlusion` 究竟是状态栏、系统悬浮窗或其他窗口造成。

## 不能用白名单解决的系统限制

Android 10 AOSP `AccessibilityController.WindowsForAccessibilityObserver.windowMattersToAccessibility` 会忽略 `FLAG_NOT_TOUCHABLE` 窗口（分屏分隔条除外）。`computeWindowBoundsInScreen` 使用的是 touchable region 的包围盒，不是所有可见像素的边界。因此：

- 无障碍窗口枚举不是 SurfaceFlinger 全部可见图层的清单。
- 无枚举错误，不代表没有未知的可见悬浮图层。
- 已识别悬浮窗的触摸边界不与照片相交，也不能证明其可见内容不相交。
- 自身 View 的窗口 ID 收据只能证明本应用控件的身份及本地隐藏操作，不能证明其他图层不存在，也不是合成器截图完成栅栏。

来源：[Android 10 AOSP 原文件](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android10-release/services/core/java/com/android/server/wm/AccessibilityController.java)，[Android MediaProjection 文档](https://developer.android.com/media/grow/media-projection)。Android 10 普通应用没有 Android 14 的单应用内容投影能力。这里没有引入 root、Shizuku 或新的特权、权限和连接器。

所以本轮**不发布仅凭窗口白名单放行的自动全屏截图**。MCP 的 API 29 分支不再调用 `takeOne`；该方法标记为编译期禁止调用。保留原系统授权、前台服务、停止、熄屏撤销和超时流程，设置入口标明仅用于诊断。授权本身不是允许外发未知图层的依据。

## 可用替代路径的实现

新增 `LegacyNotePhotoShare`：系统单图片分享 → 本机预览重编码后的确切文件 → 用户确认 → 内存暂存 → 小红书中的下一次显式 `screen(image=true)` 返回 `image/jpeg`。

- 只接收 `ACTION_SEND` 的单个 `content://` 图片 URI；不扫描相册，不接受网络 URL，不持久化 URI、原文件、预览或图片。
- 输入至多 12 MB，尺寸至多 3200 万像素；解码采样到最长边不超过 1600，输出至多 4 MB。JPEG/PNG/WebP 转成 JPEG，元数据不转发。EXIF 旋转元数据不保留，以本机预览为准。
- 用户确认的是实际发送的 JPEG 预览。预览用 `FLAG_SECURE`；确认按钮拒绝被遮挡/部分遮挡的触摸。取消不会授权。
- 仅在 Android 10、小红书可读且非受保护页面、允许读取该应用、手机未暂停/停止/锁屏时提供。文件不是屏幕截图，不作为坐标点击证据，也不声称它一定属于当前笔记。
- 一次消费；90 秒过期；新分享替换旧分享；停止任务、关闭手机操控、服务中止或熄屏撤销。独立应用级熄屏接收器覆盖无障碍未运行的情况；90 秒后注销。
- 不改变 MCP 工具名、连接器、独立包名、签名或原有长文读取。没有分享文件时明确拒绝自动投影，而不是继续提示反复授予截图权限。

## 验证记录

- 本地 JVM：19 项测试通过，涵盖真实 RGBA 裁剪、填充行、缓冲区 position/limit、非法尺寸/跨度/截断、配对隐藏、一张图片的并发消费/过期/替换/撤销，以及实际 `McpServer` JSON-RPC/Base64 字节往返与现有 caller 归属测试。使用 Kotlin 2.2.0 编译器、JUnit 4.13.2；只编译所需的真实纯 Kotlin 代码，`FocusObservation` 从现有源文件原样提取以避开无关接口依赖。
- 新分享 Activity、原 MediaProjection 服务、像素解码和本机语言助手：针对 Android 10 API 的编译检查通过（Robolectric `android-all:10-robolectric-5803371` 类型库；资源 ID 用临时声明链接）。这不是模拟器运行，也不等于 Android APK 全量编译。
- `python3 app/tool/l10n_merge.py --check`、Manifest/中英文资源 XML 解析、`git diff --check` 通过。
- 私有 Actions 应运行真实 Gradle 手机相关测试，再编译原固定签名独立安装包；实际结果以该次 Actions 为准。
- 未验证：MIUI 分享菜单、原生预览界面、物理触摸遮挡标记、MIX 2S 解码/内存、真机熄屏/停止、APK 覆盖安装、普通 ChatGPT 连接器最终展示。这些不能用主机测试冒充成功。

## 真机集中验收（一轮安装）

1. 覆盖安装新测试 APK，原版保留；不重建连接器，不再为读图授予 MediaProjection。
2. 保留日常悬浮窗。在相册选择一张无隐私的测试图，系统分享菜单选择「DSH · MCP 单张图片」，检查预览后确认；如确认触摸被遮挡保护拒绝，只在确认时暂时移除遮挡。
3. 返回小红书笔记，在普通 ChatGPT 请求一次图片读取。应显示明确标为用户分享文件的图片；第二次请求不得重复返回。
4. 再分享一次，确认后熄屏再解锁；请求图片应被拒绝。可另测停止任务及 90 秒到期。
5. 未分享图片时，直接请求图片应提示主动分享，不得返回任何全屏投影像素。

完整自动浏览笔记并获取全部图片的原目标，**未实现**。当前安全替代路径每次只接收一张用户主动选择并确认的图片。
