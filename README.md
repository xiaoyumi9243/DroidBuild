# DroidBuild — 在安卓手机上构建安卓应用

DroidBuild 是一个使用 **Material 3 + Jetpack Compose** 编写的安卓应用，内置一套基于
**Termux（bionic aarch64）** 的构建环境，可在手机上完成下载工具链、创建工程、调用
Gradle 编译 Debug / Release APK 的完整流程。

## 功能流程

1. **权限页**：请求通知与存储权限（targetSdk 28，旧版 `READ/WRITE_EXTERNAL_STORAGE`
   仍可在 Android 13+ 授予外部存储访问），网络权限为安装期授予。
2. **环境选择页**：
   - **AGP 可选 9.0 / 8.7 / 8.1 / 7.4 / 7.0 / 4.2**（含 9.x 主线与更旧版本）；
   - `Gradle` 为**必选项，锁定不可移除**，其版本随所选 AGP 自动匹配兼容版本；
   - OpenJDK 可选 **17 / 21 / 25**（Termux 仓库已不再提供 JDK 8）；
   - Android SDK（compileSdk）可选 **API 37 到 21**；
   - 可勾选原生工具 **aapt2 / d8 / apksigner**。
3. **下载安装页**：前台服务 + 通知，展示每个组件的进度；下方有实时命令行日志区，把
   索引解析、下载 URL、`dpkg-deb -x` 等命令行过程实时回显，避免长时间无反馈。
4. **主页**：环境摘要、「新建项目」按钮、已创建项目列表；**长按项目卡片**弹出菜单可
   删除项目（连同整个项目目录一并删除，删除前有确认对话框）；右上角「浏览文件」按钮可
   打开系统 SAF 选择器并定位到私有目录，终端按钮可打开内置 Termux 交互式终端。应用内置
   `DocumentsProvider`（authority `com.xiaoyumi.droidbuild.files`），通过 SAF 暴露整个
   私有目录，支持浏览、打开、新建、重命名与删除，且做了路径穿越防护。环境已安装时启动
   直接进入主页，不再回到权限页。
5. **新建项目向导**：项目名称、包名、minSdk、compileSdk（用已装 SDK）、项目路径、
   语言（默认 Kotlin）、Jetpack Compose（默认关闭，且仅 Kotlin 可用；选 Java 时自动
   取消并禁用）。生成的示例工程是**最小可跑通壳**：`android.app.Activity` + 程序化
   `TextView` 显示 Hello World，使用系统 `@android:style/Theme.Material.Light.NoActionBar`
   主题，**不引入 AppCompat / Material 等任何第三方库**（Compose 仅在勾选时才加入依赖）。
6. **项目页**：右上角开始按钮，选择构建 **Debug / Release**；日志区文本可选择，上方有
   「复制全部」与「导出日志」（写入项目目录 build-log.txt）按钮。构建成功后，若项目位于
   私有目录，会先把 APK 复制到公共 **Documents/DroidBuild**（带百分比进度弹窗，直接 File
   写入失败时自动走 MediaStore 兜底）；项目本就在公共目录则不复制。随后弹出结果界面，
   名称与图标通过 APK 归档自身的 Resources 解析（labelRes/iconRes），不再显示资源 ID 数字
   或默认图标；点「安装」通过 FileProvider 内容 URI 调起系统应用安装器（已声明
   REQUEST_INSTALL_PACKAGES），若打开失败会在 Snackbar 显示具体原因。
7. **内置终端**：主页右上角终端按钮打开。终端直接使用 **Termux 官方终端组件**（termux-app
   的 terminal-emulator / terminal-view 源码已移植进本工程，包名保持 `com.termux.terminal` /
   `com.termux.view`）：PTY 伪终端 + 完整 ANSI/VT 转义、硬件键盘、软键盘 IME、文本选择手柄、
   双指缩放、命令历史与全彩色输出。PTY 由自带 JNI 库 `libtermux.so`（用 NDK r21e 编译，
   arm64-v8a）创建，shell 指向私有前缀的 `usr/bin/sh` 并注入与构建器完全相同的环境变量
   （PATH 前置 wrappers、LD_LIBRARY_PATH、JAVA_HOME 等）。Termux 脚本的 shebang 写死了上游
   绝对路径，安装器在 `env/wrappers` 为这类脚本生成同名包装器（解释器重映射到私有前缀，
   兼容 `/usr/bin/env` 形式），`pkg` 等脚本命令可直接运行；bash 已加入默认依赖。
