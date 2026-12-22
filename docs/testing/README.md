# 测试报告

只记录实际跑过的结果。没跑过的写“未验证”。

更新于 2026-12-22。

## 真机

Xiaomi 22127RK46C，Android 16（API 36），HyperOS OS3.0.304.0，系统语言英文。

| # | 场景 | 结果 | 证据 |
| --- | --- | --- | --- |
| 1 | 首次配置并登录真实访客 Wi-Fi | 通过 | 脱敏日志：申请、提交、确认，约 21 秒 |
| 2 | 登录后独立确认能上网 | 通过 | 用系统自带的 curl 绑定 Wi-Fi 接口访问外网 |
| 3 | 移动数据可用时仍能识别 Wi-Fi 需要登录 | 通过 | 同一时刻，Wi-Fi 上得到 302，移动数据得到 204 |
| 4 | 自动读取验证码 | 通过（用户确认） | 该版本的日志没有记录来源，之后的版本会记录 |
| 5 | 杀掉进程后重新打开 | 通过 | 登录时间保留，没有再次申请短信 |
| 6 | 已在线时不打扰 | 通过 | 重新打开后只做检查 |
| 7 | 登录到期后，锁屏自动完成下一次登录 | 未验证 | |
| 8 | 进程被系统杀掉后，出现需要登录的 Wi-Fi 时被唤醒 | 未验证 | 模拟器通过 |
| 9 | 重启手机后恢复 | 未验证 | |
| 10 | 断开并重连 Wi-Fi | 未验证 | |
| 11 | 开着 VPN | 未验证 | |
| 12 | 登录途中断网 | 未验证 | 模拟门户通过 |
| 13 | 没有短信权限时手动输入 | 未验证 | 界面测试通过 |
| 14 | 全天耗电 | 未验证 | |
| 15 | 覆盖升级后设置保留 | 未验证 | |

## 自动化

| 内容 | 在哪跑 | 结果 |
| --- | --- | --- |
| 核心流程：对着模拟门户走完整登录，包括失败、断线、重启、限流 | JVM | 41 项通过 |
| 界面：13 个画面 × 7 种屏幕、字号、语言、深浅色，检查文字截断和可点区域 | Android 16 模拟器 | 通过 |
| 手机号加密、系统证书校验 | Android 16 模拟器 | 通过 |
| 杀掉进程后被系统唤醒，且不循环（[`test-wake.sh`](../../scripts/test-wake.sh)） | Android 16 模拟器 | 通过 |
| 系统短信广播（[`test-sms.sh`](../../scripts/test-sms.sh)） | Linux 模拟器，CI | 见 CI。Windows 上的模拟器没有可用的 SIM，跑不了 |

## 重复验证

```sh
./gradlew :core:test ktlintCheck detekt :app:lintDebug
./gradlew :app:connectedDebugAndroidTest
bash scripts/test-sms.sh
bash scripts/test-wake.sh     # 需要先在模拟器里完成初始设置
```

真机上用 debug 版本，并查看脱敏日志：

```sh
adb logcat -s Tidepass
```

一次正常的登录是：`captive` → `code: requested` → `code: arrived by …` → `submit` → `online: confirmed` → `run: …, SignedIn`。
