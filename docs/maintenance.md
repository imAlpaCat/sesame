# 维护

## 签名

所有正式版本使用同一张证书。换证书意味着用户必须卸载重装，设置会全部丢失，所以这把密钥**丢失后无法补救**。

- 密钥文件和密码只在维护者手里，不在仓库里。请至少保留两份离线备份。
- 证书的公开指纹在 [`scripts/release-certificate.sha256`](../scripts/release-certificate.sha256)。发布流程会核对，不一致就停止。
- 没有配置密钥时，构建结果是未签名的。构建脚本不会退回到临时密钥。

本地签名：新建 `keystore.properties`（已被 git 忽略），或把环境变量 `SESAME_KEYSTORE_PROPERTIES` 指向仓库外的文件：

```properties
storeFile=D:/keys/tidepass-release.jks
storePassword=…
keyAlias=tidepass
keyPassword=…
```

CI 签名：仓库的 `release` 环境中配置四个 secret：`TIDEPASS_KEYSTORE_BASE64`、`TIDEPASS_KEYSTORE_PASSWORD`、`TIDEPASS_KEY_ALIAS`、`TIDEPASS_KEY_PASSWORD`（项目早期的名字，沿用以免重新配置）。该环境只对 `v*.*.*` 标签开放。

## 构建类型

| 类型 | 包名后缀 | 签名 | 用途 |
| --- | --- | --- | --- |
| debug | `.debug` | 本机调试密钥 | 开发 |
| preview | `.preview` | 正式密钥 | 与正式版并存的试用版 |
| release | 无 | 正式密钥 | 发布 |

## 版本号

在 [`app/build.gradle.kts`](../app/build.gradle.kts) 修改 `versionMajor/Minor/Patch`。`versionCode` 由它们算出：`主 × 10000 + 次 × 100 + 修订`，因此次版本和修订号不能超过 99。

## 发布

1. 更新版本号和 [CHANGELOG.md](../CHANGELOG.md)，合并到 `main`，等 CI 通过。
2. 在真机上从上一个版本覆盖安装，确认手机号和设置还在。
3. `git tag v1.2.3 && git push origin v1.2.3`。流程会核对标签、测试、签名、检查权限，再发布 APK 和 `SHA256SUMS`。

## 数据迁移

设置保存在一个带 `schema` 字段的 JSON 文档里（[`AppData`](../app/src/main/kotlin/io/github/imalpacat/sesame/data/Settings.kt)）。新增字段给出默认值即可；改名或改变含义时，增加 `schema` 并在读取时转换。枚举值写进了文件，不要改名。
