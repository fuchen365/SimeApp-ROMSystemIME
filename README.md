# 是语输入法应用（ROM 内置定制版）

> 本仓库是 [Ismantic/SimeApp](https://github.com/Ismantic/SimeApp) 的定制 fork，
> 面向将「是语输入法」内置到 Android ROM 并作为**系统默认输入法**的场景。定制内容见下方「ROM 内置定制说明」。

SimeApp 包含是语输入法的 Android、macOS 和 Fcitx5 前端。C++ 输入引擎、CLI
工具及模型训练流水线位于独立的
[Sime](https://github.com/Ismantic/Sime) 仓库。

## ROM 内置定制说明

本 fork 相对上游的 Android 部分做了以下修改，使其适合预装到 ROM 并自动成为默认输入法：

| 项目 | 上游默认 | 本 fork |
| --- | --- | --- |
| 桌面图标 | 显示（SettingsActivity 带 LAUNCHER） | **隐藏**（移除 MAIN/LAUNCHER） |
| ABI 支持 | `arm64-v8a` + `x86_64` | **仅 `arm64-v8a`**（去掉 x86） |
| 默认输入法候选 | `android:isDefault="false"` | **`true`**（`@bool/ime_is_default`） |
| 开机自动设为默认 | 无 | **新增 `SimeBootReceiver`**（系统应用时于开机广播提升为默认） |

### 为什么内置后不会自动成为默认输入法

上游 `method.xml` 中 `android:isDefault="false"`，系统因此不把它当作默认输入法候选；并且
`Settings.Secure.DEFAULT_INPUT_METHOD` 未被预设，首次开机会保留系统自带输入法。本 fork 通过两处改动解决：

1. 将 `isDefault` 指向值为 `true` 的 bool 资源，使系统将其识别为默认候选；
2. 新增 `SimeBootReceiver`：应用作为**系统应用**（安装于 `/system/priv-app/` 或使用平台签名）运行时，
   在开机完成广播（`BOOT_COMPLETED` / `MY_PACKAGE_REPLACED`）时通过 `WRITE_SECURE_SETTINGS` 把自己写入
   `DEFAULT_INPUT_METHOD` 并加入启用列表；普通安装的用户应用不会触发此逻辑，不影响正常手动设置流程。

   > 提升动作特意放在开机广播而非输入法进程启动时：避免在输入法服务正绑定到输入框时改写系统设置、
   > 触发输入连接重建。开机时提升可完全避开该竞态。（另有一个「选中文字时第一次退格无效」的问题，
   > 与本处无关，详见下方「本 fork 修复的上游问题」。）

### ROM 集成要点

- 将 APK 放入 `/system/priv-app/Sime/`（或对应分区的 priv-app），设置正确权限（目录 `0755`、APK `0644`）；
- 若依赖 `WRITE_SECURE_SETTINGS`，需使用与 ROM 匹配的平台签名，或将应用加入 ROM 的 privileged permissions 白名单；
- 更规范的做法是在 ROM 的 `frameworks/base/core/res/res/values/defaults.xml` 中预设
  `def_default_input_method` 为 `com.shiyu.sime/.SimeService`，本 fork 的自动提升逻辑作为兜底；
- 隐藏图标后，用户仍可通过「系统设置 → 输入法 → 是语 → 设置」进入设置页（`method.xml` 已声明 `settingsActivity`）。

## 构建与签名（本 fork）

- **构建方式**：GitHub Actions 免费构建，workflow 见 `.github/workflows/build-rom-ime.yml`，手动触发即可；无需本地 NDK 环境。
- **签名**：使用 AOSP platform 测试密钥签名，证书 SHA-256 为
  `C8:A2:E9:BC:CF:59:7C:2F:B6:DC:66:BE:E2:93:FC:13:F2:FC:47:EC:77:BC:6B:2B:0D:52:C1:1F:51:19:2A:B8`。
  该签名使 `SimeBootReceiver` 的自动设默认逻辑可用；请与 ROM 的平台签名保持一致。
- **产出**：`SimeApp-ROM-IME-*.apk`，包名 `com.shiyu.sime`，仅含 `arm64-v8a` 原生库，无桌面图标。
- **已知限制**：为兼容子模块中缺失的 CASIA 手写模型资产，构建使用 `-PincludeHandwriting=false`，
  不含手写键盘；拼音 / 九宫格 / 整句排序等核心输入功能不受影响。

## 本 fork 修复的上游问题

### 选中文字时第一次按退格无效

- **现象**：当输入框已有选中内容（出现蓝色选择手柄）时，例如 MT 管理器的「重命名」对话框
  （弹出时文件名自动全选），第一次按退格键删不掉，画面无变化；再点一下文本框把选区清掉后，
  删除才生效。
- **排查结论**：在另一台手机安装**上游原版 0.17.2** 同样复现，换成其它输入法则正常——
  确认是**上游固有缺陷**，非本 fork 定制（隐藏图标 / 去 x86 / platform 签名 / 开机设默认）引入，
  也与开机广播无关。该问题上游已有 [#12](https://github.com/Ismantic/SimeApp/issues/12)
  （无法删除批量选中的文本，只能单字删除）。
- **根因**：`SimeService.onDeleteBefore()` 依赖 `InputConnection.deleteSurroundingText(n, 0)`，
  该 API 按 Android 约定在**有选区时行为未定义**，多数编辑器（尤其自绘对话框）会直接忽略，
  因此按了没反应。标准键盘在这种场景会派发 `KEYCODE_DEL` 让 app 自己删选中内容。
- **修复**：检测非空选区时改派发 `KEYCODE_DEL`，无选区时保留原有的字形簇安全删除逻辑
  （保证 emoji / ZWJ 一次删净）。已向上游提交 issue
  [#13](https://github.com/Ismantic/SimeApp/issues/13)（中英双语，含复现、根因与修复建议）。
- **验证**：本修复版在重命名对话框场景第一次退格即可删除选中文字；platform 签名、无桌面图标、
  仅 arm64 等定制均保持不变。

## 安装

- Android 和 macOS 的正式版本可以直接去 [Release 页面](https://github.com/Ismantic/SimeApp/releases) 下载。
- **本 fork（ROM 内置版）**：本 fork 移除了桌面图标（见上表），因此**普通用户安装后桌面上看不到图标**。
  需要手动启用：进入「系统设置 → 系统 → 输入法 / 语言与输入 → 当前输入法」，启用「是语输入法」
  并切换为默认；设置入口仍可从「输入法 → 是语 → 设置」进入（`method.xml` 已声明 `settingsActivity`）。
  若是预装到 ROM，则由上文 `SimeBootReceiver` 开机自动设为默认，无需手动操作。

## Android 界面

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/01-onboarding.jpg" width="45%" alt="启用是语输入法" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/02-tools.jpg" width="45%" alt="输入工具面板" />
</p>
<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/03-layouts.jpg" width="45%" alt="全键盘与九宫格布局" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/04-t9.jpg" width="45%" alt="九宫格输入" />
</p>

## 0.17.0

- Android 新增手写键盘，使用 Handwritten NCNN 模型在设备本地识别。

## 0.16.0

- 新增本地 GRU 整句排序器，提升全拼和九宫格整句准确率；模型完全离线运行。
- 保留此前的九宫格解码延迟优化，GRU 使用单线程 ncnn CPU 推理。
- Arch Linux 可以直接安装 [AUR](https://aur.archlinux.org/packages/fcitx5-sime) 包。
- 开发或自行编译时，请从源码构建。

### 准确率评测

在固定测试集 Top-1 测试中，加入 GRU 排序器后，Sime 的整句准确率从
**52.34% 提升到 57.41%**，字准确率从 **85.47% 提升到 87.75%**。其中三个
全拼集合共 5,354 条，整句准确率为 **64.74%**，字准确率为 **91.89%**。

对比其它开源输入法，还测试了最新版雾凇拼音配合万象 LTS 语言模型。
两边均使用空用户词库，不加载历史调频，也不在评测过程中提交候选。

| 输入方案 | 整句准确率 | 字准确率 |
|---|---:|---:|
| Sime GRU | **64.74%**（3466/5354） | **91.89%** |
| 万象 LTS | 59.25%（3172/5354） | 89.08% |

声明：这只是特定测试集合和固定配置下的参考结果，不代表所有输入场景中的体验。不同方案
在词库覆盖、用户调频、功能和资源规模上各有侧重。评测环境、逐集合结果、模型校验值
和已知限制见
[完整报告](https://github.com/Ismantic/Sime/blob/main/pipeline/gru/RIME_ICE_EVALUATION.md)。


### Arch Linux

使用 `yay` 安装：

```bash
yay -S fcitx5-sime
```

安装完成后重启 Fcitx5：

```bash
fcitx5 -r
```

打开 `fcitx5-configtool`，搜索并添加“Sime”，随后即可切换使用。后续版本会随
常规的 `yay -Syu` 一起更新。

## 目录

- `Android/`：Android IME、JNI 适配层及 JUnit 测试。
- `macOS/`：InputMethodKit 前端、Swift UI 和安装包脚本。
- `Linux/fcitx5/`：Fcitx5 插件。
- `Linux/package/`：Arch Linux 打包文件。
- `cmake/`：定位并引入 Sime 引擎的共享 CMake 模块。

## 源码

克隆时请一并取得源码依赖：

```bash
git clone --recurse-submodules https://github.com/Ismantic/SimeApp.git
cd SimeApp
```

已克隆的工作区可用 `git submodule update --init --recursive` 补齐
`require/Sime`、`require/ncnn` 与 `require/Handwritten`。构建默认使用这些子模块；
也可以用 `SIME_ENGINE_ROOT` 或 CMake 的
`-DSIME_ENGINE_ROOT=/path/to/Sime` 指向本地 Sime 源码。

## 构建

如果你想自己编译或修改代码，可以从源码构建。

Android：

```bash
cd Android
./gradlew testDebugUnitTest
./gradlew assembleDebug -PincludeHandwriting=false
```

上面的独立构建不含手写模型。启用手写时，还需要准备含模型资产的
[Handwritten](https://github.com/Ismantic/Handwritten) 工作树，并通过
`HANDWRITTEN_ROOT=/path/to/Handwritten` 或 `-PhandwrittenRoot=/path/to/Handwritten`
指定它。

用于 F-Droid 的 Release 构建为：

```bash
./gradlew --no-daemon clean :app:assembleRelease -PincludeHandwriting=false
```

Fcitx5：

```bash
cmake -S Linux/fcitx5 -B build/fcitx5 \
  -DCMAKE_BUILD_TYPE=Release
cmake --build build/fcitx5
```

macOS：

```bash
cmake -S macOS -B build/macos -G Xcode
cmake --build build/macos --config Release
```

Android、macOS 与 Fcitx5 均从 Sime 子模块的 `save/` 读取版本化运行时模型；无需
手动复制模型。原始训练语料和中间产物不在应用仓库中。

## 隐私

所有输入和用户数据仅在本机处理。完整说明见 [PRIVACY.md](PRIVACY.md)。

## License

[Apache-2.0](LICENSE)
