<h1 align="center">小科（XiaoKe）· 武科大课表与待办</h1>

<p align="center">面向武汉科技大学（WUST）在校生的原生 Android 课程表与校园日程工具（Kotlin + Jetpack Compose + Material 3）。</p>

<p align="center"><strong>App 大小不到 5 MB · 秒开无开屏广告 · 直连学校官网，你的数据你做主。</strong></p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-8.0%2B-31966A?style=flat-square&amp;logo=android&amp;logoColor=white" alt="Android 8.0+">
  <img src="https://img.shields.io/badge/Kotlin-7953C4?style=flat-square&amp;logo=kotlin&amp;logoColor=white" alt="Kotlin">
  <img src="https://img.shields.io/badge/Jetpack-Compose-3575C4?style=flat-square&amp;logo=jetpackcompose&amp;logoColor=white" alt="Jetpack Compose">
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-Noncommercial-52778B?style=flat-square" alt="PolyForm Noncommercial License"></a>
</p>

<p align="center">
  <a href="https://xiaoke.xiaokeopen.com/">官方网站</a> · <a href="../../releases">下载安装</a> · <a href="../../issues">问题反馈</a>
</p>

<p align="center">
  <img src="docs/images/feature-graphic-hd.png" alt="小科 · 武科大课表与待办" width="100%">
</p>

> **独立维护与许可声明**：小科为独立维护的第三方非官方项目，**App 本体免费、无开屏广告**，与学校教务处及各第三方服务无隶属关系。本仓库代码遵循 **[PolyForm Noncommercial License 1.0.0](LICENSE)**，**未经著作权人书面许可，禁止任何第三方将本项目的代码、界面设计或衍生品用于收费、植入广告、商业引流等任何盈利行为**。

## 界面预览

<p align="center">
  <img src="docs/images/01-local-today-hero.png" width="30%" alt="轻盈秒开：打开就是今天课表，断网也能查教室" title="轻盈秒开：打开就是今天课表，断网也能查教室">
  <img src="docs/images/02-local-privacy.png" width="30%" alt="直连可控：不经中转服务器，姓名学号随时打码" title="直连可控：不经中转服务器，姓名学号随时打码">
  <img src="docs/images/03-schedule-offline.png" width="30%" alt="赶课不慌：双校区作息，放假调休自动排补课" title="赶课不慌：双校区作息，放假调休自动排补课">
</p>

<p align="center"><strong>轻盈秒开 · 直连可控 · 赶课不慌</strong></p>

<p align="center">
  <img src="docs/images/05-campus-services.png" width="30%" alt="校园服务：成绩、考场、校车，卡片自己排" title="校园服务：成绩、考场、校车，卡片自己排">
  <img src="docs/images/06-material-you-icons.png" width="30%" alt="个性外观：全色系调色，八款图标，桌面小组件" title="个性外观：全色系调色，八款图标，桌面小组件">
</p>

<p align="center"><strong>校园服务 · 个性外观</strong></p>

## 核心特点

- **本机优先**：登录凭证经 Android Keystore（`AES-256-GCM`）加密，仅保存在本机；备份文件不含任何登录凭证与身份信息。
- **直连官方站点**：在学校官方网页登录，不经第三方中转服务器，不在云端留任何底稿。
- **课表**：双校区（黄家湖 / 青山）作息、离散周次、单双周、冲突课程并排、放假调休自动处理。
- **校园服务**：成绩与绩点、考试安排、校历、离线校车等，卡片可自由增删排序。
- **提醒与小组件**：实况通知（灵动岛）、桌面小组件。
- **零第三方 SDK**：匿名、可关闭的更新检查与统计。

## 公开范围说明（Open-Core）

本仓库提供小科的基础版源码，主要涵盖课程表、本地日程管理、校园信息展示、隐私保护及原生界面等通用功能，供学习交流、技术研究与安全审阅使用。

公开源码包括以下主要模块：

- **本机加密与隐私边界**：[`CredentialVault.kt`](app/src/main/java/cn/wust/campus/data/prefs/CredentialVault.kt)、[`BackupManager.kt`](app/src/main/java/cn/wust/campus/data/backup/BackupManager.kt)、[`StudentIdentityPrivacy.kt`](app/src/main/java/cn/wust/campus/domain/StudentIdentityPrivacy.kt)；
- **教务只读课表 / 成绩 / 考试解析与调休引擎**：`app/src/main/java/cn/wust/campus/portal/`、`ScheduleTweakEngine.kt`、`HolidayNoticeParser.kt`；
- **完整原生界面、实况通知与桌面小组件**：`app/src/main/java/cn/wust/campus/ui/`、`notify/`、`widget/`；
- **更新检查逻辑**：[`AppUpdateEngine.kt`](app/src/main/java/cn/wust/campus/domain/AppUpdateEngine.kt)。

本仓库以通用功能及本地数据处理为主要公开范围，不包含面向特定第三方服务的扩展模块。

