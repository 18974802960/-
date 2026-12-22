# 剪流 Jianliu

一套面向海外短视频创作者的 Windows 与 Android 工具。选择市场和选题，核对画面事实，生成原创新稿，用自己的素材制作竖屏成片。发布由创作者手动完成。

## 安装

以下链接可直接下载 **1.1 公开测试版**，无需登录 GitHub。安卓手机可以独立使用。

| 版本 | 运行环境 | 输出 |
| --- | --- | --- |
| [Jianliu-Android.apk](https://github.com/18974802960/-/releases/download/v1.1.0-beta.1/Jianliu-Android.apk) | Android 10 及以上，使用更新过的 Android System WebView | 720 × 1280，H.264 与 AAC，30 帧每秒 |
| [Jianliu-Windows-Setup.exe](https://github.com/18974802960/-/releases/download/v1.1.0-beta.1/Jianliu-Windows-Setup.exe) | Windows 10 或 11，64 位 x86 电脑 | 1080 × 1920，H.264 与 AAC，30 帧每秒 |

[公开测试版发布页](https://github.com/18974802960/-/releases/tag/v1.1.0-beta.1) · [SHA-256 校验码](https://github.com/18974802960/-/releases/download/v1.1.0-beta.1/SHA256SUMS.txt) · [构建与设备测试](https://github.com/18974802960/-/actions/runs/51194747239) · [安装和下载验证](https://github.com/18974802960/-/actions/runs/51195321196)

安卓包使用每次构建新建的测试证书。不同证书无法覆盖安装，请在换版前备份字幕、文案和复盘记录，确认备份后再卸载旧测试版。Windows 测试安装包没有商业代码签名。请核对上方链接中的 SHA-256 校验码。安装时遵循设备的安全策略。

Windows 在当前用户账户下安装，包含 Node.js 和 FFmpeg。双击桌面快捷方式，保留本机服务窗口，在自动打开的浏览器中操作。如果没有自动打开，复制窗口显示的本机地址。关闭窗口可以停止服务。安卓版本独立运行，不依赖电脑。

## 第一次制作

1. 在顶部选择市场。点「载入示例」可查看本地模板，右侧或页面下方导入自己有权改编的 H.264 MP4 文件。示例播放量是历史数据，程序不附带他人的视频。
2. 若使用 DeepSeek，点「配置 DeepSeek」填写自己的 API Key。验证时读取模型列表，连接成功后可选 DeepSeek 实时检索和改写。Windows 也可通过 DEEPSEEK_API_KEY 环境变量提供密钥。密钥不应出现在源码、命令历史、截图或公开问题中。
3. 在「找选题」填入关键词，按来源与发布时间选择网页线索。点开原始链接核实日期、内容与授权。检索范围受公开索引和服务端可见性限制。网页排序不代表抖音或 TikTok 官方热度。没有服务权限时，可点站内搜索，或按标题、链接、播放量、点赞数、日期五列从表格导入，以制表符分隔。
4. 在「写口播」补充画面要点，选择开场方式。DeepSeek 改写使用目标语言创作，给出标题、标签和分镜建议。本地结构稿要求直接输入目标语言的句子。请核实所有事实，特别是只给标题时。生成的镜头建议供参考，自动选片主要依据运动量、相似度和时间顺序。
5. 点「检查并分句」检查口播。句末需要完整标点，数字请写成文字。语气提示、时间码、字幕标签、标题或括号内容可能导致检查中止。程序不能识别所有语义指令，始终先试听。
6. 导入有权使用的素材，首条建议用二十至三十秒动态素材，配五至十秒口播。原声会移除，画面居中裁切。逐段检查原字幕、主体及署名，调节实色遮挡带。移动字幕需要分段处理。不要遮挡作品署名或来源标识。
7. 选离线系统语音或导入录音。系统配音需要对应地区的已安装语音包。录音模式按实测时长剪辑，句间字幕时间按字词长度估计。若语音合成失败，可改用 WAV、MP3 或 M4A。确认授权和口播后开始导出。手机请保持前台并预留足够空间。
8. 安卓成片写入相册 Movies/Jianliu，字幕、口播和质检报告可分别保存到 Download/Jianliu。Windows 项目保存在用户目录的 Jianliu/projects，项目会留存本机音视频副本。请完整复听、复看后自行发布，清楚注明合成配音。
9. 在「看复盘」录入同一观察周期的播放、完播率和新增关注，比较千次播放涨粉。复盘信息各端本地保存。

## 数据边界与限制

- 成片处理留在本机。Windows 浏览器把素材交给本机 127.0.0.1 服务。Android 通过系统选择器读取指定文件。
- DeepSeek 检索会发送查询词，改写会发送标题、摘要、画面事实、目标市场、账号方向和写稿设置。仅在本次运行中缓存输入的 API 密钥。云服务由用户自行开通和付费，可随时点「清除连接」。查看 [网页检索接口](https://api-docs.deepseek.com/zh-cn/guides/search/) 和 [JSON 输出](https://api-docs.deepseek.com/zh-cn/guides/json_mode/)。
- Windows 兼容原有 OpenAI 看图写稿、搜索和 Azure 语音配置。仅选择相应服务时才使用这些接口。选择看图写稿并单次勾选后，最多上传十张缩略图。浏览器语音预览可能与导出音色不同。
- 录音和视频编码取决于设备。Android 每次一至十段，每段不超过三分钟。Windows 每段最多十分钟、1 GB。两端成片最多两分钟。静态场景较多时可能因运动量不足而停止。可换动态素材、增加镜头或缩短口播。剪辑筛选不能保证平台审核结果、播放量或涨粉。

## 从源码构建

共享界面和时间线算法位于 studio.cjs。Windows 用 Node.js 和 FFmpeg，在用户的本地回环地址提供工作台。安卓包内置界面，原生 Java 调用 MediaCodec、MediaExtractor、MediaMuxer、TextToSpeech 和 MediaStore。手机只需要网络权限，网络用于可选的云服务和打开外部链接。

- 使用 Node.js 22 运行 `node ci/test.cjs`，验证市场样稿、路径、字幕、时间线和模拟 API 响应。
- Windows 上在 Inno Setup 6 与 Node.js 22 环境执行 `./ci/windows.ps1`。构建脚本包含一次实际合成测试。
- Linux 安装 JDK 17、Node.js 22 和 Android SDK，设置 ANDROID_HOME，运行 `bash ci/android.sh`。如需连续覆盖升级，请在可信环境通过 JIANLIU_KEYSTORE 和 JIANLIU_STORE_PASS 设置自行保管的签名密钥，切勿提交密钥。
- 在 main 分支更新 BUILD.txt 或手动触发 Jianliu installers 工作流完成打包。安卓设备测试与正式包分离。

## 组件

- [Node.js](https://nodejs.org/) 提供桌面运行时。
- Windows 随附独立的 [FFmpeg 与 FFprobe](https://www.gyan.dev/ffmpeg/builds/) 可执行文件，参见其随附许可证和[源代码及构建信息](https://www.gyan.dev/ffmpeg/builds/#source-code)。
- Android 使用系统提供的媒体编解码器。
