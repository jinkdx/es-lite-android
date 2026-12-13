/* ES Lite 下载数据 —— 每次发布新版本只需在此追加一条，并把 APK 放入 apks/ 目录 */
window.ESLITE_VERSIONS = [
  {
    version: "0.4.0",
    code: 400,
    date: "2026-12-14",
    file: "apks/ES-Lite-v0.4.0.apk",
    size: "10.3 MB",
    latest: true,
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