公开源码可独立编译与运行，与项目发布的完整版在功能范围上存在差异。完整版 APK 并非由本仓库源码完整构建。

## 下载

官方签名的免费完整版安装包请见本仓库的 [Releases](../../releases) 页面。

## 本地编译与单测

环境要求：JDK 17+，Android SDK API 36。

```bash
./gradlew testDebugUnitTest testReleaseUnitTest assembleDebug
```

## 合规使用声明

本仓库仅为学习与安全审计目的公开基础版源码，使用本仓库代码即表示你已理解并同意以下约定：

1. **等同于本人浏览器访问，纯只读呈现**：本项目对学校教务及各学习平台的登录与访问，均通过内置的网页浏览（WebView）环境，加载官方网页由使用者本人亲自操作完成，**本应用仅提供浏览器环境，相当于为用户打开一个浏览器访问官网**，不代理、不介入、不替代、不改写登录过程与页面内容。所有访问在效果上等同于使用者本人在浏览器中登录官网查看自己的信息，仅是代为便捷地呈现用户本人已获授权可见的内容。本项目**不利用、不篡改、不修改、不删除官方系统的任何页面、数据或服务**，不突破任何访问控制，不获取用户授权范围之外的任何数据；对官方系统不产生任何写入类操作。
2. **本项目及 App 不实现以下任何功能或行为（全面否定）**：为杜绝任何误解，本项目及其构建的 App **不实现、不包含、不提供、不协助、不诱导**以下任何功能或行为，无论直接或间接、自研或借助第三方：
   - **不实现任何绕过、破解、突破官方系统安全机制的功能**：包括但不限于验证码识别/打码/绕过、滑块验证自动通过、人脸/短信/扫码等认证手段的自动化破解或代过、密码撞库、会话票据伪造、越权访问、权限提升、漏洞利用、接口逆向重放、以及任何形式的“非授权访问”。
   - **不实现任何自动化替代人工完成学业任务的功能**：包括但不限于刷课/刷时长、自动播放、自动签到/代签、替签、自动答题、自动交作业/代提交、代写、代考、自动挂机、模拟学习行为、自动完成测验或考试、以及任何形式的“代做/代刷/代练”。
   - **不实现任何对官方系统的写入、篡改或破坏性操作**：不选课、不退课、不改成绩、不改学籍、不提交表单、不上传文件、不发送任何会改变官方系统状态或数据的请求；不对官方系统进行压力测试、扫描、探测、渗透或拒绝服务。
   - **不实现任何批量、遍历、爬取他人数据的功能**：不提供批量导入学号/账号、不遍历或爬取非本人数据、不采集全校或他人课表/成绩/身份信息、不搭建任何面向他人的数据聚合或查询服务。
   - **不实现任何向第三方上传、中转或共享用户数据的功能**：本 App 不设业务中转服务器，不上传、不回传、不中转、不变现用户数据；不在云端留存账号、密码、Cookie、课表、成绩等任何个人数据；不接入任何商业统计、广告或追踪 SDK。
   - **不实现任何违反法律法规或校纪校规的功能**：不提供任何可用于非法获取、买卖、泄露他人信息，或危害学校信息系统与校园网络秩序的功能。
   上述红线为项目的一贯立场；任何基于本仓库代码或衍生版本的二次开发，若实现上述行为，均属开发者/使用者个人行为，与本项目作者无关，作者不承担任何责任。
3. **仅供本人账号使用**：所有数据访问仅限使用者**本人**的账号，用于查看自己的课表、成绩与待办；不采集、不存储、不共享他人数据。
4. **遵守学校与平台规定**：使用须遵守所在学校的校园网与信息系统管理规定，以及各平台的服务条款；因使用不当产生的后果由使用者自行承担。
5. **不绕过安全机制**：登录一律使用官方网页由用户本人完成，不包含验证码识别或任何安全机制绕过；会话仅保存在本机。
6. **平台标签为用户自主添加**：应用内出现的各学习平台名称与标签，是用户自行添加或关联的个人渠道，仅用于将用户本人关注的提醒集中汇总展示；不代表相关平台与本应用存在合作、授权或背书关系，平台名称与商标归其各自所有者。
7. **非官方、无隶属与商标声明**：本项目为第三方非官方项目，与学校及任何学习平台均无隶属或授权关系。本项目中提及的第三方平台名称、商标、图标及产品标识（如有）均归其各自所有者，仅用于客观的兼容性说明，不代表其对本项目的认可、赞助或授权。如相关方对本仓库有任何异议，请通过仓库 Issues 联系，我们将及时处理。
8. **开源许可边界**：本仓库代码供个人学习、安全审计与非商业改进使用；未经著作权人书面许可，禁止任何第三方用于收费、植入广告、商业引流等盈利目的。

## 许可协议

详见 [LICENSE](LICENSE)（PolyForm Noncommercial License 1.0.0）。未经著作权人书面许可，禁止任何第三方将本仓库代码及衍生品用于商业与盈利用途。
