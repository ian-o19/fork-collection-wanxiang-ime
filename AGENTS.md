# 万象拼音跨平台前端

- Android 工程入口及原有维护约定：[platforms/android/AGENTS.md](platforms/android/AGENTS.md)。运行 Android 构建和测试时以该目录为工作目录。
- Windows 工程保持小狼毫上游结构，来源见 shared/manifests/windows-upstream.json；不要在迁移阶段批量改名。
- 平台专属代码及依赖保留在对应平台内；跨平台构建来源、发布清单和品牌资源放在 shared/。
- 保持 dev / wanxiang 的现有发布约定。迁移分支未通过验证不得合入、发布或覆盖用户数据。
- Android 与 Windows 的原始许可证、版权声明及第三方许可证分别保留。
