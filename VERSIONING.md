# 版本号规则

版本号遵循语义化版本 **x.y.z**（`version.properties` 是唯一版本源）。

## 升号判断

| 位 | 名称 | 何时递增 | 示例 |
|----|------|----------|------|
| x | 主版本 major | 架构重构、重大功能集、不兼容变更 | 0.9.0 → 1.0.0 |
| y | 次版本 minor | 新增功能、新增模块 | 0.1.0 → 0.2.0 |
| z | 修订号 patch | Bug 修复、小优化、文案调整 | 0.1.0 → 0.1.1 |

递增某一位时，其右侧所有位归零：0.1.3 升 minor → 0.2.0；0.2.0 升 major → 1.0.0。

## versionCode

Android 的 `versionCode` 由版本号自动计算，保证单调递增：

```
versionCode = major * 10000 + minor * 100 + patch
```

例如 0.1.0 → 100，0.2.0 → 200，1.0.0 → 10000。

## 提交信息规范（Conventional Commits）

| 前缀 | 含义 | 对应升号 |
|------|------|----------|
| `feat:` | 新功能 | minor |
| `fix:` | 修复问题 | patch |
| `perf:` / `refactor:` | 优化/重构（无破坏） | patch |
| `docs:` / `chore:` / `ci:` / `test:` | 文档/杂务/CI/测试 | 不升号 |
| `feat!:` 或含 `BREAKING CHANGE` | 不兼容变更 | major |

## 发版流程

1. 修改 `version.properties` 的目标版本号
2. 提交并打 tag：`git tag v0.2.0 && git push origin v0.2.0`
3. GitHub Actions 自动构建并创建 Release，附带 APK
