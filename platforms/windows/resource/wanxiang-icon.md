# 万象应用图标

母版见 [共享标志](../../../shared/brand/wanxiang.svg)。Windows 的 wanxiang.svg 将图形缩放到 82% 并加白色圆角底。wanxiang.png 为 256 像素预览，wanxiang.ico 内含 16、24、32、48、64、128、256 像素透明图层。安装器、程序、系统窗口及任务栏沿用现有资源路径。

设置标题栏和关于页分别缓存从共享透明母版生成的 wanxiang-ui-dark.ico（深色标志，浅色背景）与 wanxiang-ui-light.ico（白色标志，深色背景），不绘制白色底板。按页面背景明暗和 DPI 选择资源；不复用应用图标作为界面装饰。中英文及维护状态图标独立保留。

重生成界面图标：运行 tools/generate-ui-brand-icons.py（维护机需 Inkscape 与 Pillow）。CI 的 shared/tools/test_brand_assets.py 校验透明边缘、单色路径及两种明暗图标形状一致。
