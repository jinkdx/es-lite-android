/* ES Lite 下载数据 —— 每次发布新版本只需在此追加一条，并把 APK 放入 apks/ 目录 */
window.ESLITE_VERSIONS = [
  {
    version: "0.12.0",
    code: 1200,
    date: "2026-12-14",
    file: "apks/ES-Lite-v0.12.0.apk",
    size: "10.4 MB",
    latest: true,
    changelog: [
      "应用详情新增「查看 APK 包内容」：列出包内所有文件/文件夹，文本类资源（xml/json/txt 等）可点击查看内容",
      "修复应用详情信息过多导致操作按钮被挤出屏幕：详情内容改为可滚动"
    ]
  },
  {
    version: "0.11.1",
    code: 1101,
    date: "2026-12-14",
    file: "apks/ES-Lite-v0.11.1.apk",
    size: "10.4 MB",
    latest: false,
    changelog: [
      "修复：文件页左上返回箭头在根目录无响应，现可返回首页",
      "修复：首页按返回键无法退出应用（退出确认框未渲染）",
      "统一导航：文件页逐层返回到根目录后回到首页，首页为唯一退出点"
    ]
  },
  {
    version: "0.11.0",
    code: 1100,
    date: "2026-12-14",
    file: "apks/ES-Lite-v0.11.0.apk",
    size: "10.4 MB",
    latest: false,
    changelog: [
      "新增 ZIP 压缩：多选文件/文件夹后从菜单一键压缩，可自定义压缩包名称，保存到当前目录",
      "新增 ZIP 解压：点击 .zip 文件预览包内条目（文件名/大小/文件夹层级），一键解压到当前目录",
      "解压含 Zip Slip 路径穿越防护，同名文件自动改名不覆盖，纯 JDK 实现无额外依赖"
    ]
  },
  {
    version: "0.10.0",
    code: 1000,
    date: "2026-12-14",
    file: "apks/ES-Lite-v0.10.0.apk",
    size: "10.4 MB",
    latest: false,
    changelog: [
      "新增「首页」聚合页：内部存储用量一览（已用/可用进度条）、分类浏览快捷入口（图片/视频/音乐/文档/安装包/压缩包及数量）",
      "首页新增最近文件列表（可直接打开图片/文本/目录）、快捷工具入口（垃圾清理/应用管理/我的收藏）",
      "新增底部导航栏（首页/文件/应用），默认进入首页；首页返回键弹退出确认",
      "向 ES 文件浏览器的门户式首页迈出第一步"
    ]
  },
  {
    version: "0.9.4",
    code: 904,
    date: "2026-12-14",
    file: "apks/ES-Lite-v0.9.4.apk",
    size: "10.4 MB",
    latest: false,
    changelog: [
      "应用详情数据目录下方标注说明：内容需 root 权限才能打开，未 root 时仅显示路径"
    ]
  },
  {
    version: "0.9.3",
    code: 903,
    date: "2026-12-14",
    file: "apks/ES-Lite-v0.9.3.apk",
    size: "10.4 MB",
    latest: false,
    changelog: [
      "应用详情新增安装位置信息：安装目录、数据目录、原生库目录、APK 路径，长路径完整换行显示",
      "模块化应用列出所有拆分 APK 路径"
    ]
  },
  {
    version: "0.9.2",
    code: 902,
    date: "2026-12-14",
    file: "apks/ES-Lite-v0.9.2.apk",
    size: "10.4 MB",
    latest: false,
    changelog: [
      "应用管理新增诊断提示：显示版本号、系统实际读到的应用总数、查询权限状态，帮助定位「只显示自身应用」问题",
      "区分两种原因：权限被系统限制（引导前往应用设置开启「读取应用列表」）或筛选导致数量少（引导点「全部」标签）",
      "修复 0.9.1 在部分机型仍只显示自身应用的问题排查体验"
    ]
  },
  {
    version: "0.9.1",
    code: 901,
    date: "2026-12-14",
    file: "apks/ES-Lite-v0.9.1.apk",
    size: "10.4 MB",
    latest: false,
    changelog: [
      "修复「应用管理」只显示 ES Lite 自身的问题：Android 11+ 包可见性限制，新增 QUERY_ALL_PACKAGES 权限后可枚举全部已安装应用",
      "现在可正常查看 / 筛选 / 搜索 / 备份 / 卸载设备上的所有应用"
    ]
  },
  {
    version: "0.9.0",
    code: 900,
    date: "2026-12-14",
    file: "apks/ES-Lite-v0.9.0.apk",
    size: "10.3 MB",
    latest: false,
    changelog: [
      "新增「应用管理」：查看已安装应用，支持用户/系统/全部筛选、搜索、按名称/大小/时间排序",
      "应用详情：查看包名、版本、大小、安装/更新时间、SDK、APK 路径",
      "应用操作：打开应用、跳转系统详情、备份 APK 到 下载/ESLite/应用备份、卸载用户应用",
      "顶栏「更多」菜单新增「应用管理」入口，返回键可切回文件浏览"
    ]
  },
  {
    version: "0.8.0",
    code: 800,
    date: "2026-12-14",
    file: "apks/ES-Lite-v0.8.0.apk",
    size: "10.3 MB",
    latest: false,
    changelog: [
      "返回键交互改进：仅在根目录（无层级可退）时才弹退出确认，子目录连续返回只做纯导航，不再误判退出",
      "顶栏「更多」菜单新增「退出应用」入口，可一键退出，无需逐级返回到根目录",
      "图片预览新增「属性」按钮，可查看文件名、大小、分辨率、修改时间、路径、权限等信息"
    ]
  },
  {
    version: "0.7.2",
    code: 702,
    date: "2026-12-14",
    file: "apks/ES-Lite-v0.7.2.apk",
    size: "10.3 MB",
    latest: false,
    changelog: [
      "修复图片预览左上角返回箭头无法点击的问题",
      "图片预览新增左右滑动切换上一张/下一张，初始大小下可用，另有左右按钮",
      "修复垃圾清理点击「清理选中」后确认框不弹出、无法清理的问题"
    ]
  },
  {
    version: "0.7.1",
    code: 701,
    date: "2026-12-14",
    file: "apks/ES-Lite-v0.7.1.apk",
    size: "10.3 MB",
    latest: false,
    changelog: [
      "退出确认：根目录返回或连续两次返回弹出确认，避免误触退出",
      "文件新增「打开方式」：文本等文件可调用系统选择器用其他应用打开",
      "编辑器新增行号显示开关与自动换行开关，设置持久化",
      "修复返回层级与退出逻辑，交互更稳定"
    ]
  },
  {
    version: "0.7.0",
    code: 700,
    date: "2026-12-14",
    file: "apks/ES-Lite-v0.7.0.apk",
    size: "10.3 MB",
    latest: false,
    changelog: [
      "编辑器新增行号显示，随文本滚动对齐、光标定位准确",
      "语法高亮增强：区分 JSON 键与字符串值、布尔/数字、运算符、标点、函数名",
      "XML/HTML 标签与属性、YAML/CSS 属性名分别着色，主题配色对齐 One Dark",
      "修复在根目录按返回键无法退出应用的问题（parentOf 在根返回 null）"
    ]
  },
  {
    version: "0.6.0",
    code: 600,
    date: "2026-12-14",
    file: "apks/ES-Lite-v0.6.0.apk",
    size: "10.3 MB",
    latest: false,
    changelog: [
      "图片预览支持双指缩放、拖拽平移、双击放大/复位，缩放以手势位置为锚点",
      "列表与网格视图显示图片真实缩略图（采样解码 + 内存缓存，零新增依赖）",
      "修复系统返回键/手势返回直接退出应用：改为逐层回退（预览 → 编辑 → 选择 → 搜索 → 上级目录）",
      "返回优先级覆盖对话框、属性、垃圾清理、收藏与分类视图"
    ]
  },
  {
    version: "0.5.0",
    code: 500,
    date: "2026-12-14",
    file: "apks/ES-Lite-v0.5.0.apk",
    size: "10.3 MB",
    latest: false,
    changelog: [
      "代码语法高亮：自实现零依赖，支持 Kotlin / Java / Python / JSON 等主流语言",
      "可编辑高亮编辑器：按扩展名识别语言，跟随系统深 / 浅主题",
      "我的收藏：持久化收藏，快捷收藏视图",
      "文件属性详情：路径 / 大小 / 时间 / 权限 / 子项数",
      "垃圾清理：扫描临时 / 日志 / 缓存文件，勾选批量清理"
    ]
  },
  {
    version: "0.4.0",
    code: 400,
    date: "2026-12-14",
    file: "apks/ES-Lite-v0.4.0.apk",
    size: "10.3 MB",
    latest: false,
    changelog: [
      "分类浏览：图片 / 视频 / 音乐 / 文档，跨目录聚合",
      "图片预览：全屏查看，大图采样解码防卡顿",
      "文本编辑：内置编辑器，支持 txt / json / 代码等 24 种格式",
      "隐藏文件显示开关：设置持久化生效",
      "隐藏文件在列表中带专属标识"
    ]
  },
  {
    version: "0.3.0",
    code: 300,
    date: "2026-12-14",
    file: "apks/ES-Lite-v0.3.0.apk",
    size: "10.2 MB",
    latest: false,
    changelog: [
      "复制 / 剪切 / 粘贴（支持文件夹递归、同名自动避让）",
      "删除（批量 + 递归，带确认弹窗）、重命名、新建文件夹 / 文件",
      "长按多选、全选、选择模式快捷操作栏",
      "递归文件名搜索（当前目录下，上限 500 条）",
      "粘贴悬浮按钮 + Snackbar 操作反馈"
    ]
  },
  {
    version: "0.2.0",
    code: 200,
    date: "2026-12-13",
    file: "apks/ES-Lite-v0.2.0.apk",
    size: "10.2 MB",
    latest: false,
    changelog: [
      "文件列表 / 网格视图切换",
      "目录导航（进入 / 返回 / 面包屑跳转）",
      "排序：名称 / 大小 / 时间 / 类型 + 升降序",
      "文件分类图标与大小 / 时间格式化",
      "适配 Android 11+ 所有文件访问权限"
    ]
  },
  {
    version: "0.1.0",
    code: 100,
    date: "2026-12-13",
    file: "apks/ES-Lite-v0.1.0.apk",
    size: "6.2 MB",
    latest: false,
    changelog: [
      "首个脚手架版本",
      "Kotlin + Jetpack Compose 项目结构",
      "版本系统 x.y.z"
    ]
  }
];
