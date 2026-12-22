<div align="center">

<img src="./docs/assets/banner.jpg" alt="芝麻 Sesame：访客 Wi-Fi，自动登录" width="100%">

<p><strong>连上访客 Wi-Fi，剩下的交给芝麻。</strong><br>
自动填手机号、收验证码、登录，并确认真的能上网。</p>

<p>
  <a href="https://github.com/imAlpaCat/tidepass/releases/latest"><strong>下载 APK</strong></a> ·
  <a href="#快速开始">快速开始</a> ·
  <a href="#小米--hyperos-设置">小米设置</a> ·
  <a href="./README.en.md">English</a>
</p>

<p>
  <a href="https://github.com/imAlpaCat/tidepass/releases/latest"><img src="https://img.shields.io/github/v/release/imAlpaCat/tidepass?label=Release&amp;style=flat-square&amp;color=1D1B1A" alt="Release"></a>
  <a href="https://github.com/imAlpaCat/tidepass/actions/workflows/ci.yml"><img src="https://img.shields.io/github/actions/workflow/status/imAlpaCat/tidepass/ci.yml?branch=main&amp;label=CI&amp;style=flat-square&amp;logo=githubactions&amp;logoColor=white" alt="CI"></a>
  <img src="https://img.shields.io/badge/Android-12%2B-338548?style=flat-square&amp;logo=android&amp;logoColor=white" alt="Android 12+">
  <a href="./LICENSE"><img src="https://img.shields.io/github/license/imAlpaCat/tidepass?label=License&amp;style=flat-square" alt="License"></a>
</p>

</div>

<p align="center">
  <img src="./docs/assets/screenshots/zh-online.png" width="23%" alt="首页：可以上网，门开着">
  <img src="./docs/assets/screenshots/zh-code.png" width="23%" alt="等验证码，门开了一条缝">
  <img src="./docs/assets/screenshots/zh-settings.png" width="23%" alt="设置">
  <img src="./docs/assets/screenshots/zh-online-dark.png" width="23%" alt="夜里的首页">
</p>

<p align="center"><sub>应用实际界面，内容为示例数据。</sub></p>

