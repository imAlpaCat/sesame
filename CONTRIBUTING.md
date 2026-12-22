# 参与贡献

欢迎提交问题和改动。改动较大时，请先开一个 issue 说明想法。

```sh
./gradlew :core:test                      # 核心流程，几秒钟
./gradlew :app:connectedDebugAndroidTest  # 界面，需要模拟器或手机
./gradlew ktlintFormat ktlintCheck detekt :app:lintDebug
bash scripts/check-secrets.sh
```

- 需要 JDK 21 和 Android SDK 37.2。
- 改动登录流程时，先在 [`MockPortal`](core/src/test/kotlin/io/github/imalpacat/tidepass/core/MockPortal.kt) 里重现，再修复。
- 新增文案要同时写中文（`values/`）和英文（`values-en/`）。
- 新增权限要先在 [PRIVACY.md](PRIVACY.md) 说明，并更新 [`check-permissions.sh`](scripts/check-permissions.sh)，否则 CI 不通过。
- **不要提交真实数据。** 手机号用 `13800000000`，地址用 `192.0.2.x`，域名用 `*.example`。`check-secrets.sh` 会检查。
- 想支持另一种登录页，见[架构文档](docs/architecture/README.md#支持其他登录页)。请只针对你有权使用的网络。

Issues and pull requests in English are just as welcome.
