# Changelog

后续发行说明统一见 [GitHub Releases](https://github.com/amzxyz/wanxiang-ime/releases)，以下保留历史记录。

## [0.1.23](https://github.com/amzxyz/wanxiang-ime/compare/v0.1.22...v0.1.23) (2026-12-14)


### 功能与改进

* **windows:** 三态输入图标自动适配系统明暗主题 ([8f10756](https://github.com/amzxyz/wanxiang-ime/commit/8f107569201fea3ff627452e4fe2a5692f1fb82f))
* **windows:** 完善万象独立产品身份与 EVO 安装部署 ([71d1960](https://github.com/amzxyz/wanxiang-ime/commit/71d19608630121be568fa5ca7e830f7033a68aae))
* 新增森林系文楷字形图标主题 ([9641525](https://github.com/amzxyz/wanxiang-ime/commit/96415258fc6265d597a3cd5244c96b328485ebd8))


### 问题修复

* **windows:** 为浮动输入状态提示增加浅绿实体底色 ([8553407](https://github.com/amzxyz/wanxiang-ime/commit/8553407c3c61f72f9994d28ab6a110ab84a748b4))
* **windows:** 优化镂空三态图标字形与圆角细边框 ([75e9dfe](https://github.com/amzxyz/wanxiang-ime/commit/75e9dfe468b1945eb322141dc5bdb791d1b1ede7))
* 统一万象前端产品图标 ([57a6dcc](https://github.com/amzxyz/wanxiang-ime/commit/57a6dcc08acdea508a4a7ca37ee30e368098fa96))
* 缩小预编辑下划线间距至 0.5dp ([66e47b1](https://github.com/amzxyz/wanxiang-ime/commit/66e47b16f3e4b56397c38877da9ba1c6e40bfc4b))
* 补齐缓存键盘的图标主题刷新生命周期 ([6cd32ef](https://github.com/amzxyz/wanxiang-ime/commit/6cd32efd762230cdf8b1a6730b7c5ca0967f525d))
* 预编辑下划线独立绘制避免压住字母下伸笔画 ([d166332](https://github.com/amzxyz/wanxiang-ime/commit/d166332a9815927933e1a575c1dfff8408f870e6))
* 默认明暗主题切换使用太阳月亮线稿图标 ([5d2c0ae](https://github.com/amzxyz/wanxiang-ime/commit/5d2c0ae6500b3ef44abaf31fbb67d2f45b9ce6fd))


### 重构

* 安卓直接读取统一版本文件并精简发行流程 ([3e386b4](https://github.com/amzxyz/wanxiang-ime/commit/3e386b4afb53473283b7ebf1c472a7086af92de9))
* 将万象方案打包与校验迁移至跨平台公共目录 ([dce1021](https://github.com/amzxyz/wanxiang-ime/commit/dce10211ebdfa5f49c7f1f7b1fd4201ba89045a3))
* 按平台重组万象前端并准备完整导入 Windows Nightly 源码 ([3d3084b](https://github.com/amzxyz/wanxiang-ime/commit/3d3084b30173c108bb6a116e05fbf798f08e1027))
* 移除旧 Rime 预设子模块并仅分发万象方案 ([7c94888](https://github.com/amzxyz/wanxiang-ime/commit/7c94888144e00ffc83e71344edb35050a55982e2))


### 构建

* **windows:** 排除移动端九键及十四十七十八键方案 ([f2eea64](https://github.com/amzxyz/wanxiang-ime/commit/f2eea6420f2a6ad2cb6965c0224c077bdb2a9038))
* **windows:** 接入锁定 EVO SDK 与万象方案的 MSBuild 验证流程 ([118c331](https://github.com/amzxyz/wanxiang-ime/commit/118c331fbd64750b1939241db8fe949c846d61f8))


### 持续集成

* **windows:** 使用原生 Visual Studio 工具初始化 MSVC ([55af247](https://github.com/amzxyz/wanxiang-ime/commit/55af2473816ad5958262a93a68e497a85c8a2f78))
* 使用中文明确开发测试与正式发行工作流名称 ([95ded6c](https://github.com/amzxyz/wanxiang-ime/commit/95ded6c26d3914b22324063cb5345832bd8d62d1))
* 发布版本合并后自动安全同步到 dev ([073cf60](https://github.com/amzxyz/wanxiang-ime/commit/073cf602c7c7bdb09b251f9c7665cf89954b7c89))
* 明确正式发行入口与内部构建职责 ([f88f3a4](https://github.com/amzxyz/wanxiang-ime/commit/f88f3a45909411b1cd6d7d30d2d19ac98c06fb28))
* 统一滚动版本与跨平台发布 ([689e722](https://github.com/amzxyz/wanxiang-ime/commit/689e722a36e7695beab889a097c8c399eee93eb9))


### 其他变更

* **windows:** 完整导入小狼毫 Nightly 78ca35b ([f2413e2](https://github.com/amzxyz/wanxiang-ime/commit/f2413e2bbb8e5a9a8b33716a43baa5ec19a55a98))

## 万象拼音

统一 Android 与 Windows 发行版本。历史安卓版本见 GitHub Releases。
