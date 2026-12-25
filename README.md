# 栖光校园 · Qiguang Campus

一个面向校园生活的轻量 Android 小工具：**看全学期课表、找教室、查宿舍照明电费、查宿舍空调电费**。

项目使用纯 Java 与 Android SDK 编写，无第三方运行时依赖、无统计 SDK、无自建服务器。所有查询结果与个人设置只保存在手机本地。

> 非学校官方应用。仅提供课表读取、电量查询与官方充值页跳转，不代登录、不代支付。

---

## 功能特性

### 1. 课表与教室直达

- 在 App 内打开学校教务登录页，登录成功后自动读取课表；**账号密码只输入学校页面，App 不读取、不保存密码**。
- 一次同步缓存全学期课表，可离线切换查看 **第 1–20 周**。
- 首页大卡片按当前时间自动显示 **正在上课 / 下一节 / 下一个上课日第一门**，教室用大号金色字体突出显示。
- 周一到周日可切换；切换周次后，日期条、顶部卡片、当日课程和教室均按该周实际有效周次重新计算。
- 每门课显示起止时间、节次、教室、教师和考试类型；同一门课连续小节自动合并，午休不合并。

### 2. 宿舍照明电费 · 可自选

- 电费页支持按 **校区 → 楼栋 → 楼层 → 房间** 实时选择宿舍。
- **首次使用不默认绑定任何房间**：未选择时只显示引导卡片，不显示、不查询预置电量。
- 选定后显示剩余电量、按历史样本估算的日均用量/可用天数、更新时间；低电量（≤15 度）可通知提醒。
- 每个房间的电量与样本独立保存，切换房间互不影响；桌面「宿舍电费」小组件同步显示当前所选房间。
- 旧版单房间缓存可在升级后保留并迁移至对应房间，不会默认选中。

### 3. 宿舍空调电费 · 独立自选

- 底部导航第三个 **「空调」** 页，与「电费」中的照明电费分开计量、分别保存。
- 按 **楼栋 → 楼层 → 空调房间** 选择，自动匹配学校平台的“空调用电”表计。
- 首次同样未选择任何空调房间；选定后显示 **空调剩余电量（度）**、**折合电费（元）** 和更新时间。
- 支持「立即刷新」；「去充值」跳转学校官方空调充值页面。
- 某房间暂无有效表计时提示「该房间暂无空调电量数据」，不会显示虚假数值。

### 4. 桌面小组件

- **今日课表**：直接显示当前教学周的下一节课或正在上的课，以及大号教室信息；点击打开 App 当天课表。
- **宿舍电费**：显示所选照明房间的剩余电量、可用天数估计和更新时间；未选房间时显示「点此先选择宿舍」。

### 5. 外观与品牌

- 深色校园风格界面，课表蓝、照明电费绿、空调费青三套强调色区分功能。
- 应用名 **栖光校园**：取“栖居校园、电量有光”之意。
- 使用蓝白圆形校徽重制传统图标与 Android 8+ 自适应图标。

---

## 界面预览

| 首次进入电费页 | 电费自选宿舍 | 选定后的照明电费 |
| :---: | :---: | :---: |
| ![首次未选择宿舍](docs/screenshots/preview-first-run.png) | ![选择校区](docs/screenshots/preview-dorm-picker.png) | ![照明电费](docs/screenshots/preview-electric.png) |

| 课表 · 切换其他周 | 空调首次未选择 | 空调实时余额 |
| :---: | :---: | :---: |
| ![第17周课表](docs/screenshots/preview-week17.png) | ![首次未选择空调](docs/screenshots/preview-ac-empty.png) | ![空调电费](docs/screenshots/preview-ac-selected.png) |

> 截图来自模拟器实测。为保护隐私，图中的真实校名简称、课程名、教师姓名、教室、具体校区/楼栋/楼层/房间号、电量、折合电费与更新时间均已替换为示例内容或隐藏（`**.*` 等占位符），仅用于展示界面布局；实际数值会随使用情况变化。

---

## 隐私与安全

- **不收集、不上传**任何个人信息、学号、密码、课表或电量数据到第三方服务器。
- 教务登录只在 App 内置 `WebView` 的学校页面完成；密码不经由本应用代码读取或落盘。
- 课表、电费、空调余额、自选房间及历史样本保存在应用私有 `SharedPreferences` 中，卸载即清除。
- 电费/空调查询使用学校 H5 平台的公开访客接口，只执行查询与读取；充值按钮仅打开学校官方充值页面，App 内不处理支付。
- 首次读取电量时，学校页面可能会提示统一身份认证；请只在官方页面输入凭据。

---

## 技术实现

| 模块 | 说明 |
| --- | --- |
| 语言 / SDK | Java 8 语法，`minSdk 21`、`targetSdk 33`、`compileSdk 35` |
| UI | 原生 Android View 纯代码构建，无 XML 主题库、无 AndroidX、无第三方依赖 |
| 课表同步 | `WebView` + 注入式 `assets/probe_home.js`、`assets/probe_schedule.js` 读取教务渲染后的课表 DOM |
| 多周处理 | 全学期课表保留每门课的 `activeWeeks`；Android 端按周过滤并在连续小节间合并展示 |
| 照明电费 | `PowerApi` 调用 `queryAreaList/queryBuildList/queryFloorList/queryRoomList/queryRoomElec`（项目 11 / E022） |
| 空调电费 | `PowerApi` 调用 `queryCsdzBuildList/queryCsdzFloorList/queryCsdzRoomList/queryCsdzMdtypeList/queryCsdzRoomElec`（项目 12 / E037） |
| 空调余额 | `SYL + SYBZ` 为剩余电量（度），`SYLJE + SYBZJE` 为折合电费（元） |
| 缓存 | 课表 `timetable_v2`、照明选择 `power_choice_v1`、空调选择 `ac_choice_v1`；每间房独立 `power_room_*` / `ac_room_*` |
| 小组件 | `Widget`（宿舍照明电费，每 30 分钟刷新）、`TimetableWidget`（今日课表）、`BootReceiver` 恢复闹钟 |

