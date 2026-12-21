# Windows 设置中心功能图标

此目录包含 Windows 专用的 37 个 SVG 线稿和编译后的矢量线段数据。主题、输入方案、词库管理、模型更新、数据管理、关于，以及各页按钮、展开箭头等使用同一套资源。启动品牌、系统托盘、候选窗口状态提示不使用本目录。

部分原稿的路径来自本项目安卓端相同用途的线稿，在引入时已复制为独立 SVG；其余使用 Windows 专用线稿。Windows 的构建、运行和图标再生成均不读取 Android 目录。统一 24×24 画布、1.85 单位线宽、圆端和圆角连接；运行时以设置页面的主题色着色，SVG 中的黑色仅用于编辑预览。

修改图标时，编辑本目录对应 SVG，支持 M/L/H/V/Q/C/A/Z 路径命令（含相对坐标），保持单条 path、透明填充及圆端圆角。然后在 Windows 平台目录执行：

```sh
python tools/generate-settings-icon-paths.py
python tools/generate-settings-icon-paths.py --check
```

生成工具只依赖 Python 标准库；生成的 paths.generated.h 随 Windows 源码一起提交，MSVC 构建不需要 Python 或 SVG 解析器。

SettingsIconRaster.h 在目标物理像素尺寸上以 8×8 子像素采样计算覆盖率，并合并各线段覆盖，避免交叉线条变粗。SettingsIcons.h 用预乘透明度 BGRA 缓存按字形、DPI 对应尺寸和主题色生成的位图，按原生尺寸 AlphaBlend；缓存至多 128 个图标、4 MiB，不在每次重绘时重复栅格化。该路径仅用于设置中心，不涉及输入法核心、候选窗口或托盘。
