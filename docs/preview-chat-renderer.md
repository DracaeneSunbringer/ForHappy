# 群聊 WebView 渲染预览版

本分支将普通外观下的群聊消息区域交给单个 WebView 渲染，保留原生导航、输入、消息轮询、菜单、图片/视频查看和发送接口。它不再把社区 CSS 气泡逐项翻译成 Compose 参数。共享 Cookie 保留。

## 装扮加载与维护

- 上游：`kourou25/jinhuan`，固定源码版本 `a36cd6f197a3c8507e84296b80a4aa8b19a4f564`。
- `app/src/main/assets/chat/vendor/` 保留原始 MIT 许可证、源文件哈希和提取后的 DOM 构造函数。`tools/web-chat/vendor.mjs` 可从相应本地源码快照重新生成。
- 气泡、称号、徽章、回应框和头像框共用上游 CSS 类名、基础样式、可见性处理及动画适配器；CSS 头像框直接使用 DOM 伪元素。
- 上游 `community-skins.js` 继续按站点目录、hash 和可见性加载装扮 CSS/图片。新增符合现有协议的装扮不需要客户端按 ID 加分支。上游改变消息 DOM 或增加脚本能力时，仍需要更新固定渲染层。
- 历史视口最多保留 200 条消息节点，使用“查看更早/更新消息”切换窗口；数据仍由原生控制。长按、回复、回应、表情、重试、历史跳转等事件按消息 ID 返回原生。
- App 主题映射到 WebView 的 `isLightTheme`，页面使用网页深浅色样式；动画同时遵从系统媒体偏好和页面/行可见性。
- 伪装界面、私聊、部分弹窗/预览仍使用现有原生渲染。WebView 不支持消息通道或初始化失败时，群聊也回退到兼容显示；该回退仍有旧 CSS 子集的限制。

## 状态与网络修复

1. 发送确认以服务端 ID 幂等合并；轮询先确认乐观消息后，POST 返回不会再将消息从列表中删掉。
2. 已读需要 App 位于前台。WebView 群聊还必须上报实际渲染到末尾的消息 ID，不由后台轮询直接确认。
3. 聊天缓存、草稿、置顶/静音和游标使用账号数据库。切换账号会取消旧会话任务、清空旧视图并重建会话；HTTP 请求也跟随调用协程取消。原有无账号归属的缓存保留在旧数据库，不自动归给当前登录者。显示偏好和共享 Cookie 仍使用应用级存储。
4. 网关发生不确定 IO 错误时，不自动重放 POST/PUT/PATCH/DELETE。关闭 OkHttp 隐式连接失败重试；GET/HEAD/OPTIONS 的显式直连回退仍保留。
5. Rust 生命周期操作串行化；停止/重启前清空可用端口并清除 WebView 代理，启动失败不继续发布旧端口。

WebView 的普通 HTTPS CONNECT 路径仍由 Rust 负责目标解析与优选 IP、由 WebView 自己负责 TLS；原生拦截路径可以使用 Rust TLS/ECH。DoH 失败时原有系统解析回退保留。这不表示 CONNECT 隧道能自动使用 Rust ECH。

## 复核方式

Android：在已配置的 Android/JDK 环境运行 `gradlew.bat :app:testDebugUnitTest :app:assembleRelease :app:lintRelease`。检查 APK 的包名、版本、arm64 JNI 和签名与上一个发行版一致。

浏览器：

```powershell
npm.cmd ci --prefix tools/web-chat --ignore-scripts --no-audit --no-fund
node tools/web-chat/vendor.mjs <jinhuan源码目录>
node tools/web-chat/catalog-fixtures.mjs <jinhuan源码目录> <meme-hall-skins源码目录> <fixture.json>
node tools/web-chat/smoke.mjs <结果目录> <Chrome.exe路径> <fixture.json>
```

浏览器用本地服务器和独立 profile，不访问真实账号或发送线上消息。通用用例检查 `!important`、深色媒体条件、动画偏好、最小高度、图片边框、纯 CSS 头像框，以及安全文本、消息窗口、回复事件、内置称号和社区目录的 DOM/脚本构造。目录中的 CSS 经上游实际服务端编译函数生成。

这是预览实现。桌面 Chromium 自动验证不能替代 Android 真机上的 WebView 版本差异、触摸操作、键盘/滚动、主题媒体条件、帧率、内存和实际网络路径验证；未进行登录态线上发送测试，也未重编未修改的 Rust JNI。
