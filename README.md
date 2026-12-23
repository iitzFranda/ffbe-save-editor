# FFBE 存档编辑器

**[下载存档编辑器 v0.3.0（Android APK，约 19.6 MiB）](https://github.com/iitzFranda/ffbe-save-editor/releases/download/v0.3.0/lapis-editor-v0.3.0.apk)** · [更新说明与 SHA-256 校验值](https://github.com/iitzFranda/ffbe-save-editor/releases/tag/v0.3.0)

**[下载配套游戏简中独立版 9147（约 156 MiB）](https://github.com/iitzFranda/ffbe-offline/releases/download/v0.2.11-zh-cn.3/exvius-offline-v0.2.11-zh-cn.3.apk)** · [游戏版本说明](https://github.com/iitzFranda/ffbe-offline/releases/tag/v0.2.11-zh-cn.3)

支持 Android 11 及以上。可直接修改当前游戏存档，也可编辑游戏导出的 `exvius-save-1` 存档 ZIP。物品、装备和经验数据基于 r54，无需联网或 Root。

## 直连游戏

直连需要修改器 **0.3.0** 和简中独立版游戏 **9147** 或兼容的后续版本，安装在同一台设备的同一 Android 用户下。两个应用分别沿用各自原有签名，可从修改器 0.2.0 和游戏 9146 直接覆盖升级。请勿卸载或清除数据。已能正常进入游戏的 r54 玩家无需重新导入资源。

1. 结束战斗、抽卡或存档管理，回到游戏主页，等保存完成。直接切到修改器，点「连接游戏」。
2. 核对存档槽、角色名和余额。点条目调整数量或等级，再点「加入修改」。可连续编辑多项。
3. 点右上角「写入」核对清单，点「写入游戏」。此时游戏会退出后台的旧会话，修改器留在前台。点「返回游戏」重新载入即可，无需手动导出或导入。
4. 进度未变化时，可在「账户信息」点「撤回上次写入」。每个存档槽只保留最近一次写入前的备份。如果进度或存档槽变化，请重新读取再修改。

不要在未结算的战斗、进行中的剧情、分屏或导入过程中写入。切回游戏会重新载入已保存的进度。编辑器只接收当前槽的角色显示信息、余额、背包、兵员及占用数据。只把改动的数值提交给游戏，不传输登录信息或密钥，不需要 Root、ADB 或网络。每次最多写入 1,024 项。

## 存档文件模式（兼容 0.2.0）

1. 在游戏菜单进入「管理存档」（Manage saves），点「导出存档」（Export save）。常见目录为 `Download/Exvius Saves/`。保留原 ZIP。
2. 在修改器点左上角「打开存档」，选择刚导出的 ZIP。不要选游戏资源包。尚未打开文件时可以浏览图鉴。
3. 在底部切换页签。用中文、英文或编号搜索，点条目输入目标值。点「原值」再应用可撤销单项。粉色表示相对原存档有改动。
4. 点右上角「另存」核对清单。点条目可再次编辑，点右侧箭头可撤销该项。确认后选择新文件位置，默认名为 `原文件名_edited.zip`。
5. 回到游戏，选「导入存档」（Import save）。首次使用建议导入空槽（New profile），确认进度后再决定是否保留旧槽。

「应用修改」只更新本次编辑，不会直接改变运行中的游戏。另存副本后仍以原 ZIP 为基准；要在副本上继续操作，可从左上角打开副本。

## 编辑范围

| 页签 | 支持的操作 |
| --- | --- |
| 账户信息 | 编辑免费宝石、金币，付费宝石只读。 |
| 物品修改 | 按类型和编号修改普通道具、素材、重要物品、召唤券和能力道具。未持有时可从「全部」找到，设为正数即可添加。 |
| 装备 | 修改装备总量，包括已穿戴的份数。正常与转换形态按同一兵员的较大占用量计算，不同兵员的占用量相加。 |
| 兵员 | 逐个修改已拥有兵员的等级。根据对应经验表同步累计经验，本级经验归零。保留同名的其他兵员、装备、觉醒和极限技等级。 |

编辑器会保护已携带道具和已装备能力的最低数量。等级上限取自该形态主表，超出其范围的已有兵员仅显示。未收录的物品数据会随原档保留。未提供新增兵员、改 EX 觉醒、剧情开关或幻兵卡实例的功能。编辑上限按 r54 数据设置，不代表游戏会允许所有道具组合。

## 本地构建

在本仓库根目录执行。使用 Python 3.10 以上版本、JDK 21 以上版本、Android SDK（任一 API 33–36，Build Tools 36.0.0 或 35.0.0）。设置 `JAVA_HOME`、`ANDROID_HOME` 或使用系统默认路径。

首次生成目录时，准备同级的 `FFBE_localization/scripts` 及其 Python 依赖、Pillow（含 WebP）、r54 完整资源包和该轮汉化结果。相对路径以三个仓库的共同父目录为准。

- `local-assets/offline/r54/phone/Exvius-r54-full.zip`
- `local-assets/offline/r54/development/zh-units/out/mst-text.json`
- `local-assets/offline/r54/development/zh-units/verified-inputs/mst_text.bin`

可用 `prepare_catalog.py --bundle ... --data ... --scripts ...` 指定其他位置。`--data` 对应 `zh-units`。工具仅打包目录、经验表及小图标，无法匹配的图片显示分类标记。若另一台开发机已有本机生成的 `build/r54-catalog.zip`，直接复制到相同位置即可跳过生成步骤，不用转移整个资源包。

在 Windows PowerShell 中执行

```powershell
python prepare_catalog.py
python build.py
```

在 macOS 终端中执行

```sh
python3 prepare_catalog.py
python3 build.py
```

输出为 `build/lapis-editor-v0.3.0.apk`。默认调试签名仅可测试文件模式。直连时，游戏与编辑器各自校验对方的包名和签名证书。要覆盖已有安装，必须使用与旧修改器相同的签名。可通过本机进程环境提供 `LAPIS_EDITOR_KEYSTORE`、`LAPIS_EDITOR_PASSWORD`，多别名密钥库还需要 `LAPIS_EDITOR_ALIAS`。使用修改器独立密钥，勿混用游戏密钥。密钥、游戏素材、生成目录、APK 和存档都不纳入 Git。

## 测试

生成目录后，在 Windows PowerShell 执行 `python tests/roundtrip.py` 或在 macOS 执行 `python3 tests/roundtrip.py`。JDK 的 `java` 与 `javac` 需在 PATH 中。设置 `ANDROID_JSON_JAR` 指向 Android 兼容的 org.json 实现，缺省使用本机旧版测试环境 `build/release-010/android-json.jar`。

测试在 `build/check-020/` 自行生成合成 ZIP，覆盖空背包添加、数量上下限、转换形态占用、同名兵员、经验同步、撤销、重新打开、损坏文件及清单校验。合成文件仅供测试编辑器，请勿当作可玩存档。
