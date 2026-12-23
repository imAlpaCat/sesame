# 架构

```mermaid
flowchart TB
  subgraph wake["什么时候运行"]
    net["系统回调：出现需要登录的 Wi-Fi"]
    due["每 2 小时兜底 / 失败后再看一次"]
    user["首页按钮 / 快捷开关"]
  end
  subgraph app[":app（Android）"]
    engine["SignInEngine<br/>唯一入口，同一时刻只有一次运行"]
    monitor["WifiMonitor<br/>绑定到具体的 Wi-Fi Network"]
    codes["VerificationCodes<br/>短信权限 / 单条授权 / 手动输入"]
    store["AppStore + PhoneVault<br/>DataStore，Keystore 加密手机号"]
  end
  subgraph core[":core（纯 Kotlin，可脱离手机测试）"]
    flow["AuthenticationCoordinator"]
    machine["AuthStateMachine"]
    probe["ConnectivityProbe"]
    adapter["PortalAdapter → InacPortalAdapter"]
    policy["RequestPolicy"]
  end
  net & due & user --> engine --> flow
  engine --> monitor & store
  flow --> machine & probe & adapter & policy
  flow --> codes
  machine --> ui["Compose 界面、通知、快捷开关"]
```

## 一次登录

1. **检查。** 通过目标 Wi-Fi 的 `Network` 访问三家不同公司的联网检测地址，至少两家正常才算在线。手机的默认路由可能是移动数据或 VPN，它能上网不说明访客 Wi-Fi 能上网，所以从不使用。
2. **发现入口。** 网关用 302 给出本次连接的登录地址，里面带有会话参数。它只在内存中使用，不保存、不写日志。
3. **核对身份。** 见下节。
4. **申请验证码。** 先开始监听短信，再写入“已申请”，最后才发请求。即使进程在中途被杀，重启后也先等那条短信；满 1 分钟仍没等到，说明它可能在进程不在时已经送达，才再申请一条。
5. **提交。** 表单字段和提交地址来自门户自己的配置接口，不写死。
6. **确认。** 只有从访客 Wi-Fi 真正访问到互联网才算成功。HTTP 200 或“已提交”都不算；提交后连接被网关切断也不算失败，一律以检测为准。随后通知系统重新验证，状态栏的提示会随之消失。

任何一步中 Wi-Fi 断开或切换，整次运行立即取消。

## 只走 Wi-Fi

所有请求都绑定到那个 Wi-Fi，由 [`BoundNetwork.httpClient()`](../../core/src/main/kotlin/io/github/imalpacat/sesame/core/net/BoundNetwork.kt) 统一创建，并且明确不使用代理。VPN 应用可能给整台手机设置代理，OkHttp 默认会采用，请求就会从 VPN 选的线路出去，检测结果说的是另一个网络。

## 登录页身份

不少访客网络用 IP 地址访问登录页，证书上写的却是域名，浏览器因此提示证书不匹配，让用户点“继续”。芝麻这样处理：

| 情况 | 做法 |
| --- | --- |
| 证书由公共 CA 签发 | 记住证书上的机构域名，连接网关给出的地址，但按这个域名做标准校验。证书续期不受影响。 |
| 证书没有公共 CA 担保 | 用户确认后，只接受这一张证书，只用于这个登录页，等同于系统登录页里的“继续”。 |
| 身份和上次确认的不一致 | 停下来，请用户重新确认。 |

首次登录时由用户确认一次。选择“继续”那种情况时，门户指定的网关仍要通过标准校验。

## 怎样认出 LAB-Guest

读取 Wi-Fi 名称需要定位权限，后台读取还需要“始终允许”。芝麻不申请定位：

- 需要登录时，看登录页是否就是用户确认过的那一个。这比名称可靠，因为名称可以被冒充。
- 已经在线时，比对 DHCP 和 DNS 服务器的加盐哈希。对不上时只显示“可以上网”，不显示 LAB-Guest，也不计入登录记录。

## 状态机

22 个状态定义在 [`AuthPhase`](../../core/src/main/kotlin/io/github/imalpacat/sesame/core/state/AuthPhase.kt)。空闲和异常状态可以从任何地方进入，工作状态只能从规定的前一步进入，非法跳转会直接抛出异常。界面的文案、门的开合都由状态推导，`when` 不写 `else`，漏掉一个就无法编译。

## 避免重复短信

