# 开发约定

## 技术栈

- Kotlin + Jetpack Compose（Material 3）
- 架构目标：MVVM + 分层（data / domain / ui），按功能模块拆分
- minSdk 26（Android 8.0+），targetSdk 35
- 版本号见 [VERSIONING.md](VERSIONING.md)

## 分支

- `main`：稳定分支，打 tag 发版
- `feature/xxx`：功能分支，完成后 PR 合入 main
- `fix/xxx`：修复分支

## 提交信息

使用 Conventional Commits，例如：

```
feat: 新增文件列表浏览
fix: 修复重命名后路径未刷新
docs: 更新版本号规则
```

## 本地构建

需要 Android SDK（compileSdk 35）。

```bash
./gradlew assembleDebug
./gradlew assembleRelease
```

或用 GitHub Actions：push / 打 tag 会自动构建并产出 APK。