### 主要类

- `DashboardActivity`：三栏主界面（课表 / 照明电费 / 空调电费）、课表 WebView 同步状态机、本地渲染。
- `TimetableStore`：全学期课表模型、周次过滤、连续小节合并、当前上课/下一节计算。
- `PowerApi` / `PowerStore` / `PowerNotifier`：照明与空调查询、分房间缓存、低电量提醒。
- `DormChoiceStore` + `DormPickerView`：照明校区/楼栋/楼层/房间选择器。
- `AcChoiceStore` + `AcPickerView` + `AcStore`：空调楼栋/楼层/房间/表计选择器与余额缓存。
- `Widget` / `TimetableWidget`：两个桌面小组件。

---

## 项目结构

```text
qiguang-campus/
├─ app/
│  ├─ build.gradle
│  └─ src/main/
│     ├─ AndroidManifest.xml
│     ├─ java/cn/wtc/dianfei/        # 全部 Java 源码
│     ├─ assets/
│     │  ├─ probe_home.js            # 读取当前教学周/日期
│     │  └─ probe_schedule.js        # 解析全学期课表与周次
│     └─ res/                        # 图标、小组件布局与字符串
├─ docs/screenshots/                 # README 展示截图
├─ scripts/build-windows.ps1         # 不依赖 Gradle 的 Windows SDK 命令行构建
├─ build.gradle
├─ settings.gradle
├─ gradle.properties
├─ .gitignore
├─ LICENSE
└─ README.md
```

---

## 构建

### 方式 A：Android Studio（推荐）

1. 安装 Android Studio 与 Android SDK Platform 35、Build-Tools。
2. 打开本目录，等待 Gradle Sync；工程使用 AGP `8.5.2`、JDK 17+。
3. 运行 `app` 配置；或通过 **Build → Generate Signed App Bundle / APK** 生成自己的签名安装包。

> 仓库不包含也无需要提交任何签名私钥。首次直接覆盖安装已发布 APK 时，请使用发布者自己的签名密钥，否则需先卸载旧版本。

### 方式 B：Windows 命令行（无需 Gradle）

需要 JDK 17+（含 `javac`、`keytool`）、Android SDK（`build-tools` 与任一 `platforms/android-*`）。

```powershell
powershell -ExecutionPolicy Bypass -File scripts\build-windows.ps1 `
  -AndroidSdk "$env:ANDROID_HOME"
```

脚本流程：`aapt2 compile/link → javac → d8 → 打包 classes.dex → zipalign → apksigner`。

输出：`build/QiguangCampus-local-debug.apk`。首次运行会用 `keytool` 在 `build/` 生成本地临时调试密钥（已在 `.gitignore` 中忽略），请勿提交。

---

## 适配与二次开发

本项目针对学校现有教务/电费平台接口编写，域名、项目编号、校区/楼栋等由平台动态下发。若平台升级或换学校，需要调整：

- `DashboardActivity.java`：`PORTAL_ROOT`、`HOME_URL`、`TT_BASE`、照明/空调充值入口。
- `PowerApi.java`：平台域名、照明 `E022/11` 与空调 `E037/12` 接口路径、字段解析。
- `probe_home.js` / `probe_schedule.js`：若教务课表 DOM 变化，需要更新表头/单元格解析规则。
- `res/mipmap-*/ic_launcher*.png`、`res/mipmap-anydpi-v26/ic_launcher.xml`：应用图标与品牌资源。

建议新增学校适配时保留现有接口常量结构，不要提交真实账号、Cookies、Token 或私钥。

---

## 已知边界

- 项目依赖学校页面/接口的现有结构，若学校调整认证或接口字段，相关查询可能需要同步适配。
- 首次课表同步需能访问学校 WebVPN/教务页面并完成登录；之后可离线查看已缓存周次。
- 旧版本缓存的课表只含当周时，升级后需在右上角重新「同步课表」一次才能浏览其他周；界面会给出提示。
- 空调或照明房间无有效表计/暂无数据时只显示提示，不生成虚假数据；充值最终仍以学校官方页面为准。
- 本应用仅提供查询和官方充值入口，不提供代缴、免密支付或验证码绕过。

---

## 版本记录

- **v1.5**：新增独立「空调」页；空调楼栋/楼层/房间/表计自选、剩余电量与折合电费查询、独立缓存。
- **v1.4**：全新安装电费不再预设宿舍；首次必须手动选择，未选时小组件显示引导。
- **v1.3**：照明电费自选校区/楼栋/楼层/房间；全学期课表缓存与第 1–20 周切换；动态电量小组件。
- **v1.2**：更名为「栖光校园」，使用新校徽自适应图标。
- **v1.1**：新增宿舍电费桌面小组件、低电量通知。
- **v1.0**：宿舍电费基础版（固定房间）。

---

## 开源许可

源码以 [MIT License](LICENSE) 开源，欢迎学习、修改和二次开发。

> 品牌说明：校名、校徽等标识的权利归原学校所有，不在 MIT 许可授权范围内；如用于公开分发或商业用途，请自行确认并遵守学校对名称与标识的使用要求。可替换为自己的图标与名称。