8. **签名密钥管理**：主页右上角钥匙按钮进入。可**新建签名密钥**（生成 JKS，填名称/密码/
   别名/别名密码；打开「更多选项」可再填有效期、CN、OU、O、L、ST、C，不打开则用合理默认），
   也可**导入**已生成的密钥（点密钥卡片，输入密码/别名/别名密码，用 `keytool -list` 校验，
   通过后标记为可用）。`keytool` 与 `apksigner` 都以 `java -jar / java <MainClass>` 方式
   直调，绕开 Termux 脚本写死的 shebang。release 构建后弹出**选择签名密钥**对话框，
   `zipalign`（优先 Termux 自带版本，没有则跳过对齐）+ `apksigner` 签名，签名后的 APK 再
   按目录规则复制到公共目录并弹出安装对话框。构建 release 前若没有任何已导入的密钥，
   会直接提示并给出跳转入口——避免"构建成功但装不上"。

9. **多环境（完全隔离）**：主页右上角图层按钮进入「环境管理」。每个环境是一个独立目录
   （`files/<id>`，默认环境 `files/env`，新建的依次 `env1`、`env2`…），各自拥有 Termux 前缀、
   JDK、Gradle、Android SDK，**以及自己的项目列表和签名密钥**——环境 B 看不到环境 A 的项目与密钥。
   支持新建、切换、更改配置、重置、删除。
   - **多 SDK 共存**：一个环境可同时装 API 36 和 37，创建项目时可选任一已装 API 作为 compileSdk，
     也可随时添加/移除；移除后对应 platform 与 build-tools 会被清理。
   - **更改配置**：改 AGP / Gradle / JDK / SDK 后，被移除的旧组件（旧 JDK、旧 Gradle、移出列表的
     platform 与 build-tools）自动删除，再下载新选择的版本。
   - **重置环境**：清空该环境所有已下载的工具链（保留项目与签名密钥），按当前配置重新下载安装。
   - **取消保护**：从"新建环境"进入配置页时有返回按钮；中途返回会删掉这个尚未装好的空环境，
     不会留下"已创建但不可用"的条目。只有应用首次配置第一个环境时没有返回按钮。

## 架构

```
core/
  ToolManifest.kt   组件目录与下载 URL（镜像/版本集中在此，便于升级）
  EnvManager.kt     磁盘布局与环境变量（JAVA_HOME / ANDROID_HOME / PATH 等）
  Downloader.kt     HTTP 下载（含重定向、进度）与防 zip-slip 的解压
  EnvInstaller.kt   安装编排：bootstrap → dpkg 安装 .deb → Gradle → platform
  ShellExecutor.kt  用 Termux 的 usr/bin/sh 执行命令、调用 gradle
  DownloadService.kt 前台服务，对外暴露 StateFlow 进度
data/               EnvConfig / ProjectInfo 模型与 SharedPreferences 持久化
scaffold/           ProjectScaffolder 生成 Gradle 工程与 Java/Kotlin/Compose 模板
ui/screens/         权限、环境选择、安装、主页、新建、项目六个 Compose 页面
```

### 安装流程（关键细节）

1. **引导包**：下载 `bootstrap-aarch64.zip`（可选镜像加速），解压到应用私有目录的 `usr/`。
   Termux 的 zip 里只有 `bin/`、`lib/` 等目录内容，**没有** `usr/` 这一层，因此必须解压到
   `usr/` 之下，否则 `usr/bin/sh` 不存在，后续所有命令都会失败。
2. **符号链接**：zip 无法保存符号链接，引导包用 `SYMLINKS.txt`（格式 `<目标>←<相对路径>`）
   记录。解压后需逐条重建，例如 `dash←./bin/sh`；相对目标以链接所在目录为基准，绝对目标中的
   `/data/data/com.termux/files/usr` 要重映射到私有前缀。
3. **软件包解析**：仓库 `.deb` 版本号不断轮换，不能写死。改为抓取 `Packages` 索引，按包名
   解析 `Depends` 递归求依赖闭包（openjdk-17 + aapt2 + d8 + apksigner 实测 44 个包）。
4. **解包重映射**：Termux `.deb` 内部路径是 `./data/data/com.termux/files/usr/...`，直接
   `dpkg -i` 会写到无权限的系统目录。改用引导包自带的 `dpkg-deb -x` 解到临时目录，再用
   `cp -a` 把 `.../usr/.` 拷入私有前缀（保留符号链接与权限位）。