> [!NOTE]
> 首个正式版还在真机验证中，暂时没有可下载的 APK。想先试用可以[自行构建](#构建)。

## 它解决什么问题

有些办公场所的访客 Wi-Fi 离开一阵子再回来，就要重新登录，常常每天早上都来一遍：点通知、忽略证书提示、填手机号、等短信、抄验证码、点登录。芝麻把这件事接过来。

- **已经能上网时，什么都不做。** 只检查这个 Wi-Fi 本身。手机同时开着移动数据，也不会误判。
- **需要登录时，从头做到尾。** 只有从访客 Wi-Fi 真正访问到互联网，才会告诉你“可以上网”。
- **不会乱发短信。** 应用被系统杀掉后重启，会继续等上一条验证码，而不是再申请一条。
- **不常驻。** 由系统在需要时唤醒，另外每 2 小时简短检查一次，防止漏掉。
- **资料留在手机上。** 没有服务器、账号和统计，也不需要定位权限。详见[隐私说明](./PRIVACY.md)。

## 一扇门

首页只有一扇门。门关着，说明还上不了网；登录每走一步，门就多开一点；门全开，光照进来，就是能上网了。光的颜色跟着一天里的时间变。底部七扇小门是最近七天：全亮是自动登录，半亮是你手动登录，暗着是那天没有登录。

画面由手机实时计算。画好之后完全停下，不再占用显卡。

## 快速开始

1. 在 [Releases](https://github.com/imAlpaCat/tidepass/releases/latest) 下载 APK 并安装。需要 Android 12 或更高版本。
2. 填写本人手机号，选择验证码的填写方式：

   | 方式 | 手机在口袋里能登录吗 | 需要短信权限吗 |
   | --- | --- | --- |
   | 自动填写 | 能 | 需要，只在等验证码的几分钟里使用 |
   | 每次由我确认 | 不能，要点一次系统弹窗 | 不需要 |

3. 连接访客 Wi-Fi。第一次登录时，确认登录页属于你的机构。以后不再询问。

之后的更新直接覆盖安装，设置会保留。

## 小米 / HyperOS 设置

HyperOS 默认不允许应用被后台唤醒，不改设置就只能在打开应用时登录。在芝麻的“设置 → 后台运行”里可以直接跳到对应页面：

1. **自启动**：打开。
2. **省电策略**：选“无限制”。
3. **通知类短信**：使用“自动填写”时，建议在权限管理里允许。有些情况下系统会拦下验证码短信。

## 支持哪些网络

| 环境 | 状态 |
| --- | --- |
| Xiaomi（22127RK46C），Android 16，HyperOS 3 | 前台登录已在真实访客 Wi-Fi 上验证；锁屏和后台自动登录待验证 |
| Android 16 模拟器 | 界面和后台唤醒测试通过 |
| Android 12 至 15，其他品牌 | 应当可用，没有在真机上验证 |

逐项结果见[测试报告](./docs/testing/README.md)。

芝麻目前认识一种登录页：地址中带有 `/inac/guest-wifi-login.html`、用短信验证码登录的访客门户。遇到不认识的登录页，它不会做任何操作。需要填写邀请人的门户也不支持。

要支持其他登录页，可以[写一个适配器](./docs/architecture/README.md#支持其他登录页)。

## 工作原理

```mermaid
flowchart LR
  A[连上 Wi-Fi] --> B{这个 Wi-Fi<br/>能上网吗}
  B -- 能 --> Z[保持安静]
  B -- 不能 --> C[取得登录入口]
  C --> D[核对登录页身份]
  D --> E[申请并接收验证码]
  E --> F[提交]
  F --> G{能上网了吗}
  G -- 能 --> H[完成，记下时间]
  G -- 不能 --> I[说明原因]
```

登录页常用 IP 地址访问，证书上却是域名，所以浏览器会提示“证书不匹配”。芝麻记住你确认过的机构域名，每次按它做标准校验，不需要你再点“继续”。细节见[架构文档](./docs/architecture/README.md)和[可行性报告](./docs/architecture/feasibility.md)。

## 常见问题

<details><summary><strong>它怎么知道该重新登录了？</strong></summary>

看网络本身，不看时间。连上 Wi-Fi 时系统会检测，一旦发现需要登录就唤醒芝麻；打开应用时、以及每 2 小时也会检查一次。每次都从这个 Wi-Fi 实际访问互联网：能上网就什么都不做，被转到登录页才登录。访客登录能保持多久由网络决定，芝麻不去猜。
</details>

<details><summary><strong>为什么提示“稍后再试”？</strong></summary>

为了避免重复短信，自动登录两次申请之间至少隔 15 分钟，每天最多 10 条；如果上一条短信没能换来上网，6 小时内不再自动申请。你手动点“立即登录”只需要隔 1 分钟。
</details>

<details><summary><strong>强行停止后为什么不工作了？</strong></summary>

Android 规定，被强行停止的应用在再次打开之前收不到任何系统通知。打开一次即可恢复。
</details>

<details><summary><strong>收到短信了，但没有自动填写？</strong></summary>

小米手机请检查“通知类短信”权限。也可以在首页直接输入验证码。
</details>

<details><summary><strong>可以用来绕过付费或限制吗？</strong></summary>

不可以。芝麻做的事和你在登录页上手动操作完全一样，只适用于你有权使用的网络和你本人的手机号。
</details>

## 已知限制

- 登录时如果 VPN 不允许其他应用绕过它，需要先关掉 VPN。芝麻会提示。
- “每次由我确认”依赖 Google Play 服务。没有它时请用“自动填写”或手动输入。
- 目前只支持中国大陆手机号。
- 不支持 Android 11 及更早的版本。

## 构建

需要 JDK 21 和 Android SDK 37.2。

```sh
git clone https://github.com/imAlpaCat/tidepass.git
cd tidepass
./gradlew :core:test :app:assembleDebug
```

技术栈：Kotlin、Jetpack Compose、Material 3、Coroutines、DataStore、WorkManager、OkHttp。签名、版本和发布流程见[维护文档](./docs/maintenance.md)，验证记录见[测试报告](./docs/testing/README.md)。

## 路线图

- 支持更多种类的登录页，欢迎提供脱敏后的页面结构
- 桌面小组件
- 其他国家和地区的手机号

[参与贡献](./CONTRIBUTING.md) · [更新日志](./CHANGELOG.md) · [设计](./docs/design/README.md) · [安全](./SECURITY.md) · [MIT 许可](./LICENSE)