| 规则 | 自动 | 手动 |
| --- | --- | --- |
| 已申请、验证码仍有效时 | 继续等，不再申请（10 分钟） | 1 分钟后可以重新申请 |
| 等到一半进程被杀 | 1 分钟后可以再申请 1 条 | 同上 |
| 两次申请的最小间隔 | 15 分钟 | 1 分钟 |
| 上一条短信没能换来上网 | 6 小时内不再自动申请 | 不限 |
| 每 24 小时上限 | 10 条 | 不限 |

请求在离开手机之前就失败（例如连不上服务器）时，不计入次数。

## 后台唤醒

[`BackgroundScheduler`](../../app/src/main/kotlin/io/github/imalpacat/sesame/background/Background.kt) 有三个触发点：系统发现需要登录的 Wi-Fi、失败后 15 分钟再看一次、每 2 小时一次的兜底检查。登录能保持多久由网络决定，往往是离开一阵子就失效，所以没有任何逻辑按登录时长计时。运行期间由一个短时前台服务（[`SignInService`](../../app/src/main/kotlin/io/github/imalpacat/sesame/background/SignInService.kt)）保住进程。原先只用加急任务，但内存紧张时系统会叫停加急任务并结束进程，真机上发生过。加急任务仍保留：不允许启动前台服务时由它顶替，进程被杀后由它补跑一次。

系统的网络监听有两个不直观的特性，都在模拟器上实际遇到过：

- **只触发一次，并且在已有这种网络时立即触发。** 所以只有在系统不再标记“需要登录”之后才重新挂上，否则会不停地自我触发。在此之前改为 15 分钟后再看一次（[`NextCheck`](../../core/src/main/kotlin/io/github/imalpacat/sesame/core/flow/NextCheck.kt)）。
- **触发约 5 秒后，系统会按 PendingIntent 清理。** 期间用同一个 PendingIntent 新挂的监听会被一起清掉，所以每次都换一个。

[`test-wake.sh`](../../scripts/test-wake.sh) 会杀掉进程，把模拟器的 Wi-Fi 变成需要登录的状态，检查应用被唤醒且不循环。

## 门的画面

[`doorway.frag`](../../app/src/main/assets/doorway.frag) 对每个像素计算它能看到门后多少光，门缝、地面光斑、倒影和光束都由此而来，没有一张图片。四个时段的光写在 [`daylight.json`](../../app/src/main/assets/daylight.json)。应用和[网页原型](../design/prototype)读的是同样两个文件，调色只改一处。

[`DoorwayRenderer`](../../app/src/main/kotlin/io/github/imalpacat/sesame/ui/room/DoorwayRenderer.kt) 在独立线程上绘制：

- **动的时候**画低分辨率的快帧，并与上一帧混合。开始前量一次显卡速度，慢的设备自动降低分辨率。
- **静下来之后**逐遍累积成一张干净的全分辨率画面。每遍切成几毫秒的横条，不影响同时滚动页面。累积完就停止，不再产生任何帧。
- **等验证码时**门缝轻轻呼吸，这是唯一会持续绘制的状态，不按满刷新率画，收到验证码、停止或切到后台就结束。
- **给界面让路**：最多每秒 60 帧，上一帧没画完就不提交下一帧，并向驱动申请低优先级，文字和按钮先画。
- **回到应用时**会重新检查网络，1 秒内有结果门就不动，也不重画。
- **显卡驱动不支持时**改用简单的线条画。画面只是装饰，它表达的内容页面上都有文字。

每个页面用 `Stage` 报告文字之外还剩多少空间，`Room` 据此移动和缩放门，门永远不会压住文字。

## 支持其他登录页

实现 [`PortalAdapter`](../../core/src/main/kotlin/io/github/imalpacat/sesame/core/portal/PortalAdapter.kt) 的两个方法，在 `AppContainer` 里加入列表，并参照 `MockPortal` 写一个模拟门户测试。

## 主要取舍

- **不用 Hilt。** 依赖图只有十几个对象，[`AppContainer`](../../app/src/main/kotlin/io/github/imalpacat/sesame/SesameApp.kt) 一屏能看完。
- **不用 WebView。** 登录页是固定的几个接口，直接请求更快、可测试，也能在锁屏时运行。
- **`minSdk 31`。** Android 12 起才有加急任务，后台登录依赖它。
- **`targetSdk 36`。** 与真机验证的系统一致。升到 37 后，访问局域网地址需要新的运行时权限，要单独验证。
