<div align="center">

<img src="./docs/assets/banner.jpg" alt="芝麻 Sesame：自动登录 LAB-Guest" width="100%">

<p><strong>自动登录 LAB-Guest 的 Android App</strong><br>
连接 Wi-Fi 后，自动填写手机号和验证码</p>

<p>
  <a href="https://github.com/imAlpaCat/sesame/releases/latest"><strong>下载 APK</strong></a> ·
  <a href="#使用方法">使用方法</a> ·
  <a href="#小米手机设置">小米手机设置</a> ·
  <a href="./README.en.md">English</a>
</p>

<p>
  <a href="https://github.com/imAlpaCat/sesame/releases/latest"><img src="https://img.shields.io/github/v/release/imAlpaCat/sesame?label=Release&amp;style=flat-square&amp;color=1D1B1A" alt="Release"></a>
  <a href="https://github.com/imAlpaCat/sesame/actions/workflows/ci.yml"><img src="https://img.shields.io/github/actions/workflow/status/imAlpaCat/sesame/ci.yml?branch=main&amp;label=CI&amp;style=flat-square&amp;logo=githubactions&amp;logoColor=white" alt="CI"></a>
  <img src="https://img.shields.io/badge/Android-12%2B-338548?style=flat-square&amp;logo=android&amp;logoColor=white" alt="Android 12+">
  <a href="./LICENSE"><img src="https://img.shields.io/github/license/imAlpaCat/sesame?label=License&amp;style=flat-square" alt="License"></a>
</p>

</div>

<p align="center">
  <img src="./docs/assets/screenshots/zh-online.png" width="23%" alt="首页：可以上网">
  <img src="./docs/assets/screenshots/zh-code.png" width="23%" alt="首页：等待验证码">
  <img src="./docs/assets/screenshots/zh-settings.png" width="23%" alt="设置">
  <img src="./docs/assets/screenshots/zh-online-dark.png" width="23%" alt="首页：深色">
</p>

<p align="center"><sub>App 实际界面，内容为示例数据</sub></p>

