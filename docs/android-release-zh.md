# Android 版本发布与签名

日常推送不会构建。只有新建并推送 vX.Y.Z 标签才会发布 Android APK。Zepp 工作流随版本标签启动，等待 Android Release 创建后附加手表安装包和二维码，也可手动重试，华为手表不参与构建。

## 首次设置

1. 打开 https://github.com/Alioo457/amazfit-balance2-nav/actions 。若 GitHub 显示启用工作流的提示，先审阅仓库工作流，再启用。
2. 打开 Settings → Actions → General。允许使用 actions/checkout、actions/setup-java、gradle/actions/setup-gradle。发布任务已单独申请 contents: write，通常无需更改仓库的默认令牌权限。组织策略仍须允许写入 Releases。
3. 打开 Settings → Secrets and variables → Actions → Secrets。本方案无需添加任何 Repository secret。GitHub 为每次运行自动生成临时 GITHUB_TOKEN，发布步骤把它传给 gh。无需个人访问令牌。
4. Android 继续使用 android-companion/app/dev-signing.jks 和已有的 Gradle 签名配置。请离线备份原始密钥库和密码。私钥和密码已存在于仓库历史中，任何获得副本的人都可能签名。仅添加 Secrets 无法撤销已泄露的密钥。建议限制版本标签的创建、修改和删除权限，并只从本仓库 Releases 下载。
5. 发布脚本校验证书 SHA-256 指纹 7e85a88d2de3cd6aa37d88a5ea8a9083bb51876c4496ad02cfc934b61701bf7e 和包名 id.amazfit.navcompanion。校验失败时停止发布。

## 每次发版

将下列示例中的 v5.2.5 换成未用过且比上一版更高的版本。先在 main 上确认待发布的提交，再执行。

```powershell
git push origin main
git tag -a v5.2.5 -m "Amazfit Nav 5.2.5"
git push origin refs/tags/v5.2.5
```

不要提前创建同名 Release。标签由小写 v 和三段十进制数字组成，不带前导零。主版本从 1 开始，次版本和修订号范围均为 0–999。versionCode 等于主版本 × 1000000 + 次版本 × 1000 + 修订号，最大 2100000000。v5.2.5 对应 5002005。升级时保持签名、包名一致并递增版本号。本地普通 debug 构建仍使用原版本号，不能直接覆盖安装较高版本的发布包。

在 Actions → Publish signed Android APK 查看日志。成功后 Releases 会出现 APK 和 SHA-256 文件。用 Get-FileHash .\amazfit-balance2-nav.apk -Algorithm SHA256 对比下载结果。若因网络中断且尚未创建 Release，可在 Actions 重跑失败任务。已有同名 Release 时工作流不会覆盖，先核对已有附件。
若推送标签后没有运行记录，可在 Actions → Publish signed Android APK → Run workflow 选择 main 并输入已有标签，例如 v5.2.5。重试会检出标签对应的代码，已有 Release 保持原样。
