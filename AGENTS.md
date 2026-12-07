# FFBE 工作区

这是个人、非营利的 FFBE 收藏与体验项目。开发在 Windows 和 macOS 上交替进行，GitHub 用于同步两台设备上的工作。

## 仓库

| 相对目录 | 用途 | GitHub 推送目标（`origin`） |
| --- | --- | --- |
| `ffbe-offline/` | Exvius Offline 游戏基底 | `iitzFranda/ffbe-offline` |
| `FFBE_localization/` | 本地化资源处理与构建 | `iitzFranda/FFBE_localization` |
| `ffbe-save-editor/` | 离线存档编辑器 | `iitzFranda/ffbe-save-editor` |

三个目录是独立的 Git 仓库。在对应仓库内执行 Git 操作。上游项目用来同步来源代码，项目改动推送到上表的个人仓库。

## Windows 和 macOS 之间交接

- 开工前检查涉及仓库的当前分支、工作区和 GitHub 上的进度。工作区干净且分支仅落后时，用 `git pull --ff-only` 对齐。遇到已有改动或分支分叉，先检查差异并保留两端的工作。
- 每项改动完成并验证后，在所有涉及的仓库中分别提交，并在本次任务内推送到各自 `origin` 的对应分支。提交只暂存本次任务的文件，提交信息写明改了什么。多人或跨设备产生的分叉保留双方提交，避免强制推送。
- 推送后确认远端分支包含本次提交。涉及多个仓库时，交接时列出各仓库的分支和提交。若推送失败，说明已保存的本地提交和具体原因。
- 路径以仓库根目录为基准。添加开发命令时，注明适用的系统或 shell。国服 APK 原件、提取的原始游戏素材、构建成品、个人存档和凭据留在本地。

## 同步本文件

工作区外层目录没有 Git 仓库。此文件的 GitHub 副本位于 `ffbe-save-editor/AGENTS.md`。修改规则时同步两份，并在 `ffbe-save-editor` 提交和推送。在另一台设备拉取后，把这个文件复制到三个仓库的共同父目录作为工作区的 `AGENTS.md`。
