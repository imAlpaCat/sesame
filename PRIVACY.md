# 隐私说明

[English](#privacy)

芝麻没有服务器、账号、广告和统计。你的资料只在这台手机和 LAB-Guest 的登录页之间流动。

**保存在手机上的内容**

| 内容 | 怎样保存 |
| --- | --- |
| 手机号 | 用 Android Keystore 里的密钥加密，密钥无法导出 |
| 登录页的机构域名 | 用于每次核对 |
| 网络特征 | 加盐哈希，无法还原出地址 |
| 登录时间和最近 60 条记录 | 只有时间和结果 |

不参与云备份和换机迁移。“清除个人数据”会删除以上全部内容，并销毁密钥。

**从不保存**：验证码、短信内容、登录地址及其参数、MAC 地址、IP 地址。

**发送给谁**

- LAB-Guest 的登录页：手机号和验证码。只发送到你确认过的登录页，全程加密。
- `connect.rom.miui.com`、`connectivitycheck.gstatic.com`、`connectivitycheck.platform.hicloud.com`：判断能否上网，不带任何个人信息。系统本身也会访问同类地址。

**权限**

| 权限 | 用途 | 可以拒绝吗 |
| --- | --- | --- |
| 网络、网络状态、Wi-Fi 状态 | 检查和登录 LAB-Guest | 系统自动授予 |
| 开机启动 | 重启后继续自动登录 | 系统自动授予 |
| 通知 | 需要你处理时提醒 | 可以 |
| 接收短信 | 仅限“自动填写”，仅在等待验证码的几分钟内。只识别访客验证码，其他短信直接丢弃 | 可以，改用“手动确认”，或手动输入 |
| 唤醒锁、前台服务 | 登录期间运行，避免系统中途结束芝麻而收不到验证码。登录结束即停止 | 系统自动授予 |

不申请定位、通讯录、读取短信历史、通知使用权和无障碍权限。

## Privacy

Sesame has no server, account, ads or analytics. Your data moves only between this phone and the LAB-Guest sign-in page.

**Kept on the phone:** your number, encrypted with a non-exportable Android Keystore key; the operator domain of the sign-in page; salted hashes that identify the network; sign-in times and the last 60 results. None of it is backed up. “Erase personal data” deletes everything and destroys the key.

**Never kept:** verification codes, message contents, sign-in addresses and their parameters, MAC and IP addresses.

**Sent to:** the sign-in page you confirmed (number and code, encrypted), and three public connectivity checks (`connect.rom.miui.com`, `connectivitycheck.gstatic.com`, `connectivitycheck.platform.hicloud.com`) without personal data.

**Permissions:** network access and state, start at boot, notifications (optional), and receiving SMS (optional, only when codes are filled in automatically, active only in the minutes a code is expected; anything that is not a visitor code is dropped). Wake lock and foreground service are used only while a sign-in is running, so that the system does not end the app before the code arrives. No location, contacts, SMS history, notification access or accessibility.
