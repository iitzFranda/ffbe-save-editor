# Lapis 存档编辑器

给 FFBE Offline 的独立 Android 存档工具。第一版支持 0.1.93 导出的
`exvius-save-1` ZIP，只编辑免费 Lapis。通过 Android 系统文件选择器读取
和另存 ZIP，离线运行。

## 使用

1. 在游戏首页右上角打开菜单，进入 **Manage saves → Export save**，
   选择要导出的存档。默认保存到 `Download/Exvius Saves/`。
2. 打开 **Lapis 存档编辑器**，选择导出的 ZIP，填写新的免费 Lapis，另存
   为 `*_lapis.zip`。游戏顶部显示免费和付费 Lapis 的合计。
3. 回到 **Manage saves → Import save**，选择新 ZIP。首次验证时选择
   **New profile** 导入到空槽；游戏会重启并进入新槽。

## 在 Mac 或 Windows 构建

安装 Python 3.10+、JDK 21 以及 Android SDK 的 Platform-Tools、
`platforms;android-36` 和 `build-tools;35.0.0`。Mac 默认在
`~/Library/Android/sdk` 下查找 SDK，Windows 默认使用
`%LOCALAPPDATA%\Android\Sdk` 的标准位置。其他安装路径可用
`ANDROID_HOME` 指定。JDK 可由 `JAVA_HOME` 或 `PATH` 提供。

Mac 运行 `python3 build.py`，Windows 运行 `py -3 build.py`。构建脚本
会验证 APK 签名。实机安装用 `adb install -r build/lapis-editor-debug.apk`。
两台电脑需要用同一调试签名密钥才能交替覆盖安装在同一台手机上，签名密钥
留在各自本机。也可以用一台电脑统一出装机包。

## 配套仓库

主目录可用 Mac 的 `~/Developer/ffbe` 与 Windows 的
`$HOME\Developer\ffbe`。工作目录下各仓库平级，彼此独立。

| 目录 | 仓库 | 用途 |
| --- | --- | --- |
| `ffbe-save-editor` | iitzFranda/ffbe-save-editor | 私有开发和 GitHub 同步 |
| `ffbe-offline` | iitzFranda/ffbe-offline | 游戏版本资料，0.1.93 测试基线 |
| `FFBE_localization` | S0524/FFBE_localization | 公开的本地化工具与存档格式参考 |

实机样本、截图和临时验证文件放在 `local/`，APK 放在 `build/`。克隆
修改器仓库即可构建，其他两个仓库只供参考。
