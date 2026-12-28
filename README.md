# Amazfit 导航 · 简体中文版

用 Android 手机搜索目的地、规划路线或导入 GPX，在 Amazfit 手表上查看地图、转弯方向、距离和预计到达时间。导航期间需要携带手机，并保持 Zepp 与手表连接。

[下载 Android APK](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/amazfit-balance2-nav.apk) · [全部版本与校验文件](https://github.com/Alioo457/amazfit-balance2-nav/releases) · [查看本版改动](#本版改动)

## 本版改动

**v5.2.10 · 锁屏导航节电与手表地图传输优化**

- 手机锁屏或应用退到后台时，暂停手机地图跟随动画和状态栏刷新。过滤重复定位，减少重复路线计算。手表断开后暂停后台地图生成，重连后按最新位置更新。
- Android 10 及以上系统报告中度或严重发热时，直行地图最短刷新间隔分别调整为 2 秒或 4 秒。正常情况下仍为 1 秒，缩放、指南针和转弯提醒沿用原有节奏。
- 缩放或转向时跳过尚未发送的过期地图。蓝牙传输慢时，手表地图从 360×360 临时降至 240×240，范围不变，图像可能稍模糊。连接恢复后自动调回。
- 请同时更新 Android 手机端和 Zepp 手表端。实际耗电和延迟会随设备、定位和蓝牙连接状况变化。

**v5.2.9 · 手表屏幕常亮与导航更新**

- 手机端进入「设置与离线地图 → 手表显示 → 手表屏幕常亮」。默认开启，保留此前手动选择的息屏偏好。常亮在导航小程序前台导航时生效，耗电量会增加。
- 支持按键、旋转表冠和手机地图左侧的 ＋／− 调整手表缩放。手机地图仍可独立缩放。
- 增加转弯、掉头、偏航和到达振动提醒，支持调整提醒距离和振感。修复简化界面底部数据未刷新，优化手表刷新调度与手机瓦片加载。
- 建议同时更新 Android 和 Zepp 手表应用。

**v5.2.7 · 补丁发布**　更新手机与手表安装包版本，重新生成各机型的安装二维码。导航功能沿用 v5.2.6。

**v5.2.6 · 手表启动修复**　连接请求提前到顶部提示创建后。可选控件初始化失败时，保留地图接收、顶部转向和距离提示。手机端可继续使用 v5.2.5。

| 范围 | v5.2.5 的变化 |
| --- | --- |
| 手机端 | 跟随系统切换简体中文，覆盖地点搜索、收藏、路线预览、离线地图、GPX 与 3D 行程报告。转向及偏航提示支持中文播报，需要手机安装中文语音引擎。 |
| Amazfit 手表 | 加入简体中文界面，包括连接状态、骑行、偏航、返航和省电提示。保留原有通信协议和印尼语界面。 |
| 地图加载 | 移除返回“API KEY REQUIRED”图片的 CARTO 图源。读取缓存时识别已知提示图并重新请求，保留正常离线瓦片。主图源超时后暂时跳过，尝试备用图源。 |
| 安装与更新 | Android 沿用原签名。每个 Zepp 目标机型独立生成 ZPK 和安装二维码，下载地址指向本仓库的版本附件。 |

地图、路线和地名仍依赖第三方服务及网络环境，尚未接入高德地图。华为手表端仅修改了中文源码，本版未构建华为安装包。

## 三步开始导航

1. 在 Android 手机上安装上方 APK，允许定位和通知。将 Zepp 和 Amazfit 导航设为允许后台运行。
2. 在电脑上打开对应型号的二维码。手机进入 Zepp 的「我的 → 设置 → 关于」，连续点击 Zepp 图标启用开发者模式。在已连接的手表页面进入开发者模式，选择扫码安装。不同版本的 Zepp 菜单可能有差异。
3. 在手机的「Amazfit 导航」搜索目的地或长按地图，选择出行方式并开始导航。打开手表上的「Amazfit 导航」，等待同步。

| Balance 一代 | Balance 2 |
| :---: | :---: |
| [<img src="https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/qr-balance.png" width="220" alt="Balance 一代安装二维码">](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/qr-balance.png) | [<img src="https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/qr-balance-2.png" width="220" alt="Balance 2 安装二维码">](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/qr-balance-2.png) |

<details>
<summary>展开查看全部 28 个机型的二维码与安装包</summary>

| 手表型号 | Zepp 扫码 | 手表安装包 |
| --- | --- | --- |
| Balance | [二维码](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/qr-balance.png) | [ZPK](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/amazfit-nav-balance.zpk) |
| Balance 2 | [二维码](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/qr-balance-2.png) | [ZPK](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/amazfit-nav-balance-2.zpk) |
| Balance 2 XT | [二维码](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/qr-balance-2-xt.png) | [ZPK](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/amazfit-nav-balance-2-xt.zpk) |
| Balance 3 | [二维码](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/qr-balance-3.png) | [ZPK](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/amazfit-nav-balance-3.zpk) |
| Balance Ultra | [二维码](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/qr-balance-ultra.png) | [ZPK](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/amazfit-nav-balance-ultra.zpk) |
| T-Rex Ultra | [二维码](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/qr-t-rex-ultra.png) | [ZPK](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/amazfit-nav-t-rex-ultra.zpk) |
| T-Rex 3 | [二维码](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/qr-t-rex-3.png) | [ZPK](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/amazfit-nav-t-rex-3.zpk) |
| T-Rex 3 Pro | [二维码](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/qr-t-rex-3-pro.png) | [ZPK](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/amazfit-nav-t-rex-3-pro.zpk) |
| T-Rex 3 Pro 44mm | [二维码](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/qr-t-rex-3-pro-44mm.png) | [ZPK](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/amazfit-nav-t-rex-3-pro-44mm.zpk) |
| T-Rex Ultra 2 | [二维码](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/qr-t-rex-ultra-2.png) | [ZPK](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/amazfit-nav-t-rex-ultra-2.zpk) |
| T-Rex Dual Solar | [二维码](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/qr-t-rex-dual-solar.png) | [ZPK](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/amazfit-nav-t-rex-dual-solar.zpk) |
| Cheetah Round | [二维码](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/qr-cheetah-round.png) | [ZPK](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/amazfit-nav-cheetah-round.zpk) |
| Cheetah Pro | [二维码](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/qr-cheetah-pro.png) | [ZPK](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/amazfit-nav-cheetah-pro.zpk) |
| Cheetah Square | [二维码](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/qr-cheetah-square.png) | [ZPK](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/amazfit-nav-cheetah-square.zpk) |
| Cheetah 2 Pro | [二维码](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/qr-cheetah-2-pro.png) | [ZPK](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/amazfit-nav-cheetah-2-pro.zpk) |
| Cheetah 2 Ultra | [二维码](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/qr-cheetah-2-ultra.png) | [ZPK](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/amazfit-nav-cheetah-2-ultra.zpk) |
| Active | [二维码](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/qr-active.png) | [ZPK](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/amazfit-nav-active.zpk) |
| Active Edge | [二维码](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/qr-active-edge.png) | [ZPK](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/amazfit-nav-active-edge.zpk) |
| Active 2 Round | [二维码](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/qr-active-2-round.png) | [ZPK](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/amazfit-nav-active-2-round.zpk) |
| Active 2 Square | [二维码](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/qr-active-2-square.png) | [ZPK](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/amazfit-nav-active-2-square.zpk) |
| Active Max | [二维码](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/qr-active-max.png) | [ZPK](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/amazfit-nav-active-max.zpk) |
| Active 3 Premium | [二维码](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/qr-active-3-premium.png) | [ZPK](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/amazfit-nav-active-3-premium.zpk) |
| GTR 4 | [二维码](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/qr-gtr-4.png) | [ZPK](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/amazfit-nav-gtr-4.zpk) |
| GTS 4 | [二维码](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/qr-gts-4.png) | [ZPK](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/amazfit-nav-gts-4.zpk) |
| Falcon | [二维码](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/qr-falcon.png) | [ZPK](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/amazfit-nav-falcon.zpk) |
| Bip 5 Unity | [二维码](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/qr-bip-5-unity.png) | [ZPK](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/amazfit-nav-bip-5-unity.zpk) |
| Bip 6 | [二维码](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/qr-bip-6.png) | [ZPK](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/amazfit-nav-bip-6.zpk) |
| Bip Max | [二维码](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/qr-bip-max.png) | [ZPK](https://github.com/Alioo457/amazfit-balance2-nav/releases/latest/download/amazfit-nav-bip-max.zpk) |

</details>

二维码用于 Zepp 开发者模式。请按准确型号选择，Balance、Balance 2 和 Balance 2 XT 的安装包各不相同。若扫码失败，请检查手机能否访问 GitHub Releases。开发者也可以在电脑的 watch-zepp 目录安装依赖后使用 Zeus CLI 的 `zeus preview`。构建时检查中文资源并解码二维码，尚未逐款真机测试。

## 构建和发布

普通提交不构建。推送新的 `vX.Y.Z` 标签会启动 Android 和 Zepp 工作流。Android 创建 Release 后，Zepp 上传分机型安装包、二维码和完整 ZAB。已有版本可在 [手表工作流](https://github.com/Alioo457/amazfit-balance2-nav/actions/workflows/build-watch.yml) 选择 Run workflow，输入对应标签重建手表附件。详见[签名和版本说明](docs/android-release-zh.md)。

原开发签名密钥已包含在 Git 历史中，请通过本仓库的发布页下载并核对 SHA-256。地图数据来自 [OpenStreetMap 贡献者](https://www.openstreetmap.org/copyright) 等，路线规划使用 Valhalla 和 OSRM。

本项目基于 [just-era/amazfit-balance2-nav](https://github.com/just-era/amazfit-balance2-nav) 修改，感谢原作者。保留 [MIT 许可证](LICENSE) 和[原版印尼语说明](README.id.md)。原版说明中的下载信息仅供历史参考。
