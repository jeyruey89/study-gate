# 在电视上安装 · Install on your TV (no computer needed)

适用于 Android TV / Google TV（Android 8.0 以上）。只在 Sony XR-75X90L（Google TV 12）上测试过。
For Android TV / Google TV (Android 8.0+). Tested only on a Sony XR-75X90L (Google TV 12).

## 中文

### 1. 下载 APK
到本项目的 **Releases** 页面，下载 `studygate-<版本>.apk`（旁边的 `.sha256` 文件是校验码，可选）。

### 2. 把 APK 放到电视上（任选一种）
- **Downloader 应用（推荐）**：在电视的应用商店安装免费的 *Downloader*，打开后输入 Release 页面里 APK 的下载链接，下载并安装。
- **U 盘**：把 APK 拷到 U 盘，插到电视，用电视上的文件管理器（如 *File Commander*）打开 APK 安装。

### 3. 允许安装未知来源
第一次安装时电视会提示「出于安全考虑，不允许安装未知来源的应用」，点 **设置**，给 Downloader（或文件管理器）打开 **允许安装未知应用**，再回来安装。这是正常的：这个 App 不在应用商店里。装好后可以把这个开关关掉。

### 4. 首次设置（约 2 分钟）
1. 安装完成后点 **打开**（或在电视主屏幕找到 **Study Gate 学习锁** 图标）。
2. **设一个家长密码**（4–8 位数字）。密码只存在电视上。
3. 设置页面最上面有「首次设置」两步：
   - 点 **1. 允许显示在其他应用上层** → 在系统页面找到 Study Gate，打开开关 → 按「返回」。
   - 点 **2. 允许使用情况访问** → 找到 Study Gate，打开开关 → 按「返回」。
4. 两项都变成 ✅ 后，「首次设置」会消失。可以点 **▶ 测试**，再打开 YouTube，看到题目就成功了。
5. 设好密码后，主屏幕上的图标会自动消失（孩子找不到）。以后进设置：电视 **设置 > 应用 > Study Gate > 打开**，或在答题画面**按住「返回」3 秒**。

> 如果点按钮没有反应：说明这台电视没有这个系统页面。请手动去 **设置 > 应用 > 特殊应用权限**，分别打开「显示在其他应用上层」和「使用情况访问」里的 Study Gate。

### 更新和卸载
- 更新：下载新版 APK 直接安装，设置和密码会保留。
- 卸载：设置 > 应用 > Study Gate > 卸载（设置和密码会一起删除）。
- 忘记密码：卸载后重装；或在电脑上用 `scripts\install.ps1 -ResetPin`（见 [install-adb.md](install-adb.md)）。

## English

1. **Download** `studygate-<version>.apk` from the project's **Releases** page (the `.sha256` file is an optional checksum).
2. **Get it onto the TV**: install the free *Downloader* app from the TV's app store and type the APK's download link, or copy the APK to a USB stick and open it with a TV file manager.
3. **Allow unknown sources** when the TV asks (for Downloader or your file manager). This is normal: the app is not in the Play Store. You can switch it off again afterwards.
4. **First-time setup** (about 2 minutes): open the app (or the *Study Gate* tile on the Home screen), set a parent PIN (4–8 digits), then press the two buttons at the top of the settings page and switch Study Gate on for *Display over other apps* and *Usage access*. When both show ✅ the setup box disappears. Press **▶ Test**, open YouTube, and the quiz should appear.
5. Once the PIN is set, the Home-screen tile disappears so children cannot find it. Open the settings later via **TV Settings > Apps > Study Gate > Open**, or hold **Back** for 3 seconds on the quiz screen.

If a button does nothing, your TV has no such system page: go to **Settings > Apps > Special app access** and enable Study Gate under *Display over other apps* and *Usage access* by hand.

Update by installing a newer APK over the old one (settings and PIN are kept). Forgot the PIN: uninstall and reinstall, or use `scripts\install.ps1 -ResetPin` from a computer.