> [!NOTE]
> 正式版尚未发布，暂无 APK 下载，可[自行构建](#构建)。App 打开时的登录已在真实的 LAB-Guest 上验证通过，锁屏时的自动登录还在真机验证中。

## 功能

LAB-Guest 断开一段时间后，再次连接时可能需要重新登录：填写手机号、获取短信验证码、提交。芝麻自动完成这些步骤。

- **自动登录**：需要登录时，自动填写手机号、获取并填写验证码、提交，最后确认可以上网。
- **自动判断**：已经可以上网时，不重复登录，也不发送短信。
- **两种验证码填写方式**：自动填写，或手动确认。也可以手动输入。
- **登录记录**：查看最近七天的登录情况和每次用时。
- **失败提示**：说明失败原因和解决方法。
- **快捷开关和通知**：在控制中心登录，登录成功或失败时通知。
- **界面**：中文和英文，浅色和深色。

芝麻只用于 LAB-Guest，不支持其他公共 Wi-Fi。

## 使用方法

需要 Android 12 或更高版本，以及中国大陆手机号。

1. 安装 APK，打开芝麻，输入本人手机号。
2. 选择验证码填写方式：

   | 方式 | 说明 | 短信权限 |
   | --- | --- | --- |
   | 自动填写 | 收到短信后自动填写，无需操作 | 需要，仅在等待验证码时使用 |
   | 手动确认 | 收到短信后，在系统弹窗中点按“允许” | 不需要 |

3. 连接 LAB-Guest。首次登录时，芝麻会显示登录页的网址，核对后点按“是”。之后不再询问。

更新时直接覆盖安装，手机号和设置会保留。

## 小米手机设置

HyperOS 默认限制 App 在后台启动。不修改设置时，只能在打开芝麻后登录。进入芝麻的“设置 → 后台运行”，完成以下设置：

1. **自启动**：开启
2. **省电策略**：选择“无限制”
3. **通知类短信**：允许。仅“自动填写”需要，避免验证码短信被系统拦截

## 兼容性

| 设备 | 状态 |
| --- | --- |
| Xiaomi 22127RK46C，Android 16，HyperOS 3 | App 打开时登录已验证；锁屏自动登录未验证 |
| Android 16 模拟器 | 界面测试和后台唤醒测试通过 |
| 其他手机，Android 12 及以上 | 未验证 |

逐项结果见[测试报告](./docs/testing/README.md)。

## 工作原理

```mermaid
flowchart LR
  A[连接 Wi-Fi] --> B{可以上网？}
  B -- 是 --> Z[结束]
  B -- 否 --> D{LAB-Guest<br/>登录页？}
  D -- 否 --> Y[不处理]
  D -- 是 --> E[填写手机号<br/>获取验证码]
  E --> F[填写验证码<br/>提交]
  F --> G{可以上网？}
  G -- 是 --> H[登录成功]
  G -- 否 --> I[提示原因]
```

- **检查时机**：连接 Wi-Fi 时、打开 App 时，以及每 2 小时一次。芝麻不常驻后台，由系统唤醒。
- **判断是否需要登录**：通过当前 Wi-Fi 访问检测网址。能访问表示可以上网，跳转到登录页表示需要登录。结果不受移动数据影响。
- **识别 LAB-Guest**：根据登录页地址（`/inac/guest-wifi-login.html`）和你确认过的网站证书识别，不读取 Wi-Fi 名称，因此不需要定位权限。
- **证书提示**：登录页使用 IP 地址，而证书属于域名，所以浏览器会显示警告，需要点 Continue。芝麻直接核对证书中的域名，与首次确认的一致才会发送手机号。

详见[架构文档](./docs/architecture/README.md)。

## 隐私

- 没有服务器、账号、广告和统计。
- 手机号加密保存在本机，只发送到你确认过的登录页。
- 验证码使用后即丢弃，不保存。

详见[隐私说明](./PRIVACY.md)。

## 常见问题

<details><summary><strong>多久需要重新登录一次？</strong></summary>

由 LAB-Guest 决定，没有固定时间。芝麻不按时间推算，每次都实际检查能否上网。
</details>

<details><summary><strong>为什么提示“稍后再试”？</strong></summary>

为避免重复发送短信，自动登录至少间隔 15 分钟才会再次获取验证码，每天最多 10 次。如果上次收到短信后仍未登录成功，6 小时内不再自动获取。点按“立即登录”或“重试”时，间隔为 1 分钟。
</details>

<details><summary><strong>收到短信，但没有自动填写？</strong></summary>

小米手机需要允许“通知类短信”，见[小米手机设置](#小米手机设置)。也可以在首页手动输入。
</details>

<details><summary><strong>强行停止后不再自动登录？</strong></summary>

Android 不会唤醒被强行停止的 App。重新打开一次芝麻即可恢复。
</details>

## 已知限制

- 仅支持中国大陆手机号。
- 开启 VPN 时可能无法登录，需要先关闭。
- “手动确认”依赖 Google Play 服务。手机上没有时，使用“自动填写”或手动输入。
- 登录页要求填写邀请人时，无法自动登录。

## 构建

需要 JDK 21 和 Android SDK 37.2。

```sh
git clone https://github.com/imAlpaCat/sesame.git
cd sesame
./gradlew :core:test :app:assembleDebug
```

生成的 APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。

使用 Kotlin、Jetpack Compose、Material 3、Coroutines、DataStore、WorkManager 和 OkHttp。签名和发布流程见[维护文档](./docs/maintenance.md)。

## 路线图

- 完成锁屏自动登录的真机验证，发布正式版
- 桌面小组件

[参与贡献](./CONTRIBUTING.md) · [更新日志](./CHANGELOG.md) · [设计](./docs/design/README.md) · [安全](./SECURITY.md) · [MIT 许可](./LICENSE)
