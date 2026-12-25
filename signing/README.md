# 固定签名说明

自 v4.0.100 起，Release 版固定使用同一把签名钥匙，以后每版签名一致，可直接覆盖升级。

- `release-keystore.b64` 是固定 keystore（PKCS12）的 Base64 文本，CI 编译时解码使用。
- 别名 `androiddebugkey`，密码 `android`（与 Android debug 签名同款公开口令）。
- 证书 SHA-256 指纹：`26:C9:24:DE:61:67:B0:99:BF:9D:3E:59:A5:AF:AE:38:55:AD:F2:CF:16:A1:6B:BF:B0:56:C2:80:0B:80:7C:9D`
- CI 每次编译都会用 apksigner 校验指纹，不一致直接构建失败，防止签名漂移。

注意：本仓库是私有仓库。能拿到本仓库的人就能用这把钥匙签名，所以仓库不要转公开、不要给陌生人权限。以后想更安全，可以把同一把钥匙搬进 GitHub Actions Secrets 并删掉本文件，签名不变、照样覆盖升级。
