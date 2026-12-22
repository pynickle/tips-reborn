# Tips Reborn 手动 QA 快速测试指南（约 3 分钟）

本目录提供一套可复用的手动 QA 测试套件，适用于 `1.21.1` 及后续所有迁移版本（`26.1.2`、`26.2`、`26.4`）：

- `sample-config-fast-test.json`：开启全部 6 类界面、开启提示浏览器悬停按钮、缩短轮播区间（3s–10s），预配 30s 定时聊天模板（默认关闭 `periodicTipsEnabled`，测试定时推送时再一键开启）。
- `sample-categories.json`：示例自定义分类配置（`qa_demo:qa_showcase`，显示名 `QA Showcase`，天蓝色 `#38BDF8`）。
- `sample-local-tips/`：本地提示目录样本（包含 `local:quick_link_test` 链接/按键提示，以及使用自定义分类 `qa_demo:qa_showcase` 的条件与时长对比 Bundle）。
- `sample-resourcepack/`：可直接放入 `resourcepacks/` 的示例资源包（`pack_format: 34`，`supported_formats: 34..99`，附中英双语翻译与金色标题）。

---

## 一、一条命令启动 QA 测试环境（推荐）

仓库内置了跨分支（`1.21.1` 及 `26.x`）一键启动脚本 `scripts/qa-run.ps1`，会自动同步本地提示与示例资源包、按 `gradle.properties` 中的 `minecraft_version` 自动切换 `JAVA_HOME`（Java 21 / Java 25），并启动对应加载器的开发客户端：

```powershell
# 启动 Fabric 开发客户端（默认可省略 fabric）
.\scripts\qa-run.ps1 fabric

# 启动 NeoForge 开发客户端
.\scripts\qa-run.ps1 neoforge
```

常用可选参数：

```powershell
# 覆盖重置 config.json（默认会保留你在游戏里修改过的配置）
.\scripts\qa-run.ps1 fabric -ResetConfig

# 仅同步 QA 套件到 fabric\run，不启动游戏
.\scripts\qa-run.ps1 fabric -NoLaunch

# 直接部署 QA 套件到第三方启动器实例（.minecraft），部署完即退出
.\scripts\qa-run.ps1 -TargetDir "C:\path\to\.minecraft"
```

> 启动游戏后，进入 **选项 -> 资源包**，启用 `tips_reborn_qa_demo`（Tips Reborn QA Demo Resource Pack），确认加载无版本不兼容红字警告。

<details>
<summary>手动复制命令（不使用脚本时的备选方案）</summary>

### 安装到 Gradle 开发客户端（`fabric/run` 或 `neoforge/run`）

在仓库根目录执行（以 `fabric/run` 为例；测试 NeoForge 时把 `$gameDir` 改为 `neoforge\run`）：

```powershell
$gameDir = "fabric\run"
New-Item -ItemType Directory -Force "$gameDir\config\tips_reborn\tips", "$gameDir\resourcepacks\tips_reborn_qa_demo" | Out-Null
Copy-Item "docs\testing\sample-config-fast-test.json" "$gameDir\config\tips_reborn\config.json" -Force
Copy-Item "docs\testing\sample-local-tips\*" "$gameDir\config\tips_reborn\tips\" -Recurse -Force
Copy-Item "docs\testing\sample-resourcepack\*" "$gameDir\resourcepacks\tips_reborn_qa_demo\" -Recurse -Force
```

启动开发客户端：

```powershell
# mc-1.21.1（Java 21）
$env:JAVA_HOME = "C:\Users\23304\.jdks\jdk-21.0.12.101-hotspot"
.\gradlew :fabric:runClient
# 或：.\gradlew :neoforge:runClient

# 后续 26.1.2 / 26.2 / 26.4 分支（Java 25）
# $env:JAVA_HOME = "D:\Program Files\Eclipse Adoptium\graalvm-jdk-25.0.3+9.1"
# .\gradlew :fabric:runClient
```

</details>

---

## 二、3 分钟核心验收清单

### 1. 内置提示、多语言与 6 类界面覆盖
- [ ] **标题界面（Title）**：左下角立即出现带半透明卡片、淡入淡出与底部细进度条的提示；将语言切换为 **简体中文 / English**，内置提示与示例资源包提示 `tips_reborn_demo:*`（金色标题 + 探索分类）均即时切换语言且无裸露翻译键。
- [ ] **加载界面（Loading）**：创建/进入单人世界时，世界加载界面正常显示提示。
- [ ] **暂停界面（Pause）**：按 `Esc` 暂停，提示正常显示且不会遮挡暂停按钮；`qa_demo:pause_and_sleep_only` 仅允许在暂停/睡眠界面出现。
- [ ] **容器界面（Container）**：按 `E` 打开物品栏或箱子，提示正常显示；切换出容器再打开时不会立刻重复同一条提示。
- [ ] **睡眠界面（Sleeping）**：夜晚躺床（`/time set night`），睡眠界面正常显示提示。
- [ ] **死亡界面（Death）**：触发死亡（`/kill`），死亡界面显示提示，且 `qa_demo:no_death_default` 不会出现在死亡界面（也不会泄漏到未启用的非默认界面）。

### 2. 悬停控制栏、悬停暂停与点击穿透
- [ ] 将鼠标移到提示卡片区域内：
  - 底部进度条立即停止推进（悬停自动暂停）。
  - 卡片右上/顶部平滑渐显 4 个控制按钮：`<`（上一条）、`⏸/▶`（暂停/继续）、`>`（下一条）、`📖`（打开提示浏览器）。
- [ ] 分别点击 `>`、`<`、`⏸/▶`，确认历史回退、切换与手动暂停生效；移开鼠标后，若未手动暂停则继续计时。
- [ ] 在提示卡片空白区域（非按钮、非可点击链接）或卡片外点击，确认点击可正常穿透到底层界面，不阻塞原版按钮。