5. **动态库**：上游二进制内嵌 `RUNPATH=/data/data/com.termux/files/usr/lib`，在沙箱里不存在，
   因此所有命令注入 `LD_LIBRARY_PATH=$PREFIX/lib`。
6. **执行权限**：Android 10+ 禁止 targetSdk ≥ 29 的应用在私有目录执行二进制，故本应用
   `targetSdk = 28`（与 Termux 同做法），并把文件标记为可执行。
7. **下载源地区与容错**：环境选择页提供「美国 / 中国」两个地区。美国直连 GitHub 与
   Termux 官方源、不加代理；中国对 GitHub 加 `gh-proxy` 代理，Termux 软件源优先清华 /
   中科大 / 上海交大镜像，Gradle 优先腾讯云 / 阿里云镜像。Android 平台包的真实文件名
   取自 Google `repository2-3.xml`，带 `_rNN` 修订后缀（如 `platform-36_r02.zip`、
   `platform-37.0_r02.zip`，旧 API 用 `android-21_r02.zip` 等），已在代码中逐个 API 映射，
   不再使用会 404 的 `platform-<api>.zip`。每个组件完成后写标记，重进或重试时跳过已完成项；
   下载走 `.part` 临时文件并通过 Range 断点续传，单源 15 秒无数据即自动轮换下一个源；
   单个包失败进入后续重试轮（共 3 轮），解包失败的损坏归档会被删除以便重新下载。
   前台服务持有 PARTIAL_WAKE_LOCK，切后台也能继续。
8. **临时目录**：Termux 版 OpenJDK 把 `java.io.tmpdir` 硬编码为不可创建的上游
   `/data/data/com.termux/files/usr/tmp`。应用在私有目录建 `tmp/`，并通过 `JAVA_OPTS` /
   `GRADLE_OPTS` 及 Gradle 命令行 `-Djava.io.tmpdir` 覆盖（含 fork 出的构建 JVM），
   避免 Gradle 初始化虚拟文件系统时因临时目录不存在而中止。
9. **Build-Tools 与许可证**：AGP 编译需要 build-tools（d8/apksigner/zipalign），若缺失会
   按默认版本（34.0.0）自动下载，而 SDK 许可证未接受时直接失败。因此安装时同步装好与所选
   API 匹配的 build-tools（压缩包内层目录是历史命名 `android-XX`，需重命名为版本号），
   并把已接受的许可证哈希写入 `<SDK>/licenses/android-sdk-license` 等文件。脚手架显式写入
   `buildToolsVersion`；旧工程在构建前会自动补上该行并检查组件，无需重建项目。

### 为什么需要 Termux 引导

普通 Linux（glibc）的 JDK / aapt2 等 ELF 程序无法直接在安卓 bionic 上运行。应用先下载
Termux bootstrap（内含 `sh`、`dpkg`、`tar`），再用 `dpkg` 安装 bionic 版 OpenJDK、
aapt2、d8；Gradle 与 `android.jar` 为可移植产物，运行在任意 JVM 上。所有命令都通过
`usr/bin/sh` 子进程执行，并注入统一的环境变量。

## 用 Android Studio / 命令行构建

```bash
# 需要 JDK 17、Android SDK（platform android-35、build-tools 35.0.0）
echo "sdk.dir=/path/to/Android/Sdk" > local.properties
gradle :app:assembleDebug      # 产物：app/build/outputs/apk/debug/app-debug.apk
```

## 已知限制与说明（请先阅读）

- 上游 Termux 包的 `.deb` 版本号会随仓库轮换。`ToolManifest.kt` 中固定的是编写时的
  版本号；若某个 URL 返回 404，只需在该文件更新为仓库当前版本（或替换为自建镜像），
  下载/解压/安装逻辑无需改动。
- **AGP 8.x 要求运行在 JDK 17 上**。选择 JDK 8 主要用于兼容旧工程；现代 AGP 不支持
  在 JDK 8 下运行，默认推荐 JDK 17。
- Release 构建默认使用 debug 签名示例；正式发布需要配置自己的 keystore。
- 首版未内嵌交互式终端模拟器与工程文件编辑器，聚焦「环境管理 + 脚手架 + 一键构建」；
  终端以实时只读日志呈现，后续可在此架构上接入编辑器与交互式 shell。
- 设备端真实编译受 CPU、内存与各厂商 ROM 对 `exec`/W^X 策略影响，建议在 aarch64、
  Android 8.0（API 26）及以上设备实测。
