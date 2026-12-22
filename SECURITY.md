# 安全

请通过 [GitHub 私密漏洞报告](https://github.com/imAlpaCat/tidepass/security/advisories/new)告诉我们，不要发公开 issue。请不要附上真实的手机号、验证码、短信或内网地址。一般会在一周内回复。

只有最新版本会收到安全更新。

Please use [private vulnerability reporting](https://github.com/imAlpaCat/tidepass/security/advisories/new) rather than a public issue, and leave out real phone numbers, codes, messages and internal addresses. Expect a reply within a week. Only the latest release receives fixes.

## 设计上的保证 / Guarantees

- 默认按公共 CA 和机构域名做标准 TLS 校验。没有“信任所有证书”的代码路径。
- 例外只有一种：用户明确确认后，为一个登录页接受一张指定的证书。
- 手机号和验证码只会发往确认过的机构域名，或证书已被确认的那个登录页及它指定的、能通过标准校验的网关。
- 验证码对象的 `toString()` 不含内容；诊断信息写入前先脱敏，有测试覆盖。
- 发布版本使用同一张签名证书，指纹见 [`scripts/release-certificate.sha256`](scripts/release-certificate.sha256)。