### 3. 可点击 `click_event` URL 与动态/固定时长对比
- [ ] 用 `>` 切到 `local:quick_link_test`（高权重 `weight: 5`，很快会出现），确认 `key.inventory` 动态渲染为当前按键名（如 `E`）。
- [ ] 点击下划线青色链接 **Tips Reborn on GitHub**：弹出 Minecraft 原版外部链接确认弹窗，目标地址为 `https://github.com/pynickle/tips-reborn`。
- [ ] 对比 `qa_demo:cjk_long_tip`（动态计算，fast-test 下约 `10.0s`）与 `qa_demo:short_fixed_override`（显式 `cycle_time: 3500`，`3.5s`），确认进度条推进速度与提示浏览器中的显示时长一致。

### 4. 提示浏览器（Tip Browser）
- [ ] 点击悬停栏 `📖`（或绑定快捷键 `打开提示浏览器`）进入浏览器。
- [ ] **搜索与筛选**：输入关键字（如 `qa_demo`、`GitHub`、`红石`），并切换「来源」按钮（`全部来源` → `内置` → `本地` → `本地 / qa_demo` → `资源包 / tips_reborn_demo`）与「分类」按钮（包含自定义分类 `QA Showcase`），确认列表与计数实时更新且无裸露 `tips_reborn` 或翻译键。
- [ ] **实时预览、状态图标与多色元信息**：
  - 列表项与右侧标题栏均显示简洁 9×9 状态图标（绿勾 = 当前满足条件、黄叹号 = 未满足条件、红叉 = 已屏蔽），鼠标悬停图标弹出对应文字提示。
  - 右侧元信息分色清晰：`来源`（内置金色 / 本地天蓝 + 浅青子目录 / 资源包紫罗兰）、`分类`（5×5 色块 + 分类强调色）、`时长`（动态薄荷绿 / 固定 `cycle_time` 琥珀色）、`ID`（柔和灰）。
  - 选中 `qa_demo:mod_loaded_pass` -> 绿勾（当前满足条件）；选中 `qa_demo:mod_loaded_fail` -> 黄叹号（未满足条件）且不会出现在轮播中。
  - 在创造模式主世界平原/森林中检查 `qa_demo:creative_in_world`、`qa_demo:overworld_forest_or_plains` 为满足，而 `qa_demo:nether_only` 为未满足；执行 `/execute in minecraft:the_nether run tp ~ ~ ~` 后再打开浏览器，`qa_demo:nether_only` 变为满足。
- [ ] **三键屏蔽**：点击「屏蔽提示」/「屏蔽分类」/「屏蔽来源」，确认状态图标立即切换为红叉并持久化写入 `config/tips_reborn/config.json`；再取消屏蔽恢复。
- [ ] **重新加载**：点击「重新加载」按钮，确认列表与自定义分类同步刷新且无异常。

### 5. 可选 YACL 配置界面与无 YACL 降级界面
- [ ] **已安装 YACL**：从 Mod Menu（Fabric）或 Mods -> Config（NeoForge）打开 `Tips Reborn 设置`：
  - 点击「打开提示浏览器」，在浏览器中屏蔽某条测试提示后返回 YACL 并关闭/保存，**确认刚保存的屏蔽项不会被 YACL 的旧快照覆盖**。
  - 在「定时提示」分类中可切换 `推送方式`（`聊天消息` ↔ `弹窗通知`）。
- [ ] **移除 YACL（降级验收）**：在启动器实例中临时移除 YACL jar（或在开发环境中检查），再次点击 Mod 配置按钮，确认弹出友好的「未安装 YetAnotherConfigLib」降级界面，并提供直接跳转「打开提示浏览器」与「下载 YACL」按钮，不崩溃。

### 6. 本地提示热重载（`F3 + T`）
- [ ] 保持游戏运行，编辑 `$gameDir\config\tips_reborn\tips\quick_link_test.json`，修改标题或正文文本并保存。
- [ ] 回到游戏按 `F3 + T` 触发资源重载（或点击提示浏览器中的「重新加载」）。
- [ ] 确认新文案立刻生效，且日志无报错。

### 7. 游戏内定时提示（`CHAT` & `TOAST`）
- [ ] 打开 YACL「定时提示」分类，开启 `启用游戏内定时提示`（fast-test 已预配 `periodicIntervalSeconds: 30`、`periodicChatFormat: "&6&l[%title%]&r %text%"`、`periodicToastUseTipTitle: true`），在单人世界保持**未暂停**状态等待 30 秒：
  - **`CHAT` 模式**：聊天栏按模板输出（默认 `[<标题>] <正文>`），确认颜色/粗体正确且 `&r` 后正文不漏色；若抽到带 `click_event` 的提示，点击聊天中的链接同样可用。
- [ ] 在 YACL 中将 `推送方式` 切换为 `弹窗通知`（`TOAST`），再等 30 秒：
  - **`TOAST` 模式**：屏幕右上角弹出原版系统弹窗（开启「弹窗使用提示标题」时使用提示自身标题，关闭时使用通用 `Tips Reborn` 标题）。

---

## 三、测试后清理（可选）

仅清理测试套件文件（以 `fabric\run` 为例）：

```powershell
$gameDir = "fabric\run"
Remove-Item "$gameDir\config\tips_reborn\tips\quick_link_test.json" -ErrorAction SilentlyContinue
Remove-Item "$gameDir\config\tips_reborn\tips\qa_demo" -Recurse -ErrorAction SilentlyContinue
Remove-Item "$gameDir\resourcepacks\tips_reborn_qa_demo" -Recurse -ErrorAction SilentlyContinue
```
