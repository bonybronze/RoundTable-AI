# Live2D Cubism Core 本地部署说明

`live2dcubismcore.min.js` 受 **Live2D Proprietary Software License Agreement** 约束，属专有闭源可再分发组件（Redistributable Code），根据官方许可协议不得直接提交至公开 Git 仓库。

## 启用 Live2D 渲染（二选一）

1. 前往 [Live2D 官网](https://www.live2d.com/sdk/download/web/) 下载 **Live2D Cubism SDK for Web**。
2. 从 SDK 包的 `Core/` 目录取出 `live2dcubismcore.min.js`，按以下任一方式接入本机编译：
   - **方式 A（直接放入模块资产目录）**：将 `live2dcubismcore.min.js` 复制到本目录（`core/live2d/src/main/assets/live2d/core/live2dcubismcore.min.js`），该路径已被 `.gitignore` 忽略。
   - **方式 B（配置 `local.properties`）**：在项目根目录 `local.properties` 中添加：
     ```properties
     LIVE2D_CORE_JS=你的本地路径/live2dcubismcore.min.js
     ```

若未提供该文件（甚至移除 `:core:live2d` 模块依赖），项目仍可正常编译与运行，并自动退回普通头像展示或 VRM 3D 渲染。
