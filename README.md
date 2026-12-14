# ES Lite for Android

完全无广告的开源文件管理器，目标是在功能上尽量还原 ES 文件浏览器，同时保持干净、无推送、无隐私收集。

> 当前版本：**v0.7.2**。支持文件浏览、文件操作、分类视图、可缩放/可滑动切换的图片预览与缩略图、带行号/换行开关与增强语法高亮的文本编辑、「打开方式」外部应用调用、隐藏文件开关、收藏、文件属性、垃圾清理，退出确认与逐层返回。

## 功能规划路线

- v0.1.0 脚手架 + CI 自动构建
- v0.2.0 核心文件浏览
- v0.3.0 文件操作（复制/剪切/删除/重命名/搜索）
- v0.4.0 文件分类与预览：图片/视频/音乐/文档分类、图片预览、文本编辑、隐藏文件开关
- v0.5.0 工具箱：代码语法高亮（自实现、零依赖）、我的收藏、文件属性详情、垃圾清理
- v0.6.0 体验增强：图片手势缩放/缩略图、系统返回键逐层回退
- v0.7.0 编辑器增强：行号显示、语法高亮规则增强（JSON 键/值区分等）、修复根目录返回退出
- v0.7.1 交互修复：退出确认、连续两次返回退出、打开方式、行号/换行开关
- v0.7.2 体验修复（当前）：图片预览返回键、滑动切换图片、修复垃圾清理确认框
- v0.8.0 应用管理
- v0.9.0 网络存储
- v1.0.0 Root 与高级功能 / 正式版

## 构建

```bash
./gradlew assembleDebug
# APK: app/build/outputs/apk/debug/
```

Push 或打 tag 会触发 GitHub Actions 自动构建并发布 APK。

## 文档

- [版本号规则](VERSIONING.md)
- [开发约定](CONTRIBUTING.md)

## License

MIT

## 官方下载页

稳定下载链接（GitHub Release 下载较慢时可用此页）：
<https://a2e7d1cc1f0799566.app.workbuddy.host/?sharecode=6EZJ3DPOQS>

下载页源码位于 `download-site/`。发布新版本时同步更新：
1. 把新 APK 放入 `download-site/apks/`
2. 编辑 `download-site/versions.js`，把旧版本 `latest` 改为 `false`，追加新版本条目并设 `latest: true`
3. 重新发布 `download-site/` 到 WorkBuddy 公网（链接保持不变）
